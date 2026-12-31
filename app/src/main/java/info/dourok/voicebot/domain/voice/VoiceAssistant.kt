package info.dourok.voicebot.domain.voice

import android.util.Log
import info.dourok.voicebot.OpusEncoder
import info.dourok.voicebot.data.Settings
import info.dourok.voicebot.domain.voice.model.ChatMessage
import info.dourok.voicebot.domain.voice.model.VoiceState
import info.dourok.voicebot.media.LocalMusicPlayer
import info.dourok.voicebot.protocol.AbortReason
import info.dourok.voicebot.protocol.AudioState
import info.dourok.voicebot.protocol.ListeningMode
import info.dourok.voicebot.protocol.Protocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

/**
 * Core voice-assistant runtime. Drives the wake -> listen -> speak loop using the injected
 * audio/wake/sound/led ports and a [Protocol] channel. Keeps the presentation layer thin.
 *
 * Behaviour:
 *  - Idle: not connected, the wake detector runs on the mic; saying "Alexa" wakes it.
 *  - Listening: mic is streamed to the server (until the server's VAD stops the turn).
 *  - Speaking (TTS / music): wake detection keeps running so "Alexa" interrupts; mic is NOT
 *    streamed (to avoid the speaker echoing back into the recognizer).
 *  - The session ends when the server closes the channel -> back to wake.
 */
