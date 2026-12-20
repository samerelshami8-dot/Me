package com.jack.youtuberadio.radio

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

data class RadioStation(
    val id: String,
    val name: String,
    val subtitle: String,
    val youtubeUrl: String,
    val isLive: Boolean = true,
)

data class ResolvedStream(
    val title: String,
    val uploader: String,
    val streamUrl: String,
    val isLiveHls: Boolean,
    val thumbnailUrl: String?,
)

object YouTubeRadioExtractor {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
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

    suspend fun resolveStream(youtubeUrl: String): Result<ResolvedStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInit()
                val extractor = ServiceList.YouTube.getStreamExtractor(youtubeUrl)
                extractor.fetchPage()

                val hlsUrl = extractor.hlsUrl.orEmpty()
                val bestAudioUrl = extractor.audioStreams
                    .filter { it.content.isNotBlank() }
                    .maxByOrNull { it.averageBitrate }
                    ?.content
                    .orEmpty()

                val finalUrl = hlsUrl.ifBlank { bestAudioUrl }
                require(finalUrl.isNotBlank()) { "No playable audio stream found for this URL." }

                val thumb = extractor.thumbnails.maxByOrNull { it.width }?.url

                ResolvedStream(
                    title = extractor.name.ifBlank { "YouTube Radio" },
                    uploader = extractor.uploaderName.orEmpty(),
                    streamUrl = finalUrl,
                    isLiveHls = hlsUrl.isNotBlank(),
                    thumbnailUrl = thumb,
                )
            }
        }

    suspend fun searchYouTube(query: String): Result<List<RadioStation>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInit()
                val searchExtractor = ServiceList.YouTube.getSearchExtractor(query)
                searchExtractor.fetchPage()

                searchExtractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .sortedByDescending {
                        it.streamType == StreamType.LIVE_STREAM ||
                            it.streamType == StreamType.AUDIO_LIVE_STREAM
                    }
                    .distinctBy { it.url }
                    .take(15)
                    .map { item ->
                        val live = item.streamType == StreamType.LIVE_STREAM ||
                            item.streamType == StreamType.AUDIO_LIVE_STREAM
                        RadioStation(
                            id = item.url.hashCode().toString(),
                            name = item.name.orEmpty(),
                            subtitle = buildString {
                                append(item.uploaderName ?: "YouTube")
                                if (live) append(" • LIVE")
                            },
                            youtubeUrl = item.url,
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
            builder.header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36",
            )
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
