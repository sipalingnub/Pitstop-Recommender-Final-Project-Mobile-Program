package com.example.pitstoprecommender.core.network

import com.example.pitstoprecommender.BuildConfig
import com.example.pitstoprecommender.data.remote.AiBackendApi
import com.example.pitstoprecommender.data.remote.NominatimApi
import com.example.pitstoprecommender.data.remote.OsrmApi
import com.example.pitstoprecommender.data.remote.OverpassApi
import com.example.pitstoprecommender.data.remote.PlacesApi
import com.example.pitstoprecommender.data.remote.SuggestApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Builds HTTP clients. Every request carries an identifying User-Agent, which the
 * OpenStreetMap community services (Nominatim, Overpass, OSRM demo servers) require.
 */
object NetworkModule {
    const val USER_AGENT = "PitstopRecommender/${BuildConfig.VERSION_NAME} (Android; university mobile programming project)"

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    private fun baseClient(readTimeoutSec: Long) = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .callTimeout(readTimeoutSec + 15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .apply { enableModernTls(this) }
        .apply {
            if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        }
        .build()

    /**
     * The FOSSGIS OSRM servers accept only TLS 1.3, which Android's built-in stack supports from
     * Android 10 (API 29). On API 24–28 we use the bundled Conscrypt provider for the sockets,
     * while keeping the platform trust manager so res/xml/network_security_config.xml still applies.
     * (SDK_INT is 0 in JVM unit tests, where this is skipped.)
     */
    private fun enableModernTls(builder: OkHttpClient.Builder) {
        if (android.os.Build.VERSION.SDK_INT !in 1..28) return
        runCatching {
            val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as java.security.KeyStore?)
            val trustManager = tmf.trustManagers.filterIsInstance<javax.net.ssl.X509TrustManager>().first()
            val context = javax.net.ssl.SSLContext.getInstance("TLS", org.conscrypt.Conscrypt.newProvider())
            context.init(null, arrayOf(trustManager), null)
            builder.sslSocketFactory(context.socketFactory, trustManager)
        }.onFailure { android.util.Log.w("NetworkModule", "Conscrypt unavailable; using platform TLS", it) }
    }

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    private val standardClient by lazy { baseClient(30) }
    private val slowClient by lazy { baseClient(95) } // Overpass corridor queries: server timeout is 80 s

    val nominatim: NominatimApi by lazy { retrofit("https://nominatim.openstreetmap.org/", standardClient).create(NominatimApi::class.java) }
    val osrm: OsrmApi by lazy { retrofit("https://routing.openstreetmap.de/", standardClient).create(OsrmApi::class.java) }
    val overpass: OverpassApi by lazy { retrofit("https://overpass-api.de/", slowClient).create(OverpassApi::class.java) }
    val aiBackend: AiBackendApi by lazy { retrofit("http://localhost/", baseClient(45)).create(AiBackendApi::class.java) }

    // Via our backend (Geoapify). The URL is passed per call with @Url, so the base is a placeholder.
    val places: PlacesApi by lazy { retrofit("http://localhost/", standardClient).create(PlacesApi::class.java) }
    val autocomplete: SuggestApi by lazy { retrofit("http://localhost/", standardClient).create(SuggestApi::class.java) }
}