class VoiceAssistant @Inject constructor(
    private val wakeWord: WakeWordDetector,
    private val capture: AudioCapture,
    private val playback: AudioPlayback,
    private val sounds: SoundEffects,
    private val led: LedIndicator,
) {
    val state = MutableStateFlow(VoiceState.IDLE)
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val emotion = MutableStateFlow("neutral")

    @Volatile private var isAwake = false
        set(v) {
            if (v && !field) {
                AddressAnnouncement.sessions++
                setEmotion("neutral")        // a new conversation starts with a calm face, as the firmware does
            }
            field = v
            VoiceDebugState.awake = v
        }
    @Volatile private var isMusic = false   // server báo play_youtube đang phát -> LED nhạc
    private var aborted = false
    private var encoder: OpusEncoder? = null
    private val agc = SttAgc()   // AGC CHỈ cho luồng STT (trước opus), không đụng wake-detect

    // After an interrupt, ignore stray buffered playback frames for a moment so they don't flip the
    // state back to SPEAKING (which would stop streaming the mic and lose the user's question).
    @Volatile private var suppressSpeakingUntil = 0L

    // The R1 has a 4-mic array in hardware, but that array's beamforming + echo cancellation lived in
    // PHICOMM's vendor DSP firmware. This app reads the raw Android mic (VOICE_RECOGNITION source, one
    // downmixed channel, no working AEC against our own speaker), so it cannot stream the mic to the
    // server while its own speaker is emitting TTS, or the STT transcribes the robot's own voice (it
    // then answers itself, looping). The SPEAKING state approximates this, but leaks: on `tts start`
    // the state stays LISTENING (willSet=false), and it only flips on the first playback chunk -- so
    // the gap before the first chunk, and every between-segment LISTENING window (e.g. after the
    // thinking-filler's `tts stop`), streams our own audio. This is the authoritative guard, keyed on
    // real speaker output: bump it on every played chunk, and refuse to stream the mic until it lapses.
    @Volatile private var micGateUntil = 0L
    private val MIC_GATE_TAIL_MS = 350L  // reverb/echo tail after the last played chunk

    // While one of our own chimes (wake/stop) is physically still playing out the speaker, don't run
    // wake-word detection at all -- this device has no AEC, so the mic hears its own chime (the stop
    // chime is 2.3s, boosted 25% gain) and the model can score that as a real wake. The "Mai ơi"
    // model is small and can't reliably reject the stop chime acoustically (it scores ~0.98 even
    // after retraining against it -- see robot-esp32 wakeword_training), so gating it out is the
    // deterministic fix, not the model. Window = chime's real duration + echo-tail margin.
    //
    // The margin differs by chime. The WAKE chime is followed immediately by LISTENING (wake
    // detection is off while listening), so it only needs a short margin. The STOP chime returns us
    // to IDLE with wake detection back ON, so its reverb/decay tail can self-trigger the session-end
    // re-wake loop the user hit -- and being deaf for a few extra seconds right after a session ends
    // is harmless (the user just finished). So the stop chime gets a much larger margin.
    @Volatile private var suppressWakeUntil = 0L
    private val WAKE_CHIME_MARGIN_MS = 1200L
    private val STOP_CHIME_MARGIN_MS = 3500L

    // Blast-radius cap for false wakes. A stray wake (e.g. on TV) otherwise becomes an endless
    // listen<->reply loop: the server keeps auto-reopening the mic and ambient TV speech never lets
    // the session idle out, so the robot ends up "chatting with the TV". Bound how many back-to-back
    // auto-listen turns a single wake can spawn; after the cap it sleeps and waits for a fresh wake.
    // A real hands-free conversation just re-says "Mai ơi" to keep going.
    // Blast-radius backstop: robot replies since the user last actually spoke (reset on real STT).
    // A live conversation resets this every turn, so it only trips on a genuine runaway (many replies
    // with zero user speech). Set above the max TTS segments one long answer can emit (filler + a
    // multi-segment answer) so a single reply can never trip it.
    @Volatile private var autoTurns = 0
    private val MAX_AUTO_TURNS = 8

    // Set while we are deliberately tearing a live channel down in order to build a new one
    // (onTextCommand's retry). Our own close produces a CLOSED event from the OLD socket, which
    // would otherwise reach the collector below and end the session we are in the middle of
    // re-establishing -- chime and all.
    @Volatile private var reconnecting = false

    // When the server was last heard from, on ANY frame (JSON or audio). This is what tells a
    // delivered command from one written into a socket nobody is reading -- see deliverTextQuery.
    @Volatile private var lastServerFrameAt = 0L
    private fun chimeGuard(durationMs: Long, marginMs: Long = WAKE_CHIME_MARGIN_MS) {
        val now = System.currentTimeMillis()
        val until = now + durationMs + marginMs
        suppressWakeUntil = until
        // Our own wake/stop chime plays on its own AudioTrack (AudioTrackSoundEffects), entirely
        // outside the playback/TTS pipeline that normally drives micGateUntil -- so without this,
        // nothing mutes the STT mic stream while the chime itself is still audible. No AEC on this
        // device means the mic genuinely picks up the chime's own tail as if it were the user's
        // command: a real captured clip (2026-07-23, rms 0.13, sharp attack-decay burst matching the
        // chime's envelope, not speech) got sent to Whisper and hallucinated a fluent nonsense
        // sentence from it. Gate the mic the same way TTS/music playback already does.
        micGateUntil = maxOf(micGateUntil, now + durationMs + MIC_GATE_TAIL_MS)
        Log.i(TAG, "chimeGuard: duration=$durationMs margin=$marginMs until=$until micGateUntil=$micGateUntil")
    }

    private lateinit var protocol: Protocol
    private lateinit var scope: CoroutineScope

    fun start(protocol: Protocol, scope: CoroutineScope) {
        this.protocol = protocol
        this.scope = scope
        scope.launch {
            protocol.start()
            // Playback is wired once; incomingAudioFlow is a shared flow that survives reconnects.
            playback.start(protocol.incomingAudioFlow) {
                val now = System.currentTimeMillis()
                lastServerFrameAt = now
                if (state.value != VoiceState.SPEAKING) {
                    Log.i(TAG, "playback audio chunk (not SPEAKING yet): now=$now suppressSpeakingUntil=$suppressSpeakingUntil willSetSpeaking=${now > suppressSpeakingUntil}")
                }
                // Only guard the mic when we're NOT in a post-interrupt suppression window: there we
                // deliberately keep streaming so the user's barge-in command is captured.
                if (now > suppressSpeakingUntil) {
                    micGateUntil = now + MIC_GATE_TAIL_MS  // speaker is emitting -> mute mic stream
                    state.value = VoiceState.SPEAKING
                }
            }
            // Do NOT open the channel yet -> connect only on wake (avoids idle timeout).
            // 2026-07-23: tried launch(Dispatchers.Default) here to get wake-word ML inference off
            // the UI thread (viewModelScope is Main.immediate). Reverted -- on the R1's weak CPU,
            // the extra scheduling contention against the audio-playback pipeline (Dispatchers.IO)
            // correlated with a real AudioTrack underrun/restart, which in turn hung
            // waitForPlaybackCompletion() forever (LED stuck on "speaking", conversation never
            // returns to listening). The theoretical UI-thread cost was never proven to cause
            // visible harm; this regression was. Back on the parent (Main.immediate) scope.
            launch { runAudioLoop() }
            launch { protocol.incomingJsonFlow.collect(::handleServerMessage) }
            launch { TextCommands.flow.collect { onTextCommand(it) } }
            launch { AddressAnnouncement.flow.collect { announceAddress(it) } }
            launch { MediaCommands.flow.collect { onMediaCommand(it) } }
            launch {
                VoiceCommands.flow.collect {
                    when (it) {
                        VoiceCommands.Command.WAKE -> wakeByCommand()
                        VoiceCommands.Command.SLEEP -> sleepByCommand()
                    }
                }
            }
            // Media state is server-pushed only, so a dropped channel would freeze the last
            // snapshot on the control panel (a song stuck "playing" with silence). Clear it.
            launch {
                protocol.audioChannelStateFlow.collect {
                    // The authoritative "the session is over" signal. It used to clear only the
                    // media snapshot, which left the voice state to be reset by the audio loop's
                    // per-frame `!isAudioChannelOpened()` check -- and that check can never fire
                    // while SPEAKING, because a dead socket is only discovered by writing to it and
                    // SPEAKING is precisely the state that streams nothing. So a goodbye left the
                    // runtime in SPEAKING for hours. Reset from the event instead.
                    if (it == AudioState.CLOSED && !reconnecting &&
                        !protocol.isAudioChannelOpened() &&
                        SessionEnd.closedChannelEndsSession(isAwake)
                    ) {
                        Log.i(TAG, "channel CLOSED event -> ending session")
                        backToWake()
                    }
                }
            }
            launch { state.collect { refreshLed() } }   // LED bám theo trạng thái
            launch { state.collect { VoiceDebugState.voiceState = it.name } }
            launch { state.collect { Log.i(TAG, "state -> $it isAwake=$isAwake t=${System.currentTimeMillis()}") } }
        }
    }

    /** Cập nhật LED theo (awake, music, state). LISTENING ưu tiên hơn MUSIC (đang hỏi xen nhạc). */
    private fun refreshLed() {
        led.setState(when {
            !isAwake -> LedState.IDLE
            state.value == VoiceState.LISTENING -> LedState.LISTENING
            isMusic -> LedState.MUSIC
            state.value == VoiceState.SPEAKING -> LedState.SPEAKING
            else -> LedState.IDLE
        })
    }

    /** Typed query from the control-panel chat: connect (if needed) + send it as a user turn. */
    private suspend fun onTextCommand(text: String) {
        if (text.isBlank()) return
        ConversationLog.add("user", text)
        AppLog.i("Nhận lệnh dạng chữ: \"$text\"")
        LocalMusicPlayer.holdForVoice()
        if (!protocol.isAudioChannelOpened()) protocol.openAudioChannel()
        isAwake = true
        autoTurns = 0
        if (!deliverTextQuery(text)) {
            // Nothing is coming. Leaving isAwake set here is what parks the panel on
            // "Đang trả lời" with no reply on its way, so end the session instead of
            // falling through to SPEAKING.
            backToWake()
            return
        }
        state.value = VoiceState.SPEAKING
    }

    /**
     * Have the assistant read the speaker's network address out, unasked (see
     * [AddressAnnouncement]; ControlServer decides when).
     *
     * Sent the way a typed query is, but nobody is waiting for this one: it never interrupts a
     * conversation, it is not written into the chat as something the owner said, and when the
     * server does not answer it ends without the end-of-session chime -- a speaker that chimes by
     * itself every few minutes while the Internet is down is worse than one that stays quiet.
     */
    private suspend fun announceAddress(ip: String) {
        if (isAwake || ip == Settings.lastAnnouncedIp) return
        AppLog.i("Địa chỉ của loa: ${info.dourok.voicebot.net.SpeakerAddress.panelUrl(ip)} -> đọc to cho người dùng")
        val opened = protocol.isAudioChannelOpened() || protocol.openAudioChannel()
        if (isAwake) return                       // someone woke the speaker while it was connecting
        if (!opened) {
            AddressAnnouncement.failures++
            AppLog.w("Chưa đọc được địa chỉ IP: không nối được máy chủ")
            return
        }
        isAwake = true
        autoTurns = 0
        val request = info.dourok.voicebot.net.SpeakerAddress.announceRequest(ip)
        if (!protocol.sendTextQuery(request) || !awaitServerFrame()) {
            isAwake = false
            protocol.closeAudioChannel()
            state.value = VoiceState.IDLE
            wakeWord.reset()
            AddressAnnouncement.failures++
            AppLog.w("Chưa đọc được địa chỉ IP: máy chủ không phản hồi")
            return
        }
        AddressAnnouncement.failures = 0
        Settings.lastAnnouncedIp = ip
        state.value = VoiceState.SPEAKING
    }

    /**
     * Send a typed query and make sure the server actually received it.
     *
     * `WebSocket.send()` returning true means the frame was QUEUED, not delivered. A command
     * written into a socket the server has already dropped therefore disappears with no error at
     * all, and the old retry -- which triggered on that return value -- never ran. Measured on the
     * R1, 2026-09-24 09:15:00: the daily bulletin was requested, EPIPE surfaced in the same second,
     * the session ended, and the bulletin was never read. Nothing anywhere said so.
     *
     * So delivery is judged by the server ANSWERING, not by the send returning. Any frame counts,
     * JSON or audio; the server starts its thinking loop within about a second, so the deadline is
     * an order of magnitude more than a healthy reply needs.
     */
    private suspend fun deliverTextQuery(text: String): Boolean {
        val firstSent = protocol.sendTextQuery(text)
        if (firstSent && awaitServerFrame()) return true
        Log.w(TAG, "query not acknowledged (sent=$firstSent) -> reconnect + resend once")
        AppLog.w("Server không phản hồi lệnh, nối lại rồi gửi lại")

        reconnecting = true
        val reopened = try {
            protocol.closeAudioChannel()
            protocol.openAudioChannel()
        } finally {
            reconnecting = false
        }
        if (!reopened) {
            Log.e(TAG, "reconnect failed, query lost: $text")
            AppLog.e("Nối lại thất bại, mất lệnh: \"$text\"")
            return false
        }
        if (protocol.sendTextQuery(text) && awaitServerFrame()) return true
        Log.e(TAG, "query lost after reconnect: $text")
        AppLog.e("Gửi lại vẫn không được, mất lệnh: \"$text\"")
        return false
    }

    /** Wait for any frame from the server, polled rather than collected so it cannot race the
     *  subscription of a zero-replay SharedFlow that [handleServerMessage] is already draining. */
    private suspend fun awaitServerFrame(): Boolean {
        val sentAt = System.currentTimeMillis()
        val deadline = sentAt + REPLY_DEADLINE_MS
        while (System.currentTimeMillis() < deadline) {
            if (lastServerFrameAt >= sentAt) return true
            kotlinx.coroutines.delay(REPLY_POLL_MS)
        }
        return false
    }


    private suspend fun runAudioLoop() {
        encoder = OpusEncoder(16000, 1, 60)
        capture.start().collect { pcm ->
            try {
                // Test mic từ control panel: bơm frame THÔ (trước AGC) ra buffer để nghe lại.
                if (MicTest.recording) MicTest.feed(pcm, pcm.size)

                // Server closed the channel (e.g. "goodbye" / no-voice timeout) -> back to wake.
                if (isAwake && !protocol.isAudioChannelOpened()) backToWake()

                if (isAwake && state.value == VoiceState.LISTENING) {
                    // No-AEC single mic: never stream while our own speaker is (still) emitting, or the
                    // STT transcribes the robot's own TTS as a user turn (see micGateUntil).
                    if (System.currentTimeMillis() < micGateUntil) {
                        // robot audio still audible -> drop this frame instead of feeding it back
                    } else {
                        if (Settings.agcEnabled) agc.process(pcm, pcm.size)  // kéo giọng xa lên TRƯỚC opus
                        encoder?.encode(pcm)?.let { protocol.sendAudio(it) }
                    }
                } else if (wakeWord.isReady && System.currentTimeMillis() >= suppressWakeUntil) {
                    // Wait-for-wake (idle) OR interrupt-while-speaking. Use a stricter threshold
                    // while speaking so the speaker output doesn't false-trigger; AEC keeps a real
                    // "Alexa" audible.
                    wakeWord.setStrict(state.value == VoiceState.SPEAKING)
                    if (wakeWord.process(pcm)) {
                        // While the owner has the wake word switched off (VoiceGate) the detector
                        // is still fed, and only its verdict is thrown away: a streaming detector
                        // left unfed comes back cold and can misfire on its first frames.
                        // Not while an alarm rings: its own sound must not start a conversation.
                        if (info.dourok.voicebot.alarm.AlarmRinger.isRinging) {
                            wakeWord.reset()
                        } else if (VoiceGate.wakeWordAllowed && !(Settings.pauseOnMusic && isMusic)) {
                            onWake()
                        } else {
                            AppLog.i("Nghe thấy từ khóa nhưng đang tắt nghe -> bỏ qua")
                            wakeWord.reset()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "audio loop error (frame skipped): ${e.message}")
            }
        }
    }

    private suspend fun onWake() {
        Log.i(TAG, ">>> wake word detected: isAwake=$isAwake state=${state.value} t=${System.currentTimeMillis()}")
        AppLog.i(if (isAwake) "Nghe từ khóa (đang thức) -> ngắt lời" else "Nghe từ khóa -> bắt đầu nghe")
        autoTurns = 0
        // A song from the music server plays outside the voice pipeline, so nothing else would
        // stop it from drowning the command and being transcribed along with it.
        LocalMusicPlayer.holdForVoice()
        chimeGuard(sounds.playWake())
        if (isAwake) {
            // Speaking / music -> interrupt: flush buffered audio + suppress the SPEAKING override so
            // the mic keeps streaming and the user's next command is actually captured.
            interruptPlayback()
        } else {
            isAwake = true
            if (!protocol.isAudioChannelOpened()) protocol.openAudioChannel()
        }
        // openAudioChannel() suspends on the connect+hello handshake (0.4 to 2.2 s measured) while
        // the mic keeps buffering. People start talking at the chime, not when a server they cannot
        // see is ready, so only what holds the wake word and the chime itself is skipped.
        capture.discardBefore(micGateUntil)
        protocol.sendStartListening(ListeningMode.AUTO_STOP)
        startAgc()
        state.value = VoiceState.LISTENING
        wakeWord.reset()
    }

    /** Nạp tham số AGC (chỉnh live qua panel) + reset envelope cho phiên nghe mới. */
    private fun startAgc() {
        agc.target = Settings.agcTarget
        agc.maxGain = Settings.agcMaxGain
        agc.reset()
    }

    /** Interrupt current playback: drop buffered audio + tell the server to stop. */
    private suspend fun interruptPlayback() {
        suppressSpeakingUntil = System.currentTimeMillis() + 1500
        playback.flush()
        protocol.sendAbortSpeaking(AbortReason.NONE)
        aborted = true
        Log.i(TAG, "interruptPlayback: flushed local buffer + sent abort t=${System.currentTimeMillis()}")
        AppLog.i("Người dùng ngắt lời robot")
    }

    /**
     * The one "this session is over" routine. Reached from three places now -- a mic frame that
     * finds the socket dead, the channel-closed event itself, and the auto-turn cap -- so it
     * refuses to run twice: two callers would otherwise sound the end-of-session chime twice.
     */
    private fun backToWake() {
        if (!isAwake) return
        Log.i(TAG, "channel closed -> waiting for wake")
        AppLog.i("Kết thúc phiên, về chờ từ khóa")
        isAwake = false
        isMusic = false
        chimeGuard(sounds.playStop(), STOP_CHIME_MARGIN_MS)   // chuông kết thúc phiên (timeout / tạm biệt) — server không gọi AI chào nữa
        state.value = VoiceState.IDLE
        // The media snapshot is pushed BY the server and only ever cleared here or on the closed
        // event. Leaving it behind is what let a song paused the day before swallow the `tts stop`
        // that ends a goodbye (see SessionEnd), so the session's end drops it with everything else.
        MediaSessionState.clear()
        wakeWord.reset()
        LocalMusicPlayer.releaseAfterVoice()
    }

    /** The emotion came from the server for the reply being spoken (else it is guessed from the text). */
    private var serverEmotion = false
    private var emotionLogged = false

    private fun setEmotion(e: String) {
        if (emotion.value == e && VoiceDebugState.emotion == e) return
        emotion.value = e
        VoiceDebugState.emotion = e
    }

    private fun handleServerMessage(json: JSONObject) {
        lastServerFrameAt = System.currentTimeMillis()
        when (json.optString("type")) {
            "tts" -> when (json.optString("state")) {
                "start" -> {
                    aborted = false
                    // the reply starts and the server gave no emotion: smile (the xiaozhi server's own default)
                    if (!serverEmotion && emotion.value == "thinking") setEmotion("happy")
                    val willSet = state.value != VoiceState.LISTENING || state.value == VoiceState.IDLE
                    Log.i(TAG, "tts start: state=${state.value} willSetSpeaking=$willSet t=${System.currentTimeMillis()}")
                    if (willSet) {
                        state.value = VoiceState.SPEAKING
                    }
                }
                "stop" -> scope.launch {
                    Log.i(TAG, "tts stop: state=${state.value} t=${System.currentTimeMillis()}")
                    // Pausing from the control panel flushes the device's audio with a tts-stop,
                    // which is NOT the end of a spoken reply: re-opening the mic there would leave
                    // the robot listening (and liable to false-wake, or to time the session out)
                    // for as long as the music stays paused. That is only true of a pause that has
                    // JUST happened, which is what the window in SessionEnd measures.
                    val paused = MediaSessionState.nowPlaying.value.state == MediaPlaybackState.PAUSED
                    if (!SessionEnd.ttsStopEndsReply(state.value, paused, MediaSessionState.msSincePause())) {
                        Log.i(TAG, "tts stop ignored: state=${state.value} paused=$paused")
                    } else {
                        playback.awaitCompletion()
                        if (LocalMusicPlayer.pendingForVoice) {
                            // "Mở bài ..." / "mở VOV1": the song is queued and the reply has been
                            // spoken. Listening on would only make the music wait for a silence
                            // timeout, so the session ends here and the music starts.
                            Log.i(TAG, "music queued by voice -> end session")
                            backToWake()
                            protocol.closeAudioChannel()
                        } else if (++autoTurns > MAX_AUTO_TURNS) {
                            // Many replies with no real user speech in between (STT resets this) ->
                            // almost certainly a false wake feeding on ambient. Sleep, don't re-listen.
                            Log.i(TAG, "auto-listen turn cap ($MAX_AUTO_TURNS) reached -> sleep")
                            backToWake()               // isAwake=false first, so the audio loop won't double-fire
                            protocol.closeAudioChannel()
                        } else {
                            // Mở nghe lại (hội thoại liên tục). KHÔNG phát âm ở đây — tts-stop xảy ra cả sau
                            // thinking-filler nên sẽ chồng với audio câu trả lời thật. Start-sound chỉ ở wake.
                            protocol.sendStartListening(ListeningMode.AUTO_STOP)
                            state.value = VoiceState.LISTENING
                        }
                    }
                }
                "sentence_start" -> json.optString("text").takeIf { it.isNotEmpty() }?.let {
                    addMessage("assistant", it)
                    // no emotion from the server for this reply: read it from the reply itself
                    if (!serverEmotion) EmotionGuess.fromText(it)?.let { e -> setEmotion(e) }
                }
            }
            "stt" -> json.optString("text").takeIf { it.isNotEmpty() }?.let {
                Log.i(TAG, "stt: text=$it t=${System.currentTimeMillis()}")
                // A real user utterance means the conversation is alive -> reset the auto-turn cap.
                // Without this the cap counts TTS segments (filler + answer + each answer segment all
                // fire 'tts stop'), not conversation turns, and ends the session mid-chat after ~2 turns.
                autoTurns = 0
                addMessage("user", it)
                serverEmotion = false
                setEmotion("thinking")           // the user has spoken: the face thinks until the reply
            }
            "llm" -> {
                // {"type":"llm","text":"😊","emotion":"happy"} — as the xiaozhi firmware reads it; some
                // servers send only the emoji, so that is read too
                val raw = json.optString("emotion")
                val e = EmotionGuess.clean(raw) ?: EmotionGuess.fromEmoji(json.optString("text"))
                if (!emotionLogged) {
                    emotionLogged = true
                    AppLog.i("Máy chủ gửi cảm xúc: \"$raw\" ${json.optString("text")} -> ${e ?: "không dùng được"}")
                }
                if (e != null) {
                    serverEmotion = true
                    setEmotion(e)
                }
            }
            "media_queue" -> {
                val items = json.optJSONArray("items")
                val list = mutableListOf<MediaQueueItem>()
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val it = items.optJSONObject(i) ?: continue
                        list.add(MediaQueueItem(
                            videoId = it.optString("video_id", ""),
                            title = it.optString("title", ""),
                            artist = it.optString("artist", ""),
                            thumbnail = it.optString("thumbnail", ""),
                            duration = it.optString("duration", ""),
                        ))
                    }
                }
                MediaSessionState.updateQueue(list)
            }
            "media_now_playing" -> {
                val playbackState = when (json.optString("state")) {
                    "downloading" -> MediaPlaybackState.DOWNLOADING
                    "playing" -> MediaPlaybackState.PLAYING
                    "paused" -> MediaPlaybackState.PAUSED
                    else -> MediaPlaybackState.STOPPED
                }
                isMusic = playbackState == MediaPlaybackState.DOWNLOADING || playbackState == MediaPlaybackState.PLAYING
                refreshLed()  // play_youtube (voice OR web-triggered) -> LED nhạc
                val vid = json.optString("video_id", "")
                MediaSessionState.updateNowPlaying(MediaNowPlaying(
                    state = playbackState,
                    videoId = vid.ifEmpty { null },
                    title = json.optString("title", ""),
                    artist = json.optString("artist", ""),
                    thumbnail = json.optString("thumbnail", ""),
                    durationS = json.optInt("duration_s", 0),
                    positionS = json.optInt("position_s", 0),
                ))
            }
        }
    }

    /**
     * Media Player tab (web control panel) command, arriving via [MediaCommands] (see that file for
     * why ControlServer can't call this instance directly).
     *
     * Play opens the audio channel if needed and marks the session awake, exactly like
     * [onTextCommand] -- otherwise pressing Play while the robot is idle would send into a closed
     * channel and do nothing. The others only make sense against an already-running session, so
     * they're dropped when the channel is closed.
     */
    private suspend fun onMediaCommand(cmd: MediaCommands.Command) {
        Log.i(TAG, "media command: $cmd t=${System.currentTimeMillis()}")
        if (cmd is MediaCommands.Command.Play) {
            if (!protocol.isAudioChannelOpened()) protocol.openAudioChannel()
            isAwake = true
            autoTurns = 0
            protocol.sendMediaPlay(cmd.itemsJson, cmd.startIndex)
            return
        }
        if (!protocol.isAudioChannelOpened()) {
            Log.i(TAG, "media command dropped (channel closed): $cmd")
            return
        }
        when (cmd) {
            is MediaCommands.Command.Next -> protocol.sendMediaNext()
            is MediaCommands.Command.Seek -> protocol.sendMediaSeek(cmd.positionS)
            is MediaCommands.Command.Pause -> protocol.sendMediaPause()
            is MediaCommands.Command.Resume -> protocol.sendMediaResume()
            is MediaCommands.Command.Stop -> protocol.sendMediaStop()
            is MediaCommands.Command.Play -> {}  // handled above
        }
    }

    /**
     * The panel's "Gọi loa": open a session and listen, exactly as the wake word would have --
     * the way to talk to the assistant while the wake word is switched off (see [VoiceGate]).
     */
    private suspend fun wakeByCommand() {
        if (isAwake) return
        AppLog.i("Gọi loa từ trang điều khiển -> bắt đầu nghe")
        autoTurns = 0
        LocalMusicPlayer.holdForVoice()
        chimeGuard(sounds.playWake())
        if (!protocol.isAudioChannelOpened()) protocol.openAudioChannel()
        capture.discardBefore(micGateUntil)
        protocol.sendStartListening(ListeningMode.AUTO_STOP)
        isAwake = true
        startAgc()
        state.value = VoiceState.LISTENING
        wakeWord.reset()
    }

    /**
     * The panel's "Tắt nghe": end whatever conversation is running, quietly. Same teardown as the
     * button's, minus the chime -- the owner has just said they want silence.
     */
    private suspend fun sleepByCommand() {
        if (!isAwake) return
        AppLog.i("Tắt nghe -> kết thúc phiên trò chuyện")
        playback.flush()
        isAwake = false
        isMusic = false
        protocol.closeAudioChannel()
        state.value = VoiceState.IDLE
        MediaSessionState.clear()
        LocalMusicPlayer.releaseAfterVoice()
        wakeWord.reset()
    }

    /** Hardware button: idle -> wake; awake (listening OR speaking) -> sleep. */
    fun onButtonPress() {
        Log.i(TAG, "onButtonPress: isAwake=$isAwake state=${state.value} t=${System.currentTimeMillis()}")
        scope.launch {
            // An alarm ringing: the button is how it is switched off, and that is all it does.
            if (info.dourok.voicebot.alarm.AlarmRinger.isRinging) {
                info.dourok.voicebot.alarm.AlarmRinger.stop("nút bấm")
                return@launch
            }
            autoTurns = 0  // explicit user intent -> reset the false-wake blast-radius cap
            if (!isAwake && LocalMusicPlayer.isActive) {
                // The button stays the reliable "turn it off": with a song playing and no session
                // open, the thing to turn off is the song.
                LocalMusicPlayer.stop()
                AppLog.i("Nút bấm -> dừng nhạc")
                return@launch
            }
            if (!isAwake) {
                chimeGuard(sounds.playWake())
                if (!protocol.isAudioChannelOpened()) protocol.openAudioChannel()
                capture.discardBefore(micGateUntil)
                protocol.sendStartListening(ListeningMode.AUTO_STOP)
                isAwake = true
                startAgc()
                state.value = VoiceState.LISTENING
            } else {
                // Awake (LISTENING or SPEAKING) -> always SLEEP. The button is a reliable "turn off".
                // Previously a press while SPEAKING interrupted-and-kept-listening (barge-in), so
                // during a conversation loop (e.g. with the TV) the press rarely landed on LISTENING
                // and couldn't put it to sleep. Stop playback, close the channel, go idle.
                playback.flush()
                chimeGuard(sounds.playStop(), STOP_CHIME_MARGIN_MS)
                isAwake = false
                isMusic = false
                protocol.closeAudioChannel()
                state.value = VoiceState.IDLE
                LocalMusicPlayer.releaseAfterVoice()
                // Matches backToWake()'s reset -- without it, a wake detector with real
                // cross-call state (e.g. MaiOiWakeWordDetector's frame accumulator + native
                // frontend buffers) can carry stale partial state into the next listening
                // session and misfire immediately on resume.
                wakeWord.reset()
            }
        }
    }

    private fun addMessage(sender: String, text: String) {
        if (text.trimStart().startsWith("%")) return  // skip server tool-call markers ("% get_weather")
        messages.value = messages.value + ChatMessage(sender, text)
        ConversationLog.add(sender, text)  // for the web control panel's chat view
    }

    fun dispose() {
        try {
            protocol.dispose()
            encoder?.release()
            playback.release()
            capture.stop()
        } catch (e: Exception) {
            Log.e(TAG, "dispose error: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "VoiceAssistant"

        /** How long a typed query may go unanswered before we treat it as never delivered. The
         *  server answers a real one in about a second; this is deliberately far above that, so a
         *  slow reply is never mistaken for a lost one and read out twice. */
        private const val REPLY_DEADLINE_MS = 10_000L
        private const val REPLY_POLL_MS = 200L
    }
}
