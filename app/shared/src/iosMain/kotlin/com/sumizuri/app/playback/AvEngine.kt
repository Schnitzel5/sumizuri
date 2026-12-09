@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sumizuri.app.playback

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.model.player.SubtitleBackground
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.Foundation.*
import platform.darwin.*
import kotlin.time.Duration.Companion.milliseconds

private const val PollMs = 250L

// How often the line of a subtitle file is looked up, finer than the rest so a line does not show late.
private const val CueMs = 100L

// The start of the id of a subtitle or a sound that is inside the video, then its place in the list the system gives.
private const val InsideSubtitle = "in:s:"
private const val InsideAudio = "in:a:"
private const val MasterScheme = "sumizuri-hls"
private const val MasterUrl = "$MasterScheme://master.m3u8"

// Plays a video with AVPlayer of the system. It plays what the system can play, which is the streams and files of the usual kinds. The subtitles and sounds in the video are chosen with the system, and the subtitle files of a source are read here and drawn by the screen.
class AvEngine : PlayerEngine {
    private val mutable = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = mutable

    val player = AVPlayer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var speed = 1f

    // The line of a subtitle file that shows now, which the screen draws over the picture, and how it looks and how high it stands.
    private val shown = MutableStateFlow<String?>(null)
    val cue: StateFlow<String?> = shown
    private val looks = MutableStateFlow(SubtitleStyle())
    val style: StateFlow<SubtitleStyle> = looks
    private val raised = MutableStateFlow(0f)
    val lift: StateFlow<Float> = raised

    private var media: PlayerMedia? = null
    private var cues: List<SubtitleCue> = emptyList()
    private var cueLoad: Job? = null
    private var sidecar: String? = null

    // The subtitle and sound choices inside the video, read once the video is ready.
    private var readTracks = false
    private var legible: AVMediaSelectionGroup? = null
    private var audible: AVMediaSelectionGroup? = null
    private var inSubtitles: List<AVMediaSelectionOption> = emptyList()
    private var inAudios: List<AVMediaSelectionOption> = emptyList()
    private var playlistLoader: PairedPlaylistLoader? = null
    private var localServer: LocalHlsServer? = null
    private val loaderQueue = dispatch_queue_create("com.sumizuri.hls", null)

