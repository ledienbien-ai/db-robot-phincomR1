package info.dourok.voicebot.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.newFixedLengthResponse
import info.dourok.voicebot.data.ServerProvisioner
import info.dourok.voicebot.data.Settings
import info.dourok.voicebot.mcp.DeviceTools
import info.dourok.voicebot.mcp.RemoteMcpServers
import info.dourok.voicebot.data.maskApiKey
import info.dourok.voicebot.data.model.DeviceInfo
import info.dourok.voicebot.domain.bluetooth.BtController
import info.dourok.voicebot.domain.bluetooth.BtResult
import info.dourok.voicebot.domain.voice.AddressAnnouncement
import info.dourok.voicebot.domain.voice.AudioPlayback
import info.dourok.voicebot.domain.voice.AppLog
import info.dourok.voicebot.domain.voice.ConversationLog
import info.dourok.voicebot.domain.voice.LedIndicator
import info.dourok.voicebot.domain.voice.LedState
import info.dourok.voicebot.domain.voice.MediaCommands
import info.dourok.voicebot.domain.voice.MediaPlaybackState
import info.dourok.voicebot.domain.voice.MediaSessionState
import info.dourok.voicebot.domain.voice.MicTest
import info.dourok.voicebot.domain.voice.ServerAudioParams
import info.dourok.voicebot.domain.voice.TextCommands
import info.dourok.voicebot.media.LocalMusicPlayer
import info.dourok.voicebot.net.SpeakerAddress
import info.dourok.voicebot.update.UpdateManager
import info.dourok.voicebot.weather.LocationManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import info.dourok.voicebot.net.withBundledRoots
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device web control panel (like aiboxplus's control center). Serves a single page + a small
 * JSON API on [PORT] so a phone/PC on the same wifi can tweak EQ / volume / wake sensitivity / mic
 * gain, view the chat transcript and restart the app — without rebuilding.
 *   http://<r1-ip>:8088
 */
@Singleton
class ControlServer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playback: AudioPlayback,
    private val led: LedIndicator,
    private val bt: BtController,
    private val deviceInfo: DeviceInfo,
) : NanoHTTPD(PORT) {

    /** versionName of the installed build, reported to the OTA endpoint and shown in the panel. */
    val appVersion: String by lazy {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) { "" }
    }

    fun startServer() {
        // Lend the volume control to the assistant's tools (see DeviceActions for why).
        info.dourok.voicebot.mcp.DeviceActions.setVolume = { setVolume(it) }
        info.dourok.voicebot.mcp.DeviceActions.getVolume = { currentVolumePercent() }
        try {
            start(SOCKET_READ_TIMEOUT, false)
            Log.i(TAG, "control panel running on :$PORT")
        } catch (e: Exception) {
            Log.e(TAG, "start failed: ${e.message}")
        }
        Thread({ watchAddress() }, "address-watch").apply { isDaemon = true }.start()
        // Other speakers and displays find this one over UDP (link/SpeakerLink); lead a group if set.
        try {
            info.dourok.voicebot.link.SpeakerLink.start(context, deviceInfo.mac_address, appVersion)
            info.dourok.voicebot.link.GroupSync.refresh()
        } catch (e: Exception) {
            Log.e(TAG, "speaker link: ${e.message}")
        }
        // An update replaces the package, and with it every alarm AlarmManager held for it.
        try { info.dourok.voicebot.alarm.AlarmScheduler.reschedule(context) } catch (e: Exception) { }
        // Fetch the added MCP servers' tools now, so the first conversation after boot has them.
        DeviceTools.remoteServers
    }

    /**
     * Has the speaker read its network address out when the owner needs to hear it: when the
     * address is not the one they were last told (a router that hands out a different one, a move
     * to another Wi-Fi), and when the speaker has just been activated on the server -- first set
     * up, or deleted from the account and added again. Neither must leave them unable to find
     * this panel. See [SpeakerAddress] and [info.dourok.voicebot.domain.voice.VoiceAssistant],
     * which does the talking.
     *
     * Whether the speaker is registered is only known from the last time the server was asked,
     * so it is asked again after every voice session: a speaker removed from its account while it
     * was running learns that when somebody talks to it and the server answers with an activation
     * code. From then on the server is asked every few seconds, and the address is read out as
     * soon as the code has been entered.
     *
     * Never at night, over a conversation or over a song.
     */
    private fun watchAddress() {
        var seen = ""
        var nextTryAt = 0L
        var seenSessions = AddressAnnouncement.sessions
        var nextOtaAt = 0L
        var waitingForActivation = false
        var activationAsks = 0
        try {
            Thread.sleep(ADDRESS_FIRST_LOOK_MS)
            while (true) {
                try {
                    val ip = SpeakerAddress.current()
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (ip != seen) {
                        seen = ip
                        nextTryAt = 0L
                        AddressAnnouncement.failures = 0
                    }
                    val canAsk = Settings.otaUrl.isNotBlank() && SpeakerAddress.isAddress(ip)

                    // Somebody has talked to the speaker since the last look: is it still registered?
                    val sessions = AddressAnnouncement.sessions
                    if (sessions != seenSessions && canAsk && now >= nextOtaAt) {
                        seenSessions = sessions
                        activationAsks = 0
                        nextOtaAt = now + ADDRESS_OTA_GAP_MS
                        ServerProvisioner.provision(deviceInfo, quiet = true)
                    }

                    if (ServerProvisioner.activationCode.isNotBlank()) {
                        // Not registered: wait for the owner to enter the code, asking as we go.
                        if (!waitingForActivation) {
                            waitingForActivation = true
                            AppLog.w("Loa chưa được kích hoạt trên máy chủ, mã: ${ServerProvisioner.activationCode} -> chờ nhập mã")
                        }
                        if (canAsk && now >= nextOtaAt && activationAsks < ADDRESS_MAX_ACTIVATION_ASKS) {
                            activationAsks++
                            val answered = ServerProvisioner.provision(deviceInfo, quiet = true).ok
                            nextOtaAt = now + (if (answered) ADDRESS_ACTIVATION_POLL_MS else ADDRESS_RETRY_MS)
                        }
                    } else {
                        if (waitingForActivation) {
                            // Activated a moment ago: tell the owner the address, changed or not.
                            waitingForActivation = false
                            Settings.lastAnnouncedIp = ""
                            nextTryAt = 0L
                            AddressAnnouncement.failures = 0
                            AppLog.i("Loa vừa được kích hoạt trên máy chủ -> sẽ đọc địa chỉ IP")
                        }
                        val due = Settings.announceIp &&
                            SpeakerAddress.worthAnnouncing(ip, Settings.lastAnnouncedIp) &&
                            now >= nextTryAt && AddressAnnouncement.failures < ADDRESS_MAX_TRIES &&
                            !addressQuietHour() &&
                            !info.dourok.voicebot.domain.voice.VoiceDebugState.awake &&
                            !LocalMusicPlayer.isActive
                        if (due) {
                            nextTryAt = now + ADDRESS_RETRY_MS * (AddressAnnouncement.failures + 1)
                            AddressAnnouncement.flow.tryEmit(ip)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "address watch: ${e.message}")
                }
                Thread.sleep(ADDRESS_LOOK_MS)
            }
        } catch (e: InterruptedException) {
            // the process is going away
        }
    }

    /** Late evening and night by the owner's clock. A clock not yet set is never "night". */
    private fun addressQuietHour(): Boolean {
        val now = java.util.Calendar.getInstance(LocationManager.zone)
        if (now.get(java.util.Calendar.YEAR) < 2024) return false
        return SpeakerAddress.quietHour(now.get(java.util.Calendar.HOUR_OF_DAY))
    }

    override fun serve(session: IHTTPSession): Response = try {
        when (session.uri) {
            "/", "/index.html" -> serveAsset()
            "/api/state" -> json(buildState())
            "/api/set" -> {
                val ok = handleSet(session)
                json(if (ok) """{"ok":true}""" else """{"ok":false,"error":"missing key or value"}""")
            }
            "/api/say" -> {
                session.parameters["text"]?.firstOrNull()?.takeIf { it.isNotBlank() }
                    ?.let { TextCommands.flow.tryEmit(it.trim()) }
                json("""{"ok":true}""")
            }
            "/api/led" -> {
                session.parameters["state"]?.firstOrNull()?.let { previewLed(it) }
                json("""{"ok":true}""")
            }
            "/api/restart" -> json("""{"ok":true}""").also { AppLog.i("Khởi động lại app theo yêu cầu"); scheduleRestart() }
            "/api/mic/start" -> { MicTest.start(session.parameters["agc"]?.firstOrNull() == "1"); json("""{"ok":true}""") }
            "/api/mic/stop" -> { MicTest.stop(); json("""{"ok":true,"bytes":${MicTest.sizeBytes()}}""") }
            "/api/mic/rec.wav" -> serveWav()
            "/api/setup/llm" -> { handleSet(session); json("""{"ok":true}""") }  // legacy alias, unused by control.html
            "/api/setup/wake" -> {
                session.parameters["engine"]?.firstOrNull()?.let { Settings.wakeEngine = it }
                json("""{"ok":true}""")
            }
            "/api/setup/server" -> json(handleSetupServer(session))
            "/api/llm/models" -> json(handleLlmModels(session))
            "/api/llm/test" -> json(handleLlmTest(session))
            "/api/ha/devices" -> json(handleHaDevices(session))
            "/api/ha/test" -> json(handleHaTest(session))
            "/api/ha/states" -> json(handleHaStates())
            "/api/ha/pipelines" -> json(handleHaPipelines())
            "/api/ha/assist" -> json(if (sameOrigin(session)) handleHaAssist(session) else FOREIGN_ORIGIN)
            "/api/ha/control" -> json(if (sameOrigin(session)) handleHaControl(session) else FOREIGN_ORIGIN)
            // MCP servers whose tools the assistant may use (mcp/RemoteMcpServers). Tokens go in
            // POST bodies and never come back out; a blank token keeps the saved one.
            "/api/mcp/state" -> json(DeviceTools.remoteServers.stateJson())
            "/api/mcp/refresh" -> { DeviceTools.remoteServers.refreshAll(); json(DeviceTools.remoteServers.stateJson()) }
            "/api/mcp/save" -> json(if (sameOrigin(session)) handleMcpSave(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/mcp/test" -> json(if (sameOrigin(session)) handleMcpTest(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/media/search" -> json(handleMediaSearch(param(session, "q")))
            "/api/media/play" -> json(handleMediaPlay(session))
            // With a music server configured the song plays on this device (LocalMusicPlayer);
            // without one these go to the xiaozhi server over the voice channel, as upstream.
            "/api/media/seek" -> {
                param(session, "position_s").toIntOrNull()?.let {
                    if (onDevice()) LocalMusicPlayer.seekTo(it)
                    else MediaCommands.flow.tryEmit(MediaCommands.Command.Seek(it))
                }
                json("""{"ok":true}""")
            }
            "/api/media/next" -> {
                if (onDevice()) LocalMusicPlayer.next() else MediaCommands.flow.tryEmit(MediaCommands.Command.Next)
                json("""{"ok":true}""")
            }
            "/api/media/pause" -> {
                if (onDevice()) LocalMusicPlayer.pause() else MediaCommands.flow.tryEmit(MediaCommands.Command.Pause)
                json("""{"ok":true}""")
            }
            "/api/media/resume" -> {
                if (onDevice()) LocalMusicPlayer.resume() else MediaCommands.flow.tryEmit(MediaCommands.Command.Resume)
                json("""{"ok":true}""")
            }
            "/api/media/stop" -> {
                if (onDevice()) LocalMusicPlayer.stop() else MediaCommands.flow.tryEmit(MediaCommands.Command.Stop)
                json("""{"ok":true}""")
            }
            "/api/media/state" -> json(buildMediaState())
            // The player's spectrum bars. Polled several times a second while a song plays and
            // the Media tab is open, so it is its own tiny reply rather than part of the state.
            "/api/media/spectrum" -> json(if (localMusic()) LocalMusicPlayer.spectrumJson() else """{"ok":false}""")
            // Stop / resume listening for the wake word, and call the assistant by hand.
            "/api/voice/pause" -> {
                val on = param(session, "on") == "1"
                info.dourok.voicebot.domain.voice.VoiceGate.paused = on
                if (on) {
                    info.dourok.voicebot.domain.voice.VoiceCommands.flow.tryEmit(
                        info.dourok.voicebot.domain.voice.VoiceCommands.Command.SLEEP
                    )
                }
                AppLog.i(if (on) "Tắt nghe: loa bỏ qua từ đánh thức" else "Nghe lại từ đánh thức")
                json("""{"ok":true,"paused":$on}""")
            }
            "/api/voice/wake" -> {
                info.dourok.voicebot.domain.voice.VoiceCommands.flow.tryEmit(
                    info.dourok.voicebot.domain.voice.VoiceCommands.Command.WAKE
                )
                json("""{"ok":true}""")
            }
            // The speaker's own Wi-Fi: what is in range, and moving it to another network. The
            // two calls that change something carry their values in the body (a password must not
            // sit in a URL) and are refused when another web site is the one asking.
            "/api/wifi/state" -> json(wifi.stateJson())
            "/api/wifi/scan" -> json(wifi.scan())
            // The networks in range as plain text lines, for the installer scripts.
            "/api/wifi/list" -> newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", wifi.listText())
            // The speaker's own Wi-Fi network, for when it is on none (see WifiSetup).
            "/api/wifi/connect" -> json(if (sameOrigin(session)) wifi.connect(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/wifi/forget" -> json(if (sameOrigin(session)) wifi.forget(bodyOf(session)) else FOREIGN_ORIGIN)
            // The picture behind the panel's chat, kept on the speaker so every device shows it.
            "/api/chat/bg" -> serveChatBackground()
            "/api/chat/bg/set" -> json(if (sameOrigin(session)) ChatBackground.save(context.filesDir, bodyOf(session)) else FOREIGN_ORIGIN)
            // An animated picture, sent as it is (PUT, the file as the body) rather than redrawn.
            "/api/chat/bg/put" -> json(if (sameOrigin(session)) ChatBackground.saveFile(context.filesDir, uploadOf(session, ChatBackground.MAX_RAW_BYTES.toLong())) else FOREIGN_ORIGIN)
            "/api/chat/bg/style" -> json(if (sameOrigin(session)) ChatBackground.setStyle(context.filesDir, bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/chat/bg/clear" -> json(ChatBackground.clear(context.filesDir))
            // Internet radio: the station list for the panel, play by key, and the relay the
            // on-device player reads the stream through (see MusicService.radioTrack).
            // The owner's settings as a file, and back (data/SettingsBackup). No secrets in it.
            "/api/backup/export" -> if (sameOrigin(session)) serveBackup() else json(FOREIGN_ORIGIN)
            "/api/backup/import" -> json(if (sameOrigin(session)) handleBackupImport(bodyOf(session)) else FOREIGN_ORIGIN)
            // Alarms (tab System → Báo thức): the list and the next ring, saving it, the sounds the
            // owner uploads, a short test, and switching off one that rings. See alarm/*.
            "/api/alarm/state" -> json(buildAlarmState())
            "/api/alarm/save" -> json(if (sameOrigin(session)) handleAlarmSave(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/alarm/stop" -> {
                info.dourok.voicebot.alarm.AlarmRinger.stop("tắt từ trang điều khiển")
                json("""{"ok":true}""")
            }
            "/api/alarm/test" -> {
                val sound = param(session, "sound").ifBlank { info.dourok.voicebot.alarm.AlarmBook.DEFAULT_SOUND }
                info.dourok.voicebot.alarm.AlarmRinger.start(context, sound, "", "", testSeconds = 12)
                json("""{"ok":true}""")
            }
            "/api/alarm/sound/put" -> json(
                if (!sameOrigin(session)) FOREIGN_ORIGIN
                else alarmResult(
                    info.dourok.voicebot.alarm.AlarmBook.saveSound(
                        context.filesDir,
                        uploadOf(session, info.dourok.voicebot.alarm.AlarmBook.MAX_SOUND_BYTES),
                        param(session, "name"),
                    )
                )
            )
            "/api/alarm/sound/delete" -> json(
                if (!sameOrigin(session)) FOREIGN_ORIGIN
                else {
                    info.dourok.voicebot.alarm.AlarmBook.deleteSound(context.filesDir, param(session, "name"))
                    buildAlarmState()
                }
            )
            // Speakers playing together (link/GroupSync). The follower calls need the X-DBR-Group
            // header, which a page from another site cannot send.
            "/api/group/play" -> json(if (fromGroup(session)) info.dourok.voicebot.link.GroupSync.follow(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/group/go" -> json(if (fromGroup(session)) info.dourok.voicebot.link.GroupSync.go(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/group/cmd" -> json(if (fromGroup(session)) info.dourok.voicebot.link.GroupSync.command(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/group/state" -> json(buildGroupState())
            "/api/group/scan" -> json(handleGroupScan())
            "/api/group/save" -> json(if (sameOrigin(session)) handleGroupSave(bodyOf(session)) else FOREIGN_ORIGIN)
            "/api/group/volume" -> json(
                if (!sameOrigin(session)) FOREIGN_ORIGIN
                else """{"ok":${info.dourok.voicebot.link.GroupSync.memberVolume(param(session, "ip"), param(session, "v").toIntOrNull() ?: 50)}}"""
            )
            "/api/radio/stations" -> json(buildRadioStations())
            // YouTube in the panel: the search runs here (a web page cannot ask YouTube itself),
            // the video plays in YouTube's embedded player on the phone -- see YouTubeSearch.
            "/api/yt/search" -> json(info.dourok.voicebot.media.YouTubeSearch.searchJson(param(session, "q")))
            // ...and to play one ON THE SPEAKER, the music server fetches its audio (yt-dlp) and
            // serves it as MP3 at /stream_mp3?id=yt_<id>; this asks it to get that ready.
            "/api/yt/prepare" -> json(handleYoutubePrepare(param(session, "id")))
            // A YouTube video: sound on this speaker, pictures on the display (MusicService.videoTrack);
            // the display reads the pictures from /video_mjpeg here, paced by the sound (VideoRelay).
            "/api/video/play" -> json(if (sameOrigin(session)) handleVideoPlay(session) else FOREIGN_ORIGIN)
            "/video_mjpeg" -> serveVideoFrames(param(session, "id"))
            // Podcasts: the built-in list, Apple's directory for search, a show's episodes, and
            // the relay the on-device player reads an episode through (see Podcasts).
            "/api/podcast/shows" -> json(buildPodcastShows())
            "/api/podcast/search" -> json(info.dourok.voicebot.media.Podcasts.searchJson(param(session, "q"), userAgent()))
            "/api/podcast/episodes" -> json(
                info.dourok.voicebot.media.Podcasts.episodesJson(
                    param(session, "show"), param(session, "apple").toLongOrNull() ?: 0L, userAgent()
                )
            )
            "/podcast/stream" -> servePodcastStream(session)
            // A music-server song over https, for the on-device player (see playableMusicUrl).
            "/music/stream" -> serveMusicStream(session)
            "/api/radio/play" -> json(handleRadioPlay(param(session, "id")))
            "/radio/stream" -> serveRadioStream(param(session, "id"))
            // Where the speaker is: city search, the chosen place, local time and weather there.
            "/api/location/search" -> json(LocationManager.search(param(session, "q")))
            "/api/location/set" -> json(handleLocationSet(session))
            "/api/location/clear" -> { LocationManager.clearPlace(); json(LocationManager.stateJson()) }
            "/api/weather" -> json(LocationManager.stateJson())
            // Over-the-air update of the app itself. check/install only start the work and
            // answer with the state as it is now; the panel polls /api/update/state for the rest.
            "/api/update/state" -> json(UpdateManager.stateJson())
            "/api/update/check" -> { UpdateManager.check(); json(UpdateManager.stateJson()) }
            "/api/update/install" -> { UpdateManager.install(); json(UpdateManager.stateJson()) }
            "/api/logs" -> json(buildLogs(param(session, "since").toLongOrNull() ?: 0L))
            "/api/logs/clear" -> { AppLog.clear(); AppLog.i("Đã xoá log"); json("""{"ok":true}""") }
            // Bluetooth audio out. Its own endpoint, polled only while the card is open: a scan's
            // results change every second and /api/state is polled 1.5s forever by every browser in
            // the house. Same split as /api/media/state.
            "/api/bt/state" -> json(buildBtState())
            "/api/bt/enable" -> json(bt.setEnabled(param(session, "on") == "1"))
            "/api/bt/scan/start" -> json(bt.startScan())
            "/api/bt/scan/stop" -> { bt.stopScan(); json("""{"ok":true}""") }
            "/api/bt/pair" -> json(bt.pair(param(session, "addr")))
            "/api/bt/connect" -> json(bt.connect(param(session, "addr")))
            "/api/bt/disconnect" -> json(bt.disconnect(param(session, "addr")))
            "/api/bt/forget" -> json(bt.forget(param(session, "addr")))
            "/api/bt/auto" -> {
                bt.setAutoReconnect(param(session, "on") == "1")
                json("""{"ok":true}""")
            }
            "/api/news/save" -> json(handleNewsSave(session))
            // "Phát thử" is just the spoken request, typed: the server's get_news_bulletin tool
            // does the rest. Same path as /api/say and as the daily alarm, so all three triggers
            // share one proven route instead of a bespoke connection mode.
            "/api/news/test" -> {
                TextCommands.flow.tryEmit(NEWS_PHRASE)
                json("""{"ok":true}""")
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "404")
        }
    } catch (e: Exception) {
        Log.e(TAG, "serve ${session.uri}: ${e.message}")
        newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.message ?: "error")
    }

    /**
     * Returns false when key/value is missing so the caller can report a real failure instead of
     * the blind {"ok":true} this used to send regardless of outcome.
     *
     * Long values (e.g. the Assistant persona, which can run several KB) are sent in the POST body
     * instead of the query string — a query string carrying a whole system prompt can exceed the
     * request-line/URL length ceiling and silently truncate, while still returning 200. A caller
     * using body-based transport (no `value` in the query string, only `key`) is identified by that
     * absence: for such a POST, an empty/zero-length body legitimately means "save empty" (e.g.
     * clearing the Assistant persona back to the server default), not "value missing" — so it
     * defaults to "" rather than failing. Callers still using the query-string `value` param (the
     * short-field `set()` JS helper) are unaffected.
     */
    private fun handleSet(session: IHTTPSession): Boolean {
        val key = session.parameters["key"]?.firstOrNull() ?: return false
        val queryValue = session.parameters["value"]?.firstOrNull()
        val v: String = if (queryValue != null) {
            queryValue
        } else if (session.method == NanoHTTPD.Method.POST) {
            val body = HashMap<String, String>()
            try {
                session.parseBody(body)
            } catch (e: Exception) {
                Log.e(TAG, "parseBody for /api/set: ${e.message}")
            }
            body["postData"] ?: ""
        } else {
            return false
        }
        when (key) {
            "wake_sensitivity" -> Settings.wakeSensitivity = v
            "wake_sensitivity_speaking" -> Settings.wakeSensitivitySpeaking = v
            "mai_oi_threshold" -> Settings.maiOiThreshold = v
            "mai_oi_threshold_speaking" -> Settings.maiOiThresholdSpeaking = v
            "mic_gain" -> v.toFloatOrNull()?.let { Settings.micGain = it }
            "mic_source" -> v.toIntOrNull()?.let { Settings.micSource = it }
            "agc_enabled" -> Settings.agcEnabled = v == "true"
            "agc_target" -> v.toFloatOrNull()?.let { Settings.agcTarget = it }
            "agc_max_gain" -> v.toFloatOrNull()?.let { Settings.agcMaxGain = it }
            "led_idle" -> Settings.ledIdle = v
            "led_listening" -> Settings.ledListening = v
            "led_speaking" -> Settings.ledSpeaking = v
            "led_music" -> Settings.ledMusic = v
            "playback_sr" -> v.toIntOrNull()?.let { Settings.playbackSampleRate = it }
            "playback_ch" -> v.toIntOrNull()?.let { Settings.playbackChannels = it }
            "eq_enabled" -> { Settings.eqEnabled = v == "true"; playback.applyAudioSettings() }
            "eq_bands" -> {
                Settings.eqBands = v.split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
                playback.applyAudioSettings()
            }
            "loudness_mb" -> v.toIntOrNull()?.let {
                Settings.loudnessMb = it; playback.applyAudioSettings()
            }
            "volume" -> v.toIntOrNull()?.let { setVolume(it) }
            "llm_provider" -> Settings.llmProvider = v
            "llm_base_url" -> Settings.llmBaseUrl = v
            "llm_api_key" -> Settings.llmApiKey = v
            "llm_model" -> Settings.llmModel = v
            "llm_transport" -> Settings.llmTransport = v
            "wake_engine" -> Settings.wakeEngine = v
            "ota_url" -> Settings.otaUrl = v
            "music_url" -> Settings.musicUrl = v
            "auto_update" -> Settings.autoUpdate = v == "true"
            "pause_on_music" -> Settings.pauseOnMusic = v == "true"
            "announce_ip" -> Settings.announceIp = v == "true"
            "speaker_name" -> Settings.speakerName = v
            "ha_url" -> Settings.haUrl = v
            "ha_url_remote" -> Settings.haUrlRemote = v
            "ha_agent_id" -> Settings.haAgentId = v
            "ha_pipeline" -> Settings.haPipeline = v
            "voice_server" -> Settings.voiceServer = if (v == "ha") "ha" else "xiaozhi"
            "ha_token" -> Settings.haToken = v
            "ha_devices" -> Settings.haDevices = v
            "custom_prompt" -> Settings.customPrompt = v
        }
        return true
    }

    /** Counts previews, so that only the latest one puts the ring back afterwards. */
    private val ledPreviews = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Show one state's effect on the ring because somebody is choosing it in the panel -- and put
     * the ring back a few seconds later, or it would go on showing "listening" over a speaker that
     * is doing nothing until the next real change of state.
     */
    private fun previewLed(name: String) {
        val shown = when (name) {
            "listening" -> LedState.LISTENING
            "speaking" -> LedState.SPEAKING
            "music" -> LedState.MUSIC
            else -> LedState.IDLE
        }
        led.preview(shown)
        val ticket = ledPreviews.incrementAndGet()
        Thread {
            try {
                Thread.sleep(LED_PREVIEW_MS)
            } catch (e: InterruptedException) {
                return@Thread
            }
            if (ticket != ledPreviews.get()) return@Thread   // a newer preview owns the ring now
            val voice = info.dourok.voicebot.domain.voice.VoiceDebugState
            val real = when {
                !voice.awake -> LedState.IDLE
                voice.voiceState == "LISTENING" -> LedState.LISTENING
                voice.voiceState == "SPEAKING" -> LedState.SPEAKING
                else -> LedState.IDLE
            }
            if (real != shown) led.preview(real)
        }.start()
    }

    /**
     * The hardware scale is coarse — STREAM_MUSIC on the R1 has 15 steps, so one step is ~6.7%.
     * Both this and [buildState]'s read-back round to the NEAREST step: integer division truncates,
     * which always lands low and by up to a full step, and the two truncations compounded — 39%
     * became step 5, which then reported back as 33%.
     */
    private fun setVolume(percent: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val step = Math.round(percent.coerceIn(0, 100) * max / 100f).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
        // And again for the Bluetooth output, which the call above does not reach -- see
        // BtController.applyOutputVolume. Harmless when nothing is connected: it refuses.
        bt.applyOutputVolume(step)
        Settings.volume = percent
    }

    /** Volume as the listener hears it, 0..100. */
    private fun currentVolumePercent(): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        // While a speaker is connected the index that decides loudness is the Bluetooth one.
        val btIndex = bt.outputVolumeIndex()
        val cur = if (btIndex >= 0) btIndex else am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) Math.round(cur * 100f / max) else 0
    }

    private fun buildState(): String {
        val o = JSONObject()
        o.put("wake_sensitivity", Settings.wakeSensitivity)
        o.put("wake_sensitivity_speaking", Settings.wakeSensitivitySpeaking)
        o.put("mai_oi_threshold", Settings.maiOiThreshold)
        o.put("mai_oi_threshold_speaking", Settings.maiOiThresholdSpeaking)
        o.put("mic_gain", Settings.micGain.toDouble())
        o.put("mic_source", Settings.micSource)
        o.put("agc_enabled", Settings.agcEnabled)
        o.put("agc_target", Settings.agcTarget.toDouble())
        o.put("agc_max_gain", Settings.agcMaxGain.toDouble())
        o.put("led_idle", Settings.ledIdle)
        o.put("led_listening", Settings.ledListening)
        o.put("led_speaking", Settings.ledSpeaking)
        o.put("led_music", Settings.ledMusic)
        o.put("playback_sr", Settings.playbackSampleRate)
        o.put("playback_ch", Settings.playbackChannels)
        // What the server said it would send, so the panel can show a mismatch rather than let
        // somebody hear one. -1 until a hello has arrived -- see ServerAudioParams.
        o.put("server_sr", info.dourok.voicebot.domain.voice.ServerAudioParams.sampleRate)
        o.put("server_ch", info.dourok.voicebot.domain.voice.ServerAudioParams.channels)
        o.put("eq_enabled", Settings.eqEnabled)
        o.put("eq_bands", JSONArray(Settings.eqBands.toList()))
        o.put("loudness_mb", Settings.loudnessMb)
        o.put("mic_recording", MicTest.recording)   // để UI biết bản ghi 30s tự dừng

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        // While a speaker is connected the index that decides loudness is the Bluetooth one, not the
        // one getStreamVolume answers with -- reporting the latter is how the panel came to show
        // 100% over an output sitting at 6 of 15.
        val btIndex = bt.outputVolumeIndex()
        val cur = if (btIndex >= 0) btIndex else am.getStreamVolume(AudioManager.STREAM_MUSIC)
        o.put("volume", if (max > 0) Math.round(cur * 100f / max) else 0)
        // Lets the UI build a slider that can only express values the hardware can actually hold.
        o.put("volume_steps", max)

        playback.eqInfo()?.let { eq ->
            o.put("eq", JSONObject().apply {
                put("freqs", JSONArray(eq.freqsHz.toList()))
                put("min", eq.minMb)
                put("max", eq.maxMb)
            })
        }

        val chat = JSONArray()
        ConversationLog.recent().forEach {
            chat.put(JSONObject().put("sender", it.sender).put("text", it.text).put("time", it.time))
        }
        o.put("chat", chat)

        // ── Generic client config (Setup tab). The API key is NEVER returned raw — masked only. ──
        o.put("llm_provider", Settings.llmProvider)
        o.put("llm_base_url", Settings.llmBaseUrl)
        o.put("llm_api_key_masked", maskApiKey(Settings.llmApiKey))
        o.put("llm_api_key_set", Settings.llmApiKey.isNotEmpty())
        o.put("llm_model", Settings.llmModel)
        o.put("llm_transport", Settings.llmTransport)
        o.put("wake_engine", Settings.wakeEngine)
        o.put("ota_url", Settings.otaUrl)
        o.put("music_url", Settings.musicUrl)
        o.put("music_preset", info.dourok.voicebot.data.AppConfig.MUSIC_URL)
        o.put("ws_url", Settings.wsUrl)
        // Identity the server knows this device by, and the code its owner types into the server
        // console while it is still unbound ("" once bound). See ServerProvisioner.
        o.put("device_id", deviceInfo.mac_address)
        o.put("app_version", appVersion)
        o.put("activation_code", ServerProvisioner.activationCode)
        o.put("activation_msg", ServerProvisioner.activationMessage)
        o.put("ota_checked_ms", ServerProvisioner.lastCheckMs)
        // Enough for the panel to light its "bản mới" notice without a second poll.
        o.put("update_available", UpdateManager.isUpdateAvailable)
        o.put("update_version", UpdateManager.latestName)
        // TTS host derived from the configured WS host (de-hardcode); empty until a server is set.
        o.put("tts_host", ttsHostFromWs(Settings.wsUrl))
        // Home Assistant — token NEVER returned raw, masked only.
        o.put("ha_url", Settings.haUrl)
        o.put("ha_url_remote", Settings.haUrlRemote)
        o.put("ha_agent_id", Settings.haAgentId)
        o.put("ha_pipeline", Settings.haPipeline)
        o.put("voice_server", Settings.voiceServer)
        o.put("ha_token_masked", maskApiKey(Settings.haToken))
        o.put("ha_token_set", Settings.haToken.isNotEmpty())
        o.put("ha_devices", Settings.haDevices)
        // Assistant persona override — plain text, no secret to mask.
        o.put("custom_prompt", Settings.customPrompt)

        // News bulletin (server does the actual work — core/news/*.py; this is just what the
        // panel needs to render the section + what NewsAlarmScheduler needs on-device).
        o.put("news_enabled", Settings.newsEnabled)
        o.put("news_time", Settings.newsTime)
        o.put("news_voice", Settings.newsVoice)
        val newsCategories = JSONArray()
        Settings.newsCategories.split(",").forEach { part ->
            val kv = part.split(":")
            if (kv.size == 2) {
                newsCategories.put(JSONObject().put("key", kv[0]).put("enabled", kv[1] == "1"))
            }
        }
        o.put("news_categories", newsCategories)
        // Live assistant state -- see VoiceDebugState for why this is exposed over HTTP rather
        // than only logged (the R1's logcat is drowned by its mic driver).
        o.put("voice_state", info.dourok.voicebot.domain.voice.VoiceDebugState.voiceState)
        o.put("voice_awake", info.dourok.voicebot.domain.voice.VoiceDebugState.awake)
        o.put("voice_paused", info.dourok.voicebot.domain.voice.VoiceGate.paused)
        o.put("pause_on_music", Settings.pauseOnMusic)
        o.put("announce_ip", Settings.announceIp)
        o.put("speaker_name", Settings.speakerName)
        o.put("displays", info.dourok.voicebot.link.SpeakerLink.displays())
        // An alarm ringing: the panel shows a "Tắt báo thức" bar wherever the owner is.
        o.put("alarm_ringing", info.dourok.voicebot.alarm.AlarmRinger.ringing?.let { r ->
            if (r.test) "" else (r.time + if (r.label.isNotEmpty()) " · ${r.label}" else "").ifBlank { "báo thức" }
        } ?: "")
        o.put("chat_bg", ChatBackground.stamp(context.filesDir))
        o.put("chat_bg_style", ChatBackground.style(context.filesDir))
        // The speaker is broadcasting its own Wi-Fi: the panel points at the card that ends that.
        o.put("wifi_hotspot", wifi.isHotspotOn())
        // True whenever the wake word is being ignored, whichever of the two reasons applies, so
        // the panel can say why the speaker is not answering to its name.
        o.put("wake_muted", !info.dourok.voicebot.domain.voice.VoiceGate.wakeWordAllowed)
        return o.toString()
    }

    // ── Generic client config helpers ──────────────────────────────────────
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .withBundledRoots()
        .build()

    /**
     * pytube_api runs alongside xiaozhi-server on a fixed port, and the server already points at it
     * (PYTUBE_BASE_URL in play_youtube.py). Deriving it from the configured server host the same way
     * [ttsHostFromWs] does keeps one source of truth instead of asking the user to type a host the
     * app can work out for itself.
     */
    private fun pytubeBase(): String {
        val ws = Settings.wsUrl
        if (ws.isBlank()) return ""
        return try {
            "http://${java.net.URI(ws).host}:$PYTUBE_PORT"
        } catch (e: Exception) { "" }
    }

    /** Base url of the DB-Robot music server, without a trailing slash; "" = not configured. */
    private fun musicBase(): String = Settings.musicUrl.trim().trimEnd('/')

    /** True when the Media tab should search and play through the music server on this device. */
    private fun localMusic(): Boolean = Settings.musicUrl.isNotBlank()

    /** Whether the panel's transport buttons drive this device's own player (see isLoaded). */
    private fun onDevice(): Boolean = localMusic() || LocalMusicPlayer.isLoaded

    private fun userAgent(): String = "db-robot-r1/$appVersion"

    // The music server searches and resolves the stream before it answers, which takes far longer
    // than the 15s the shared client allows.
    private val musicHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .withBundledRoots()
        .build()

    /**
     * GET {musicBase()}/stream_pcm?song= → reshaped as {"ok":true,"results":[...]}. The server
     * returns its single best match, so the list holds one song or none.
     */
    private fun handleMusicServerSearch(query: String): String {
        if (query.isBlank()) return """{"ok":true,"results":[]}"""
        return try {
            val url = "${musicBase()}/stream_pcm?song=${java.net.URLEncoder.encode(query, "UTF-8")}"
            val req = Request.Builder().url(url).get().build()
            val body = musicHttp.newCall(req).execute().use { it.body?.string().orEmpty() }
            val arr = JSONArray()
            info.dourok.voicebot.media.parseMusicServerSong(body)?.let {
                arr.put(
                    JSONObject()
                        .put("video_id", it.videoId).put("title", it.title)
                        .put("artist", it.artist).put("duration", it.duration)
                        .put("thumbnail", it.thumbnailUrl)
                )
            }
            """{"ok":true,"results":$arr}"""
        } catch (e: Exception) {
            AppLog.w("Không tìm được nhạc: ${e.message}")
            """{"ok":false,"error":${JSONObject.quote(e.message ?: "network error")}}"""
        }
    }

    /**
     * GET {musicBase()}/youtube?id= : the music server checks that the video's audio can be had
     * and fetches its stream address, so that playing "/stream_mp3?id=yt_<id>" starts at once.
     * A music server without the route answers 404 -- said so in words the owner can act on.
     */
    private fun handleYoutubePrepare(id: String): String {
        if (!info.dourok.voicebot.media.YouTubeSearch.validId(id)) return """{"ok":false,"error":"Mã video không hợp lệ."}"""
        if (!localMusic()) return """{"ok":false,"error":"Chưa cài máy chủ nhạc (tab System → Máy chủ nhạc)."}"""
        return try {
            val req = Request.Builder().url("${musicBase()}/youtube?id=$id").get().build()
            musicHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val j = try { JSONObject(body) } catch (e: Exception) { null }
                when {
                    resp.code == 404 && j == null ->
                        """{"ok":false,"error":"Máy chủ nhạc chưa hỗ trợ YouTube — cần cập nhật máy chủ nhạc."}"""
                    j != null && j.optBoolean("success", false) -> JSONObject()
                        .put("ok", true)
                        .put("video_id", j.optString("audio_url", "/stream_mp3?id=yt_$id"))
                        .put("title", j.optString("title", ""))
                        .put("artist", j.optString("artist", ""))
                        .put("thumbnail", j.optString("thumbnail", ""))
                        .put("duration_s", j.optInt("duration", 0))
                        .toString()
                    else -> {
                        val why = j?.optString("error", "").orEmpty().ifBlank { "HTTP ${resp.code}" }
                        AppLog.w("YouTube ra loa: máy chủ nhạc báo lỗi ($why)")
                        """{"ok":false,"error":${JSONObject.quote("Máy chủ nhạc không lấy được âm thanh: $why")}}"""
                    }
                }
            }
        } catch (e: Exception) {
            """{"ok":false,"error":${JSONObject.quote("Không nối được máy chủ nhạc (${e.message ?: "lỗi mạng"}).")}}"""
        }
    }

    private fun ttsHostFromWs(wsUrl: String): String {
        if (wsUrl.isBlank()) return ""
        return try {
            val u = java.net.URI(wsUrl)
            "http://${u.host}:8002"
        } catch (e: Exception) { "" }
    }

    private fun param(session: IHTTPSession, name: String): String =
        session.parameters[name]?.firstOrNull().orEmpty()

    private fun handleMcpSave(body: String): String {
        val merged = RemoteMcpServers.merge(body, Settings.mcpServers)
        Settings.mcpServers = merged
        DeviceTools.remoteServers.configure(merged)
        AppLog.i("Đã lưu ${org.json.JSONArray(merged).length()} máy chủ MCP")
        return DeviceTools.remoteServers.stateJson()
    }

    /** Body `{url, token}`; a blank token means the one saved for that address, so Test works after reload. */
    private fun handleMcpTest(body: String): String {
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val url = j.optString("url").trim()
        var token = j.optString("token")
        if (token.isEmpty()) {
            val saved = org.json.JSONArray(Settings.mcpServers)
            for (i in 0 until saved.length()) {
                val s = saved.optJSONObject(i) ?: continue
                if (s.optString("url").trim() == url) token = s.optString("token")
            }
        }
        return RemoteMcpServers.test(url, token)
    }

    /** The request body as text; empty when there is none or it cannot be read. */
    private fun bodyOf(session: IHTTPSession): String {
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            files["postData"] ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * A file sent as the body of a PUT: the path the server library left it at (it deletes the
     * file when the request ends), or "" when nothing came or it is larger than [maxBytes] -- in
     * which case the body is not read at all, so an oversized upload cannot fill the disk.
     */
    private fun uploadOf(session: IHTTPSession, maxBytes: Long): String {
        val size = session.headers["content-length"]?.toLongOrNull() ?: return ""
        if (size <= 0 || size > maxBytes) return ""
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            files["content"] ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * False when a browser says the request was made by a page from somewhere else. Every reply
     * here allows cross-origin reading, which is harmless for a volume slider; it must not also
     * let a web page the owner happens to have open move the speaker onto another network.
     */
    private fun sameOrigin(session: IHTTPSession): Boolean {
        val origin = session.headers["origin"] ?: return true
        val host = session.headers["host"] ?: return true
        return origin.substringAfter("://") == host
    }

    private val wifi by lazy {
        info.dourok.voicebot.net.WifiSetup(context, object : info.dourok.voicebot.net.WifiSetup.Host {
            override fun line(message: String) { AppLog.i(message) }
        })
    }

    private fun serveChatBackground(): Response {
        val file = ChatBackground.file(context.filesDir)
        val mime = if (file.isFile) ChatBackground.mime(file) else ""
        if (mime.isEmpty()) return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "no picture")
        // The panel asks for it as /api/chat/bg?v=<stamp>, so each picture can be cached for good.
        return newFixedLengthResponse(Response.Status.OK, mime, java.io.FileInputStream(file), file.length()).apply {
            addHeader("Cache-Control", "max-age=31536000, immutable")
        }
    }

    private fun deviceMac(): String =
        android.provider.Settings.Secure.getString(context.contentResolver, "android_id") ?: "r1-client"

    /**
     * Provision the WS endpoint from an OTA URL (the panel's Connect button). Flexible about
     * input: the trailing slash is optional, and if the OTA endpoint does not answer with a
     * websocket block the url is derived from the OTA host so Connect always yields something to
     * try. The request itself -- and the device identity it must carry -- lives in
     * [ServerProvisioner], shared with the automatic check at start-up.
     */
    private fun handleSetupServer(session: IHTTPSession): String {
        val ota = param(session, "ota").ifBlank { Settings.otaUrl }.trim()
        if (ota.isBlank()) return """{"ok":false,"error":"no ota url"}"""
        Settings.otaUrl = ota
        val r = ServerProvisioner.provision(deviceInfo, ota, deriveOnFailure = true)
        if (!r.ok) return """{"ok":false,"error":${JSONObject.quote(r.error)}}"""
        // What the previous server announced says nothing about this one; until the new one has
        // said hello the panel must not warn about (or vouch for) a format mismatch.
        ServerAudioParams.sampleRate = -1
        ServerAudioParams.channels = -1
        // The panel's fixed servers send along the audio format their server uses, because the two
        // ends cannot negotiate it and a wrong one plays as noise. Playback is opened once at
        // start-up, so a change only takes effect after a restart -- done here, so that picking a
        // server is one tap rather than a tap, two more settings and a restart.
        val sr = param(session, "sr").toIntOrNull()
        val ch = param(session, "ch").toIntOrNull()
        var restart = false
        if (sr != null && sr != Settings.playbackSampleRate) {
            Settings.playbackSampleRate = sr
            restart = true
        }
        if (ch != null && ch != Settings.playbackChannels) {
            Settings.playbackChannels = ch
            restart = true
        }
        if (restart) {
            AppLog.i("Đổi định dạng âm thanh theo máy chủ (${Settings.playbackSampleRate} Hz, ${Settings.playbackChannels} kênh) -> khởi động lại app")
            scheduleRestart()
        }
        return JSONObject()
            .put("ok", true)
            .put("restart", restart)
            .put("ws_url", r.wsUrl)
            .put("src", r.source)
            .put("activation_code", ServerProvisioner.activationCode)
            .put("activation_msg", ServerProvisioner.activationMessage)
            .toString()
    }

    /** GET <base_url>/models with the given key → return the model id list. */
    private fun handleLlmModels(session: IHTTPSession): String {
        val base = param(session, "base_url").ifBlank { Settings.llmBaseUrl }.trimEnd('/')
        val key = param(session, "api_key").ifBlank { Settings.llmApiKey }
        if (base.isBlank()) return """{"ok":false,"error":"no base_url"}"""
        return try {
            val req = Request.Builder().url("$base/models")
                .header("Authorization", "Bearer $key").get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return """{"ok":false,"error":"HTTP ${resp.code}"}"""
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")
                val ids = JSONArray()
                if (data != null) for (i in 0 until data.length())
                    data.optJSONObject(i)?.optString("id")?.let { ids.put(it) }
                """{"ok":true,"models":$ids}"""
            }
        } catch (e: Exception) {
            """{"ok":false,"error":${JSONObject.quote(e.message ?: "error")}}"""
        }
    }

    /** Validate creds with a tiny /chat/completions ping. Accepts plain-JSON OR SSE replies. */
    private fun handleLlmTest(session: IHTTPSession): String {
        val base = param(session, "base_url").ifBlank { Settings.llmBaseUrl }.trimEnd('/')
        val key = param(session, "api_key").ifBlank { Settings.llmApiKey }
        val model = param(session, "model")
        if (base.isBlank() || model.isBlank()) return """{"ok":false,"error":"base_url+model required"}"""
        val t0 = System.currentTimeMillis()
        return try {
            // NOTE: do NOT send stream:false — some gateways (e.g. OmniRoute combos) 503 with
            // "combo retry limit" when asked for non-streaming, since their pooled providers only
            // stream. We let the provider stream and parse plain-JSON OR SSE below.
            val payload = JSONObject()
                .put("model", model)
                .put("max_tokens", 16)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                .toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder().url("$base/chat/completions")
                .header("Authorization", "Bearer $key").post(payload).build()
            http.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    AppLog.e("Test AI model lỗi HTTP ${resp.code}")
                    return """{"ok":false,"error":${JSONObject.quote("HTTP ${resp.code}: ${txt.take(160)}")}}"""
                }
                // Reply may be a plain JSON object or an SSE stream ("data: {chunk}"). Accept both.
                val echoed = extractModelId(txt) ?: model
                val dt = System.currentTimeMillis() - t0
                AppLog.i("Test AI model OK: $echoed (${dt}ms)")
                """{"ok":true,"latency_ms":$dt,"model":${JSONObject.quote(echoed)}}"""
            }
        } catch (e: Exception) {
            """{"ok":false,"error":${JSONObject.quote(e.message ?: "error")}}"""
        }
    }

    /** Extract the "model" field from an OpenAI reply that may be plain JSON or an SSE stream. */
    private fun extractModelId(body: String): String? {
        val t = body.trim()
        if (t.startsWith("{")) {
            return runCatching { JSONObject(t).optString("model", "") }.getOrNull()?.ifBlank { null }
        }
        for (raw in t.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("data:")) continue
            val payload = line.removePrefix("data:").trim()
            if (payload.isEmpty() || payload == "[DONE]") continue
            val m = runCatching { JSONObject(payload).optString("model", "") }.getOrNull()
            if (!m.isNullOrBlank()) return m
        }
        return null
    }

    /** GET {ha_url}/api/states → every entity: [{entity_id, name, domain, state}] (homeassistant.local works too). */
    private fun handleHaDevices(session: IHTTPSession): String {
        val base = param(session, "ha_url").ifBlank { Settings.haUrl }
        val token = param(session, "token").ifBlank { Settings.haToken }
        return try {
            val arr = info.dourok.voicebot.ha.HomeAssistant.states(base, token)
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val id = e.optString("entity_id", "")
                if (id.isBlank()) continue
                val name = e.optJSONObject("attributes")?.optString("friendly_name", "") ?: ""
                out.put(JSONObject().put("entity_id", id).put("name", name).put("domain", id.substringBefore("."))
                    .put("state", e.optString("state")))
            }
            JSONObject().put("ok", true).put("devices", out).toString()
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
        }
    }

    /** The saved devices with what Home Assistant says about each, for the panel's list. */
    private fun handleHaStates(): String = try {
        val saved = info.dourok.voicebot.ha.HaDevices.parse(Settings.haDevices)
        val states = info.dourok.voicebot.ha.HomeAssistant.states()
        val byId = HashMap<String, JSONObject>()
        for (i in 0 until states.length()) states.optJSONObject(i)?.let { byId[it.optString("entity_id")] = it }
        val out = JSONArray()
        for (d in saved) {
            val s = byId[d.entityId]
            out.put(JSONObject().put("entity_id", d.entityId).put("label", d.label())
                .put("state", s?.optString("state") ?: "missing")
                .put("text", if (s == null) "không có trong Home Assistant" else info.dourok.voicebot.ha.HomeTools.describeState(d.domain(), s)))
        }
        JSONObject().put("ok", true).put("devices", out).toString()
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
    }

    /** Home Assistant's Assist pipelines and conversation agents, for the panel's lists ("Quét Assist"). */
    private fun handleHaPipelines(): String = try {
        val r = info.dourok.voicebot.ha.HaSocket.request("assist_pipeline/pipeline/list").optJSONObject("result") ?: JSONObject()
        val out = JSONArray()
        val list = r.optJSONArray("pipelines") ?: JSONArray()
        for (i in 0 until list.length()) {
            val p = list.optJSONObject(i) ?: continue
            out.put(JSONObject().put("id", p.optString("id")).put("name", p.optString("name"))
                .put("language", p.optString("language")).put("agent", p.optString("conversation_engine"))
                .put("stt", p.optString("stt_engine")).put("tts", p.optString("tts_engine")))
        }
        val agents = JSONArray()
        runCatching {
            val a = info.dourok.voicebot.ha.HaSocket.request("conversation/agent/list").optJSONObject("result")?.optJSONArray("agents")
            if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { agents.put(JSONObject().put("id", it.optString("id")).put("name", it.optString("name"))) }
        }
        JSONObject().put("ok", true).put("pipelines", out).put("preferred", r.optString("preferred_pipeline")).put("agents", agents).toString()
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
    }

    /** A sentence to Home Assistant's conversation agent from the panel (the "Test" of Agent/Assist). */
    private fun handleHaAssist(session: IHTTPSession): String = try {
        val t = info.dourok.voicebot.ha.HomeTools.assist(param(session, "text"))
        JSONObject(t).let { JSONObject().put("ok", it.optBoolean("success")).put("message", it.optString("message")).toString() }
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
    }

    /** One command from the panel (entity + action [+ value]), the same path the assistant's tool takes. */
    private fun handleHaControl(session: IHTTPSession): String = try {
        val v = param(session, "value").toDoubleOrNull() ?: Double.NaN
        info.dourok.voicebot.ha.HomeTools.control(param(session, "entity"), param(session, "action"), v)
            .let { JSONObject(it).put("ok", JSONObject(it).optBoolean("success")).toString() }
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
    }

    // ── Media Player ──────────────────────────────────────────────────────
    // Proxies to pytube_api (search/download-on-demand); playback itself is delegated to
    // MediaPlayerController. Follows the same OkHttp-proxy pattern as handleLlmModels/handleHaDevices.

    /** GET {pytubeBase()}/v3/search?q=&limit= → reshaped as {"ok":true,"results":[...]}. */
    private fun handleMediaSearch(query: String): String {
        if (localMusic()) return handleMusicServerSearch(query)
        val base = pytubeBase()
        if (base.isBlank()) return """{"ok":false,"error":"no server configured yet (Setup tab)"}"""
        if (query.isBlank()) return """{"ok":true,"results":[]}"""
        return try {
            val url = "$base/v3/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}&limit=15"
            val req = Request.Builder().url(url).get().build()
            val body = http.newCall(req).execute().use { it.body?.string().orEmpty() }
            val results = info.dourok.voicebot.media.parseSearchResults(body)
            val arr = JSONArray()
            results.forEach {
                arr.put(
                    JSONObject()
                        .put("video_id", it.videoId).put("title", it.title)
                        .put("artist", it.artist).put("duration", it.duration)
                        .put("thumbnail", it.thumbnailUrl)
                )
            }
            """{"ok":true,"results":$arr}"""
        } catch (e: Exception) {
            """{"ok":false,"error":${JSONObject.quote(e.message ?: "network error")}}"""
        }
    }

    /**
     * Best-effort download-percentage watcher: polls pytube_api's /v3/download_progress/<id>
     * whenever MediaSessionState's now-playing snapshot says a track is downloading. The download
     * itself is now triggered server-side (play_youtube.py's _download), not by this app -- this
     * just observes pytube_api's progress_hooks state, same endpoint as before, different trigger.
     * Runs for the lifetime of the app (started once from init{} below), not per-play.
     */
    @Volatile private var downloadPercent = -1
    @Volatile private var downloadPercentVideoId: String? = null

    init {
        Thread {
            while (true) {
                try {
                    Thread.sleep(700)
                    val np = MediaSessionState.nowPlaying.value
                    if (np.state == MediaPlaybackState.DOWNLOADING && np.videoId != null) {
                        if (np.videoId != downloadPercentVideoId) {
                            downloadPercentVideoId = np.videoId
                            downloadPercent = -1
                        }
                        val base = pytubeBase()
                        if (base.isNotBlank()) {
                            val req = Request.Builder().url("$base/v3/download_progress/${np.videoId}").get().build()
                            http.newCall(req).execute().use { resp ->
                                val percent = try {
                                    JSONObject(resp.body?.string().orEmpty()).optInt("percent", -1)
                                } catch (e: Exception) { -1 }
                                if (percent >= 0) downloadPercent = percent
                            }
                        }
                    } else {
                        downloadPercentVideoId = null
                        downloadPercent = -1
                    }
                } catch (e: Exception) {
                    // best-effort watcher -- ignore and let the next tick retry
                }
            }
        }.apply { isDaemon = true }.start()
    }

    /**
     * The panel POSTs the list it is displaying (JSON array, starting at the tapped song) in the
     * BODY, not the query string: 15 songs with titles + thumbnail URLs runs to several KB, and a
     * query string that long silently truncates while still returning 200 (the same trap the
     * Assistant persona hit in [handleSet]).
     */
    private fun handleMediaPlay(session: IHTTPSession): String {
        val body = HashMap<String, String>()
        try {
            session.parseBody(body)
        } catch (e: Exception) {
            Log.e(TAG, "parseBody for /api/media/play: ${e.message}")
            return """{"ok":false,"error":"could not read body"}"""
        }
        val root = try {
            JSONObject(body["postData"].orEmpty())
        } catch (e: Exception) {
            return """{"ok":false,"error":"body must be {items:[...],start_index:N}"}"""
        }
        val items = root.optJSONArray("items")
            ?: return """{"ok":false,"error":"items must be a JSON array"}"""
        if (items.length() == 0) return """{"ok":false,"error":"empty items"}"""
        // A podcast list always plays here: its episodes come through this device's own relay.
        val first = items.optJSONObject(0)?.optString("video_id", "").orEmpty()
        if (first.startsWith(info.dourok.voicebot.media.Podcasts.ID_PREFIX)) {
            val tracks = ArrayList<LocalMusicPlayer.Track>()
            for (i in 0 until items.length()) {
                val it = items.optJSONObject(i) ?: continue
                podcastTrack(it)?.let { t -> tracks.add(t) }
            }
            if (tracks.isEmpty()) return """{"ok":false,"error":"Danh sách tập đã cũ, mở lại podcast."}"""
            LocalMusicPlayer.play(tracks, root.optInt("start_index", 0).coerceIn(0, tracks.size - 1))
            return """{"ok":true}"""
        }
        if (localMusic()) {
            val base = musicBase()
            val tracks = ArrayList<LocalMusicPlayer.Track>()
            for (i in 0 until items.length()) {
                val it = items.optJSONObject(i) ?: continue
                val id = it.optString("video_id", "")
                if (id.isEmpty()) continue
                // A radio station in the queue is replayed as a station, not looked up as a song.
                val station = info.dourok.voicebot.media.MusicService.stationOf(id)
                if (station != null) {
                    tracks.add(info.dourok.voicebot.media.MusicService.radioTrack(station))
                    continue
                }
                if (id.startsWith(info.dourok.voicebot.media.Podcasts.ID_PREFIX)) {
                    podcastTrack(it)?.let { t -> tracks.add(t) }
                    continue
                }
                if (id.startsWith(LocalMusicPlayer.VIDEO_PREFIX)) {
                    val vid = id.removePrefix(LocalMusicPlayer.VIDEO_PREFIX)
                    tracks.add(info.dourok.voicebot.media.MusicService.videoTrack(
                        base, listOf(vid), it.optString("title", ""), it.optString("artist", ""),
                        durationSeconds(it.optString("duration", ""))))
                    continue
                }
                tracks.add(
                    LocalMusicPlayer.Track(
                        id = id,
                        title = it.optString("title", ""),
                        artist = it.optString("artist", ""),
                        thumbnail = it.optString("thumbnail", ""),
                        duration = it.optString("duration", ""),
                        url = info.dourok.voicebot.media.musicStreamUrl(base, id),
                    )
                )
            }
            if (tracks.isEmpty()) return """{"ok":false,"error":"no playable items"}"""
            LocalMusicPlayer.play(tracks, root.optInt("start_index", 0))
            return """{"ok":true}"""
        }
        MediaCommands.flow.tryEmit(
            MediaCommands.Command.Play(items.toString(), root.optInt("start_index", 0))
        )
        return """{"ok":true}"""
    }

    /**
     * Saves the whole News section atomically (unlike the per-field `set()` used elsewhere): the
     * checklist order + enabled flags only make sense together, not as independent key/value
     * writes. Body: {"enabled":bool,"time":"HH:mm","voice":"...","categories":[{"key":...,
     * "enabled":bool},...]} (array order = playback order). Persists locally (Settings, read by
     * NewsAlarmScheduler), re-derives the daily alarms, and best-effort pushes the same payload to
     * the server's durable copy (core/news/store.py) so a server restart doesn't lose it -- a
     * failed push isn't fatal, the device is still the source of truth for the next save.
     */
    private fun handleNewsSave(session: IHTTPSession): String {
        val body = HashMap<String, String>()
        try {
            session.parseBody(body)
        } catch (e: Exception) {
            Log.e(TAG, "parseBody for /api/news/save: ${e.message}")
            return """{"ok":false,"error":"could not read body"}"""
        }
        val root = try {
            JSONObject(body["postData"].orEmpty())
        } catch (e: Exception) {
            return """{"ok":false,"error":"body must be JSON"}"""
        }

        val enabled = root.optBoolean("enabled", false)
        val time = root.optString("time", "07:00")
        val voice = root.optString("voice", "")
        val categoriesArr = root.optJSONArray("categories") ?: JSONArray()
        val csvParts = mutableListOf<String>()
        for (i in 0 until categoriesArr.length()) {
            val c = categoriesArr.optJSONObject(i) ?: continue
            val key = c.optString("key", "")
            if (key.isBlank()) continue
            csvParts.add("$key:${if (c.optBoolean("enabled", true)) 1 else 0}")
        }

        Settings.newsEnabled = enabled
        Settings.newsTime = time
        Settings.newsVoice = voice
        if (csvParts.isNotEmpty()) Settings.newsCategories = csvParts.joinToString(",")

        AppLog.i("Lưu Bản tin: ${if (enabled) "bật $time" else "tắt"}, mục=[${csvParts.joinToString(",")}], giọng=$voice")
        info.dourok.voicebot.news.NewsAlarmScheduler.reschedule(context)

        val base = info.dourok.voicebot.news.NewsAlarmScheduler.serverHttpBase()
        if (base.isNotBlank()) {
            try {
                val deviceId = info.dourok.voicebot.news.NewsAlarmScheduler.deviceId(context)
                val payload = JSONObject()
                    .put("enabled", enabled)
                    .put("time", time)
                    .put("voice", voice)
                    .put("categories", categoriesArr)
                    .toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("$base/news/config?device_id=${java.net.URLEncoder.encode(deviceId, "UTF-8")}")
                    .post(payload).build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "news config push: HTTP ${resp.code}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "news config push failed: ${e.message}")
            }
        }
        return """{"ok":true}"""
    }

    /** Incremental: only entries newer than [since], so polling doesn't resend the whole buffer. */
    private fun buildLogs(since: Long): String {
        val arr = JSONArray()
        AppLog.since(since).forEach {
            arr.put(JSONObject()
                .put("seq", it.seq).put("lvl", it.level.name)
                .put("t", it.time).put("m", it.msg))
        }
        return JSONObject().put("last", AppLog.lastSeq()).put("items", arr).toString()
    }

    private fun buildMediaState(): String {
        if (localMusic()) return LocalMusicPlayer.snapshot()
        val np = MediaSessionState.nowPlaying.value
        val queueArr = JSONArray()
        MediaSessionState.queue.value.forEach {
            queueArr.put(
                JSONObject()
                    .put("video_id", it.videoId).put("title", it.title)
                    .put("artist", it.artist).put("thumbnail", it.thumbnail)
                    .put("duration", it.duration)
            )
        }
        return JSONObject()
            .put("state", np.state.name.lowercase())
            .put("video_id", np.videoId)
            .put("title", np.title)
            .put("artist", np.artist)
            .put("cover_url", np.thumbnail)
            .put("duration_s", np.durationS)
            .put("position_s", np.positionS)
            .put("download_percent", if (np.state == MediaPlaybackState.DOWNLOADING) downloadPercent else -1)
            .put("queue", queueArr)
            .toString()
    }

    /** GET {ha_url}/api/config → proves the URL and the token; tells the version, home name and address used. */
    private fun handleHaTest(session: IHTTPSession): String {
        val base = param(session, "ha_url").ifBlank { Settings.haUrl }
        val token = param(session, "token").ifBlank { Settings.haToken }
        return try {
            val c = info.dourok.voicebot.ha.HomeAssistant.info(base, token)
            JSONObject().put("ok", true).put("version", c.optString("version")).put("name", c.optString("location_name"))
                .put("host", info.dourok.voicebot.ha.HomeAssistant.resolvedHost(base))
                .put("lan", info.dourok.voicebot.ha.HomeAssistant.isLan(base)).toString()
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "lỗi").toString()
        }
    }

    private fun buildRadioStations(): String {
        val arr = JSONArray()
        info.dourok.voicebot.media.RadioStations.all().forEach {
            arr.put(JSONObject().put("id", it.key).put("name", it.name).put("short", it.shortName))
        }
        return JSONObject().put("ok", true).put("stations", arr).toString()
    }

    private fun fromGroup(session: IHTTPSession): Boolean =
        session.headers[info.dourok.voicebot.link.GroupSync.HEADER.lowercase()] == "1"

    private fun buildGroupState(): String {
        val members = JSONArray()
        info.dourok.voicebot.link.GroupSync.members().forEach {
            members.put(JSONObject().put("id", it.id).put("name", it.name).put("ip", it.ip))
        }
        return JSONObject()
            .put("ok", true)
            .put("name", Settings.speakerName)
            .put("id", deviceInfo.mac_address)
            .put("ip", info.dourok.voicebot.net.SpeakerAddress.current())
            .put("sync", Settings.groupSync)
            .put("members", members)
            .put("following", LocalMusicPlayer.groupFollower)
            .put("displays", info.dourok.voicebot.link.SpeakerLink.displays())
            .toString()
    }

    private fun handleGroupScan(): String {
        val found = JSONArray()
        info.dourok.voicebot.link.SpeakerLink.discover().forEach { found.put(it) }
        // keep the members' addresses current: a router may have handed one a new address
        val byId = HashMap<String, JSONObject>()
        for (i in 0 until found.length()) found.optJSONObject(i)?.let { byId[it.optString("id")] = it }
        val members = info.dourok.voicebot.link.GroupSync.members()
        if (members.any { m -> byId[m.id]?.let { it.optString("ip") != m.ip || it.optString("name") != m.name } == true }) {
            info.dourok.voicebot.link.GroupSync.save(Settings.groupSync, members.map { m ->
                byId[m.id]?.let { info.dourok.voicebot.link.GroupSync.Member(m.id, it.optString("name", m.name), it.optString("ip", m.ip)) } ?: m
            })
        }
        return JSONObject(buildGroupState()).put("found", found).toString()
    }

    /** Body: {"name":"…","sync":bool,"members":[{id,name,ip}]}. */
    private fun handleGroupSave(body: String): String {
        val j = try { JSONObject(body) } catch (e: Exception) { return """{"ok":false,"error":"Dữ liệu không đọc được."}""" }
        if (j.has("name")) Settings.speakerName = j.optString("name")
        val list = ArrayList<info.dourok.voicebot.link.GroupSync.Member>()
        val a = j.optJSONArray("members") ?: JSONArray()
        for (i in 0 until minOf(a.length(), 8)) {
            val o = a.optJSONObject(i) ?: continue
            val ip = o.optString("ip")
            if (!info.dourok.voicebot.net.SpeakerAddress.isAddress(ip) || o.optString("id") == deviceInfo.mac_address) continue
            list.add(info.dourok.voicebot.link.GroupSync.Member(o.optString("id"), o.optString("name").take(32), ip))
        }
        info.dourok.voicebot.link.GroupSync.save(j.optBoolean("sync", Settings.groupSync), list)
        AppLog.i(if (Settings.groupSync && list.isNotEmpty()) "Nhóm loa: phát cùng ${list.size} loa" else "Nhóm loa: tắt phát cùng")
        return buildGroupState()
    }

    private fun serveBackup(): Response {
        val now = java.util.Date()
        val created = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", java.util.Locale.US).format(now)
        val day = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(now)
        val body = info.dourok.voicebot.data.SettingsBackup.export(Settings.stored(), appVersion, created)
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", body).apply {
            addHeader("Content-Disposition", "attachment; filename=\"db-robot-r1-$day.json\"")
            addHeader("Cache-Control", "no-store")
        }
    }

    /** Store a backup and restart the app: engine, microphone and player are opened once, at start. */
    private fun handleBackupImport(body: String): String {
        val r = try {
            info.dourok.voicebot.data.SettingsBackup.read(body, Settings.mcpServers)
        } catch (e: IllegalArgumentException) {
            return """{"ok":false,"error":${JSONObject.quote(e.message ?: "Bản sao lưu không đọc được.")}}"""
        }
        if (!Settings.restore(r.values)) return """{"ok":false,"error":"Loa không lưu được cài đặt."}"""
        try {
            info.dourok.voicebot.news.NewsAlarmScheduler.reschedule(context)
        } catch (e: Exception) {
            AppLog.w("Chưa hẹn lại giờ bản tin: ${e.message}")
        }
        AppLog.i("Đã khôi phục ${r.values.size} cài đặt từ bản sao lưu -> khởi động lại")
        scheduleRestart()
        return JSONObject().put("ok", true).put("restored", r.values.size).put("refused", JSONArray(r.refused)).toString()
    }

    private fun buildAlarmState(): String {
        val list = info.dourok.voicebot.alarm.AlarmScheduler.alarms()
        val sounds = JSONArray()
        info.dourok.voicebot.alarm.AlarmBook.sounds(context.filesDir).forEach { sounds.put(it) }
        val o = JSONObject()
            .put("ok", true)
            .put("alarms", info.dourok.voicebot.alarm.AlarmBook.toJsonArray(list))
            .put("sounds", sounds)
            .put("volume", Settings.alarmVolume)
            .put("max_alarms", info.dourok.voicebot.alarm.AlarmBook.MAX_ALARMS)
            .put("max_sound_mb", info.dourok.voicebot.alarm.AlarmBook.MAX_SOUND_BYTES / (1024 * 1024))
            .put("clock_ok", info.dourok.voicebot.news.NewsSchedule.clockIsTrustworthy(System.currentTimeMillis()))
        info.dourok.voicebot.alarm.AlarmScheduler.next()?.let { (a, at) ->
            o.put("next", JSONObject().put("id", a.id).put("at", at)
                .put("text", info.dourok.voicebot.alarm.AlarmBook.whenText(at, java.util.TimeZone.getDefault())))
        }
        info.dourok.voicebot.alarm.AlarmRinger.ringing?.let { r ->
            o.put("ringing", JSONObject().put("time", r.time).put("label", r.label).put("test", r.test))
        }
        return o.toString()
    }

    /** Body: {"alarms":[{id,enabled,time:"HH:mm",days:[0..6],sound,label}],"volume":N}. */
    private fun handleAlarmSave(body: String): String {
        val root = try { JSONObject(body) } catch (e: Exception) {
            return """{"ok":false,"error":"Dữ liệu báo thức không đọc được."}"""
        }
        val err = arrayOfNulls<String>(1)
        val list = info.dourok.voicebot.alarm.AlarmBook.validate(root.optJSONArray("alarms"), err)
            ?: return """{"ok":false,"error":${JSONObject.quote(err[0] ?: "Báo thức không hợp lệ.")}}"""
        if (root.has("volume")) Settings.alarmVolume = root.optInt("volume", Settings.alarmVolume)
        info.dourok.voicebot.alarm.AlarmScheduler.save(context, list)
        return buildAlarmState()
    }

    private fun alarmResult(error: String): String =
        if (error.isEmpty()) buildAlarmState()
        else """{"ok":false,"error":${JSONObject.quote(error)}}"""

    private fun buildPodcastShows(): String {
        val arr = JSONArray()
        info.dourok.voicebot.media.Podcasts.all().forEach {
            arr.put(JSONObject().put("id", it.key).put("name", it.name).put("short", it.shortName))
        }
        return JSONObject().put("ok", true).put("shows", arr).toString()
    }

    /** A podcast episode from the panel's list, if its token still names an address read here. */
    private fun podcastTrack(item: JSONObject): LocalMusicPlayer.Track? {
        val id = item.optString("video_id", "")
        val token = id.removePrefix(info.dourok.voicebot.media.Podcasts.ID_PREFIX)
        if (info.dourok.voicebot.media.Podcasts.urlOf(token) == null) return null
        return LocalMusicPlayer.Track(
            id = id,
            title = item.optString("title", ""),
            artist = item.optString("artist", ""),
            thumbnail = item.optString("thumbnail", ""),
            duration = item.optString("duration", ""),
            url = "http://127.0.0.1:$PORT/podcast/stream?t=$token",
        )
    }

    /**
     * One podcast episode for the on-device player, read over https with the app's own root
     * certificates and handed on over local http. The player's Range header is passed through and
     * the answer's range headers passed back, so seeking works and an .m4a whose index is at the
     * end of the file can start. Only addresses read from a feed can be asked for (Podcasts.urlOf).
     */
    private fun servePodcastStream(session: IHTTPSession): Response {
        val url = info.dourok.voicebot.media.Podcasts.urlOf(param(session, "t"))
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "unknown episode")
        return relayAudio(session, url, "Podcast")
    }

    /**
     * A song from the music server, handed on over plain local http: MediaPlayer trusts only the
     * system's roots, which on Android 5.1 lack Let's Encrypt's. Only addresses on the configured
     * music server are relayed, so this is not an open proxy.
     */
    private fun serveMusicStream(session: IHTTPSession): Response {
        val url = param(session, "u")
        val base = musicBase()
        if (base.isEmpty() || !url.startsWith("$base/", ignoreCase = true))
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "not on the music server")
        return relayAudio(session, url, "Nhạc")
    }

    /** GET [url] with the app's own roots and pass it on, Range and all. */
    private fun relayAudio(session: IHTTPSession, url: String, tag: String): Response {
        val headers = HashMap<String, String>()
        headers["User-Agent"] = userAgent()
        session.headers["range"]?.let { headers["Range"] = it }
        return try {
            val c = info.dourok.voicebot.net.Https.get(url, headers)
            val code = c.responseCode
            if (code !in 200..299) {
                c.disconnect()
                AppLog.e("$tag: máy chủ trả HTTP $code")
                return newFixedLengthResponse(Response.Status.lookup(code) ?: Response.Status.INTERNAL_ERROR, "text/plain", "upstream $code")
            }
            val type = c.contentType?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
            val stream = object : java.io.FilterInputStream(c.inputStream) {
                override fun close() {
                    try { super.close() } finally { c.disconnect() }
                }
            }
            val status = if (code == 206) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val length = c.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L
            val resp = if (length >= 0) newFixedLengthResponse(status, type, stream, length)
                else NanoHTTPD.newChunkedResponse(status, type, stream)
            resp.addHeader("Accept-Ranges", "bytes")
            c.getHeaderField("Content-Range")?.let { resp.addHeader("Content-Range", it) }
            resp
        } catch (e: Exception) {
            AppLog.e("$tag: không mở được luồng (${e.message})")
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "stream error")
        }
    }

    private fun handleRadioPlay(id: String): String {
        val station = info.dourok.voicebot.media.RadioStations.byKey(id)
            ?: return """{"ok":false,"error":"unknown station"}"""
        LocalMusicPlayer.play(listOf(info.dourok.voicebot.media.MusicService.radioTrack(station)), 0)
        return """{"ok":true}"""
    }

    /**
     * One radio station as a continuous audio stream, for the on-device player. The station
     * broadcasts HLS over https; [info.dourok.voicebot.media.HlsAudioStream] follows it (with the
     * app's own, current root certificates) and this hands the audio on over plain local http.
     * Only stations from the built-in list can be asked for, so this is not an open proxy.
     */
    /**
     * `/api/video/play?q=` (search on the music server, play the best hit) or `?id=&title=&channel=&duration=`
     * (a video the panel already found): its sound here, its pictures on the display.
     */
    private fun handleVideoPlay(session: IHTTPSession): String {
        val out = JSONObject()
        try {
            val q = param(session, "q").trim()
            val id = param(session, "id").trim().removePrefix("yt_")
            if (q.isNotEmpty()) {
                out.put("title", info.dourok.voicebot.media.MusicService.playVideo(q))
            } else {
                if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) throw IllegalStateException("Mã video không hợp lệ.")
                val base = musicBase()
                if (base.isEmpty()) throw IllegalStateException("Chưa cài máy chủ nhạc cho loa.")
                val title = param(session, "title").ifEmpty { "YouTube" }
                LocalMusicPlayer.play(listOf(info.dourok.voicebot.media.MusicService.videoTrack(
                    base, listOf(id), title, param(session, "channel"), durationSeconds(param(session, "duration")))), 0)
                out.put("title", title)
            }
            out.put("ok", true).put("displays", info.dourok.voicebot.link.SpeakerLink.displays().length())
        } catch (e: Exception) {
            out.put("ok", false).put("error", e.message ?: "Không mở được video.")
        }
        return out.toString()
    }

    /** "3:45", "1:02:03" or plain seconds → seconds; 0 when it is none of those. */
    private fun durationSeconds(s: String): Int {
        val t = s.trim()
        t.toDoubleOrNull()?.let { return it.toInt() }
        var total = 0
        for (part in t.split(':')) total = total * 60 + (part.trim().toIntOrNull() ?: return 0)
        return total
    }

    /** The pictures of the video playing here, for a display (see VideoRelay). */
    private fun serveVideoFrames(id: String): Response {
        val relay = info.dourok.voicebot.media.VideoRelay.forVideo(id.removePrefix("yt_"))
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "no such video playing")
        val r = NanoHTTPD.newChunkedResponse(Response.Status.OK, info.dourok.voicebot.media.VideoRelay.CONTENT_TYPE, relay)
        r.addHeader("Cache-Control", "no-store")
        return r
    }

    private fun serveRadioStream(id: String): Response {
        val station = info.dourok.voicebot.media.RadioStations.byKey(id)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "unknown station")
        return try {
            val stream = info.dourok.voicebot.media.HlsAudioStream.open(station.urls, "db-robot-r1/$appVersion")
            NanoHTTPD.newChunkedResponse(Response.Status.OK, stream.contentType(), stream)
        } catch (e: Exception) {
            AppLog.e("Radio ${station.name}: không mở được luồng phát (${e.message})")
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "stream error")
        }
    }

    /** Body: the place the owner picked from /api/location/search, as that call returned it. */
    private fun handleLocationSet(session: IHTTPSession): String {
        val body = HashMap<String, String>()
        try {
            session.parseBody(body)
        } catch (e: Exception) {
            return """{"ok":false,"error":"bad request"}"""
        }
        return try {
            val j = JSONObject(body["postData"] ?: "")
            val label = j.optString("label").trim()
            val lat = j.optDouble("lat", Double.NaN)
            val lon = j.optDouble("lon", Double.NaN)
            if (label.isEmpty() || lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                """{"ok":false,"error":"thiếu tên hoặc toạ độ"}"""
            } else {
                LocationManager.setPlace(label, lat, lon, j.optString("tz").trim())
                LocationManager.stateJson()
            }
        } catch (e: Exception) {
            """{"ok":false,"error":${JSONObject.quote(e.message ?: "error")}}"""
        }
    }

    private fun scheduleRestart() {
        Thread {
            try {
                Thread.sleep(400) // let the HTTP response flush first
                val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                context.startActivity(intent)
                Runtime.getRuntime().exit(0)
            } catch (e: Exception) {
                Log.e(TAG, "restart: ${e.message}")
            }
        }.start()
    }

    private fun serveAsset(): Response {
        // /sdcard/control.html overrides the bundled page -> tweak UI without rebuilding.
        val override = java.io.File("/sdcard/control.html")
        val bytes = if (override.exists() && override.length() > 0) override.readBytes()
        else context.assets.open("control.html").readBytes()
        return newFixedLengthResponse(
            Response.Status.OK, "text/html", ByteArrayInputStream(bytes), bytes.size.toLong(),
        ).apply {
            // The page is edited in place (often straight onto /sdcard) and re-read constantly, so
            // a cached copy is never what anyone wants. Safari in particular held onto an old
            // build hard enough that a fix looked broken while the same file loaded fine under a
            // different query string -- an hour of chasing a bug that was not in the code.
            addHeader("Cache-Control", "no-store, no-cache, must-revalidate")
            addHeader("Pragma", "no-cache")
            addHeader("Expires", "0")
        }
    }

    private fun serveWav(): Response {
        val wav = MicTest.wav()
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "no recording")
        return newFixedLengthResponse(
            Response.Status.OK, "audio/wav", ByteArrayInputStream(wav), wav.size.toLong(),
        ).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Cache-Control", "no-store")
        }
    }

    /**
     * Every Bluetooth call can fail for a reason worth reading -- three of them reach hidden
     * framework methods by reflection, which misses only at runtime -- so the reason is carried to
     * the panel instead of being logged where nobody looks.
     */
    private fun json(r: BtResult): Response = json(
        JSONObject().put("ok", r.ok).put("error", r.error).toString()
    )

    private fun buildBtState(): String {
        val st = bt.state()
        val devices = JSONArray()
        st.devices.forEach { d ->
            devices.put(JSONObject().apply {
                put("address", d.address)
                put("name", d.name)
                put("bonded", d.bonded)
                // Carried rather than filtered on, so the panel's "show everything" toggle costs no
                // round trip -- cheap speakers do misdeclare their class.
                put("audio", d.audio)
                put("connected", d.connected)
                d.rssi?.let { put("rssi", it) }
            })
        }
        return JSONObject().apply {
            put("supported", st.supported)
            put("enabled", st.enabled)
            put("scanning", st.scanning)
            put("auto_reconnect", st.autoReconnect)
            put("connected", st.connectedAddress)
            put("busy", st.busy)
            put("error", st.error)
            put("devices", devices)
        }.toString()
    }

    private fun json(s: String): Response =
        newFixedLengthResponse(Response.Status.OK, "application/json", s).apply {
            addHeader("Access-Control-Allow-Origin", "*")
        }

    companion object {
        private const val TAG = "ControlServer"
        private const val FOREIGN_ORIGIN = """{"ok":false,"error":"Yêu cầu đến từ một trang web khác nên bị từ chối."}"""
        private const val PYTUBE_PORT = 114   // services/pytube_api.py binds this
        const val PORT = 8088
        /** Address announcement (see watchAddress): first look after start-up, then how often. */
        private const val ADDRESS_FIRST_LOOK_MS = 30_000L
        private const val ADDRESS_LOOK_MS = 10_000L
        /** Wait after an attempt the server did not answer; doubled, tripled... by VoiceAssistant's count. */
        private const val ADDRESS_RETRY_MS = 120_000L
        private const val ADDRESS_MAX_TRIES = 3
        /** Asking the server about the registration: at most this often after voice sessions... */
        private const val ADDRESS_OTA_GAP_MS = 20_000L
        /** ...and, while waiting for the activation code to be entered, this often, this many times
         *  (half an hour; talking to the speaker again starts the count afresh). */
        private const val ADDRESS_ACTIVATION_POLL_MS = 10_000L
        private const val ADDRESS_MAX_ACTIVATION_ASKS = 180
        /** How long an effect chosen in the panel stays on the ring before the real state returns. */
        private const val LED_PREVIEW_MS = 6_000L
        /** Phrase that makes the server's get_news_bulletin tool fire. Shared with
         * NewsAlarmReceiver so the button and the daily alarm cannot drift apart. */
        const val NEWS_PHRASE = "đọc bản tin"
    }
}
