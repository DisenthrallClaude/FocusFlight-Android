package com.focusflight.core.network

import com.focusflight.core.network.model.AuthReq
import com.focusflight.core.network.model.AuthRes
import com.focusflight.core.network.model.MeRes
import com.focusflight.core.network.model.QuotaReq
import com.focusflight.core.network.model.QuotaRes
import com.focusflight.core.network.model.RedeemReq
import com.focusflight.core.network.model.RedeemRes
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * FocusFlight account service (server/ in the repo: Cloudflare Workers + D1). Replaceable: the base URL
 * comes from BuildConfig (gradle property ff.apiBaseUrl), and nothing else in the app knows the transport.
 */
interface FocusFlightApi {
    @POST("v1/auth/register") suspend fun register(@Body body: AuthReq): AuthRes
    @POST("v1/auth/login") suspend fun login(@Body body: AuthReq): AuthRes
    @GET("v1/me") suspend fun me(@Header("Authorization") bearer: String): MeRes
    @POST("v1/redeem") suspend fun redeem(@Header("Authorization") bearer: String, @Body body: RedeemReq): RedeemRes
    @GET("v1/quota") suspend fun quota(@Header("Authorization") bearer: String, @Query("month") month: String): QuotaRes
    @POST("v1/quota/consume") suspend fun consume(@Header("Authorization") bearer: String, @Body body: QuotaReq): QuotaRes

    companion object {
        fun create(baseUrl: String = BuildConfig.API_BASE_URL): FocusFlightApi {
            val http = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).writeTimeout(12, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true).build()
            return Retrofit.Builder().baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
                .client(http).addConverterFactory(GsonConverterFactory.create()).build()
                .create(FocusFlightApi::class.java)
        }
    }
}