    init {
        activateAudio()
        scope.launch {
            while (isActive) {
                refresh()
                delay(PollMs.milliseconds)
            }
        }
        scope.launch {
            while (isActive) {
                val now = (CMTimeGetSeconds(player.currentTime()).takeIf { it.isFinite() } ?: 0.0) * 1000
                val text = if (cues.isEmpty()) null else SubtitleParser.at(cues, now.toLong()).ifEmpty { null }
                if (shown.value != text) shown.value = text
                delay(CueMs.milliseconds)
            }
        }
    }

    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        val localPath = localFilePath(media.url)
        val asset = if (localPath != null) {
            val isLocalHls = localPath.lowercase().endsWith(".m3u8") || media.type == "hls"
            if (isLocalHls) {
                val path = localPath.toPath()
                val folder = path.parent
                val server = localServer ?: LocalHlsServer.start()?.also { localServer = it }
                if (folder == null || server == null) {
                    mutable.update {
                        it.copy(
                            problem = PlayerProblem.Failed,
                            message = "The saved video could not be opened",
                        )
                    }
                    return
                }
                val paired = media.pairedAudio?.takeIf { track ->
                    val audioPath = track.url?.let(::localFilePath)?.toPath()
                    audioPath != null && audioPath.parent == folder && FileSystem.SYSTEM.exists(audioPath)
                }
                val audioName = paired?.url?.let(::localFilePath)?.toPath()?.name
                val master = if (paired != null && audioName != null) {
                    masterPlaylist(path.name, paired.copy(url = audioName))
                } else {
                    null
                }
                val servedUrl = server.expose(folder, path.name, master)
                playlistLoader = null
                AVURLAsset(uRL = NSURL.URLWithString(servedUrl)!!, options = null)
            } else {
                playlistLoader = null
                AVURLAsset(uRL = NSURL.fileURLWithPath(localPath), options = null)
            }
        } else {
            val address = NSURL.URLWithString(media.url)
            if (address == null) {
                mutable.update {
                    it.copy(
                        problem = PlayerProblem.Failed,
                        message = "The address of the video is not valid",
                    )
                }
                return
            }
            // The headers a site wants with its video go in an option the system reads, though it is not documented.
            val options = mapOf<Any?, Any?>("AVURLAssetHTTPHeaderFieldsKey" to media.headers)
            val paired = media.pairedAudio?.takeIf { track ->
                val audioUrl = track.url
                !audioUrl.isNullOrBlank() &&
                    isHttp(media.url) &&
                    isHttp(audioUrl) &&
                    NSURL.URLWithString(audioUrl) != null
            }
            if (paired != null) {
                val loader = PairedPlaylistLoader(masterPlaylist(media.url, paired))
                playlistLoader = loader
                AVURLAsset(uRL = NSURL.URLWithString(MasterUrl)!!, options = options).also {
                    it.resourceLoader.setDelegate(loader, queue = loaderQueue)
                }
            } else {
                playlistLoader = null
                AVURLAsset(uRL = address, options = options)
            }
        }
        val item = AVPlayerItem(asset = asset)
        item.textStyleRules = textRules(looks.value)
        player.replaceCurrentItemWithPlayerItem(item)
        resetTracks(media)
        mutable.update {
            PlayerState(
                speed = speed,
                volume = it.volume,
                subtitles = media.subtitles.filter { track ->
                    track.url !=
                        null
                },
            )
        }
        if (startMs > 0) seekTo(startMs)
        if (play) play()
    }

    override fun play() {
        activateAudio()
        player.playImmediatelyAtRate(speed)
    }

    override fun pause() {
        player.pause()
    }

    override fun seekTo(positionMs: Long) {
        player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, 600))
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        if (player.rate > 0f) player.rate = speed
        mutable.update { it.copy(speed = speed) }
    }

    override fun setVolume(percent: Int) {
        player.volume = (percent / 100f).coerceIn(0f, 1f)
        mutable.update { it.copy(volume = percent) }
    }

    override fun selectSubtitle(id: String?) {
        cueLoad?.cancel()
        cues = emptyList()
        sidecar = null
        val item = player.currentItem
        val group = legible
        val inside = id?.takeIf { it.startsWith(InsideSubtitle) }?.removePrefix(InsideSubtitle)?.toIntOrNull()
        when {
            // A track in the video is chosen with the system, which draws it.
            inside != null -> if (item != null &&
                group != null
            ) {
                item.selectMediaOption(inSubtitles.getOrNull(inside), group)
            }

            // A file of the source is read here, and the system shows none meanwhile.
            else -> {
                if (item != null && group != null) item.selectMediaOption(null, group)
                if (id != null) {
                    sidecar = id
                    loadCues(id)
                }
            }
        }
        mutable.update { it.copy(subtitle = id) }
    }

    override fun selectAudio(id: String) {
        val item = player.currentItem ?: return
        val group = audible ?: return
        val at = id.removePrefix(InsideAudio).toIntOrNull() ?: return
        val option = inAudios.getOrNull(at) ?: return
        item.selectMediaOption(option, group)
        mutable.update { it.copy(audio = id) }
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        looks.value = style
        player.currentItem?.textStyleRules = textRules(style)
    }

    // The system draws the subtitles of the video itself, so only the subtitle files of a source are lifted.
    override fun setSubtitleLift(share: Float) {
        raised.value = share
    }

    override fun release() {
        cueLoad?.cancel()
        scope.cancel()
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        playlistLoader = null
        localServer?.close()
        localServer = null
        AVAudioSession.sharedInstance().setActive(
            false,
            withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
            error = null,
        )
    }

    private fun activateAudio() {
        val session = AVAudioSession.sharedInstance()
        memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (!session.setCategory(
                    AVAudioSessionCategoryPlayback,
                    mode = AVAudioSessionModeMoviePlayback,
                    options = 0u,
                    error = err.ptr,
                )
            ) {
                AppLog.warn("player", "audio category failed: ${err.value?.localizedDescription}")
            }
            err.value = null
            if (!session.setActive(true, error = err.ptr)) {
                AppLog.warn("player", "audio session activation failed: ${err.value?.localizedDescription}")
            }
        }
    }

    // Forgets the subtitles of the video before it, and keeps the files the new one comes with.
    private fun resetTracks(next: PlayerMedia) {
        media = next
        cueLoad?.cancel()
        cues = emptyList()
        sidecar = null
        shown.value = null
        readTracks = false
        legible = null
        audible = null
        inSubtitles = emptyList()
        inAudios = emptyList()
    }

    // Reads the subtitle file at the address of a track and keeps its lines to draw.
    private fun loadCues(id: String) {
        val current = media ?: return
        val track = current.subtitles.firstOrNull { it.id == id } ?: return
        val address = track.url ?: return
        cueLoad = scope.launch {
            val bytes = withContext(Dispatchers.Default) { fetchBytes(address, current.headers) }
            if (sidecar != id) return@launch
            cues = bytes?.let { SubtitleParser.parse(it.decodeToString()) }.orEmpty()
        }
    }

    // How the system draws the subtitles of the video: size, color, bold, and the edge or the box behind the letters.
    private fun textRules(style: SubtitleStyle): List<AVTextStyleRule> {
        fun channel(shift: Int) = ((style.color shr shift) and 0xFF) / 255.0
        val marks = mutableMapOf<Any?, Any?>(
            "ForegroundColorARGB" to listOf(channel(24), channel(16), channel(8), channel(0)),
            "BaseFontSizePercentageRelativeToVideoHeight" to style.sizeSp * 0.26,
            "BoldStyle" to style.bold,
        )
        when (style.background) {
            SubtitleBackground.Box -> marks["CharacterBackgroundColorARGB"] = listOf(0.7, 0.0, 0.0, 0.0)
            SubtitleBackground.Outline -> marks["EdgeStyle"] = "Uniform"
            SubtitleBackground.None -> marks["EdgeStyle"] = "None"
        }
        return listOfNotNull(AVTextStyleRule.textStyleRuleWithTextMarkupAttributes(marks))
    }

    // Reads the subtitles and sounds inside the video the first time it is ready, and which of them the system chose.
    private fun readInside(item: AVPlayerItem) {
        if (item.status != AVPlayerItemStatusReadyToPlay) return
        if (!readTracks) {
            readTracks = true
            val asset = item.asset
            legible = AVMediaCharacteristicLegible?.let { asset.mediaSelectionGroupForMediaCharacteristic(it) }
            audible = AVMediaCharacteristicAudible?.let { asset.mediaSelectionGroupForMediaCharacteristic(it) }
            inSubtitles = legible?.options.orEmpty().filterIsInstance<AVMediaSelectionOption>()
            inAudios = audible?.options.orEmpty().filterIsInstance<AVMediaSelectionOption>()
        }
        val files = media?.subtitles.orEmpty().filter { it.url != null }
        val subtitles =
            files + inSubtitles.mapIndexed { index, option -> named("$InsideSubtitle$index", option, index) }
        val audios = inAudios.mapIndexed { index, option -> named("$InsideAudio$index", option, index) }
        val selection = item.currentMediaSelection
        val picked = legible?.let { selection.selectedMediaOptionInMediaSelectionGroup(it) }
        val subtitle = sidecar ?: inSubtitles.indexOf(picked).takeIf { it >= 0 }?.let { "$InsideSubtitle$it" }
        val spoken = audible?.let { selection.selectedMediaOptionInMediaSelectionGroup(it) }
        val audio = inAudios.indexOf(spoken).takeIf { it >= 0 }?.let { "$InsideAudio$it" }
        mutable.update { it.copy(subtitles = subtitles, audios = audios, subtitle = subtitle, audio = audio) }
    }

    private fun named(id: String, option: AVMediaSelectionOption, index: Int): PlayerTrack {
        val tag = option.extendedLanguageTag
        return PlayerTrack(
            id,
            TrackNames.label(option.displayName, tag),
            tag?.substringBefore('-'),
            ordinal = index + 1,
        )
    }

    // Reads how the player is doing and puts it in the state.
    private fun refresh() {
        val item = player.currentItem ?: return
        val seconds = CMTimeGetSeconds(player.currentTime())
        val total = CMTimeGetSeconds(item.duration)
        val position = if (seconds.isFinite()) (seconds * 1000).toLong() else 0L
        val length = if (total.isFinite()) (total * 1000).toLong() else 0L
        val size = item.presentationSize.useContents { width.toInt() to height.toInt() }
        val failed = item.status == AVPlayerItemStatusFailed
        readInside(item)
        mutable.update {
            it.copy(
                ready = length > 0,
                playing = player.rate > 0f,
                buffering = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate,
                ended = length > 0 && position >= length - 500,
                positionMs = position,
                durationMs = length,
                videoWidth = size.first,
                videoHeight = size.second,
                problem = if (failed) PlayerProblem.Failed else null,
                message = if (failed) item.error?.localizedDescription else null,
            )
        }
    }
}

