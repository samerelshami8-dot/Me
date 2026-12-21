package com.jack.youtuberadio.radio

import com.jack.youtuberadio.data.RadioStation
import com.jack.youtuberadio.data.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.TimeUnit

object YouTubeRadioExtractor {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpDownloader(client))
                initialized = true
            }
        }
    }

    private fun StreamInfoItem.isLiveItem() =
        streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM

    /** Searches the station's query and returns the first live result's URL and thumbnail. */
    suspend fun searchLive(query: String): Result<Pair<String, String?>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInit()
                val search = ServiceList.YouTube.getSearchExtractor(query)
                search.fetchPage()
                val items = search.initialPage.items.filterIsInstance<StreamInfoItem>()
                val pick = items.firstOrNull { it.isLiveItem() } ?: items.firstOrNull()
                requireNotNull(pick) { "No live stream found." }
                pick.url to pick.thumbnails.maxByOrNull { it.width }?.url
            }
        }

    suspend fun resolveStream(youtubeUrl: String): Result<ResolvedStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInit()
                val extractor = ServiceList.YouTube.getStreamExtractor(youtubeUrl)
                extractor.fetchPage()

                val hlsUrl = extractor.hlsUrl.orEmpty()
                val muxed = extractor.videoStreams
                    .filter { it.content.isNotBlank() && !it.isVideoOnly }
                    .maxByOrNull { it.height.coerceAtMost(480) }
                val bestAudio = extractor.audioStreams
                    .filter { it.content.isNotBlank() }
                    .maxByOrNull { it.averageBitrate }

                val finalUrl = when {
                    hlsUrl.isNotBlank() -> hlsUrl
                    muxed != null -> muxed.content
                    else -> bestAudio?.content.orEmpty()
                }
                require(finalUrl.isNotBlank()) { "No playable stream found for this URL." }

                ResolvedStream(
                    title = extractor.name.ifBlank { "YouTube Radio" },
                    uploader = extractor.uploaderName.orEmpty(),
                    streamUrl = finalUrl,
                    isLiveHls = hlsUrl.isNotBlank(),
                    thumbnailUrl = extractor.thumbnails.maxByOrNull { it.width }?.url,
                    hasVideo = hlsUrl.isNotBlank() || muxed != null,
                )
            }
        }

    suspend fun searchYouTube(query: String, liveOnly: Boolean): Result<List<RadioStation>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInit()
                val searchExtractor = ServiceList.YouTube.getSearchExtractor(
                    if (liveOnly) "$query live" else query,
                )
                searchExtractor.fetchPage()

                searchExtractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .filter { !liveOnly || it.isLiveItem() }
                    .sortedByDescending { it.isLiveItem() }
                    .distinctBy { it.url }
                    .take(25)
                    .map { item ->
                        val live = item.isLiveItem()
                        RadioStation(
                            id = "yt_" + item.url.hashCode().toString(),
                            name = item.name.orEmpty(),
                            subtitle = item.uploaderName ?: "YouTube",
                            youtubeUrl = item.url,
                            thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                            isLive = live,
                        )
                    }
            }
        }
}

private class OkHttpDownloader(
    private val client: OkHttpClient,
) : Downloader() {

    override fun execute(request: Request): Response {
        val method = request.httpMethod().uppercase()
        val body = request.dataToSend()?.toRequestBody()
            ?: if (method == "POST" || method == "PUT" || method == "PATCH") ByteArray(0).toRequestBody() else null
        val builder = okhttp3.Request.Builder()
            .method(method, body)
            .url(request.url())

        var hasUserAgent = false
        request.headers().forEach { (name, values) ->
            if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                hasUserAgent = true
            }
            when {
                values.size > 1 -> {
                    builder.removeHeader(name)
                    values.forEach { builder.addHeader(name, it) }
                }
                values.size == 1 -> builder.header(name, values[0])
            }
        }

        if (!hasUserAgent) {
            builder.header("User-Agent", YouTubeRadioExtractor.USER_AGENT)
        }

        val response = client.newCall(builder.build()).execute()
        if (response.code == 429) {
            response.close()
            throw ReCaptchaException("reCaptcha Challenge requested", request.url())
        }

        return response.use { r ->
            Response(
                r.code,
                r.message,
                r.headers.toMultimap(),
                r.body.string(),
                r.request.url.toString(),
            )
        }
    }
}
