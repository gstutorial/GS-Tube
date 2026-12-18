package com.utube.mobile.player

import com.google.android.exoplayer2.source.sabr.SabrLiveHeadProtocol
import com.google.android.exoplayer2.source.sabr.parser.misc.Utils
import com.liskovsoft.googlecommon.common.helpers.DefaultHeaders
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.sharedutils.okhttp.OkHttpManager
import com.liskovsoft.youtubeapi.videoinfo.SabrLiveHead
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

object SabrLiveHeadFetcher : SabrLiveHead.Source {
    private val PROTOBUF = MediaType.parse("application/x-protobuf")
    private const val MAX_REDIRECTS = 2
    private const val TIMEOUT_MS = 5_000L

    fun install() {
        SabrLiveHead.setSource(this)
    }

    @Throws(IOException::class)
    override fun fetch(
        serverAbrStreamingUrl: String,
        videoPlaybackUstreamerConfig: String,
        poToken: String?,
        clientInfo: MediaItemFormatInfo.ClientInfo,
        audio: SabrLiveHead.Format,
        video: SabrLiveHead.Format?
    ): SabrLiveHead? {
        val body = SabrLiveHeadProtocol.createRequestBody(
            videoPlaybackUstreamerConfig,
            poToken,
            clientInfo,
            audio,
            video
        )
        val client = OkHttpManager.instance().client.newBuilder()
            .callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        var url = serverAbrStreamingUrl

        for (i in 0..MAX_REDIRECTS) {
            val request = Request.Builder()
                .url(Utils.updateQuery(url, "rn", 0))
                .header("User-Agent", DefaultHeaders.APP_USER_AGENT)
                .header("Accept", "application/vnd.yt-ump")
                .post(RequestBody.create(PROTOBUF, body))
                .build()

            client.newCall(request).execute().use { response ->
                val responseBody = response.body()
                if (!response.isSuccessful || responseBody == null) {
                    return null
                }
                val result = SabrLiveHeadProtocol.readResponse(responseBody.byteStream())
                val redirect = result.redirectUrl
                if (result.head != null || redirect == null) {
                    return result.head
                }
                url = redirect
            }
        }
        return null
    }
}