private fun localFilePath(url: String): String? {
    if (!url.startsWith("file:", ignoreCase = true)) return null
    val raw = url.removePrefix("file://").removePrefix("file:").let {
        if (it.startsWith("/")) it else "/$it"
    }
    if (FileSystem.SYSTEM.exists(raw.toPath())) return raw
    val decoded = NSString.create(string = raw).stringByRemovingPercentEncoding
    return if (decoded != null && FileSystem.SYSTEM.exists(decoded.toPath())) decoded else raw
}

private fun isHttp(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

private fun masterPlaylist(videoUrl: String, audio: PlayerTrack): String {
    fun clean(value: String) = value.replace("\"", "").replace("\r", "").replace("\n", "")
    val name = clean(audio.label).ifBlank { "Audio" }
    val lang = audio.language?.takeIf { it.isNotBlank() }?.let { ",LANGUAGE=\"${clean(it)}\"" }.orEmpty()
    val audioUrl = clean(audio.url.orEmpty())
    return "#EXTM3U\n" +
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"$name\"$lang,DEFAULT=YES,AUTOSELECT=YES,URI=\"$audioUrl\"\n" +
        "#EXT-X-STREAM-INF:BANDWIDTH=1000000,AUDIO=\"audio\"\n" +
        clean(videoUrl)
}

private class PairedPlaylistLoader(playlist: String) :
    NSObject(),
    AVAssetResourceLoaderDelegateProtocol {
    private val bytes: NSData = playlist.encodeToByteArray().let { raw ->
        raw.usePinned { NSData.create(bytes = it.addressOf(0), length = raw.size.convert()) }
    }

    override fun resourceLoader(
        resourceLoader: AVAssetResourceLoader,
        shouldWaitForLoadingOfRequestedResource: AVAssetResourceLoadingRequest,
    ): Boolean {
        val url = shouldWaitForLoadingOfRequestedResource.request.URL?.absoluteString ?: return false
        if (!url.startsWith("$MasterScheme://")) return false
        shouldWaitForLoadingOfRequestedResource.contentInformationRequest?.apply {
            contentType = "application/vnd.apple.mpegurl"
            contentLength = bytes.length.toLong()
            byteRangeAccessSupported = false
        }
        shouldWaitForLoadingOfRequestedResource.dataRequest?.respondWithData(bytes)
        shouldWaitForLoadingOfRequestedResource.finishLoading()
        return true
    }
}
