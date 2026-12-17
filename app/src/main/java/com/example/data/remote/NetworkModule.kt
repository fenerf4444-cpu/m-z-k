package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {
    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionSpecs(
                listOf(
                    ConnectionSpec.MODERN_TLS,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
                )
            )
            .addInterceptor(logging)
        TlsCompat.applyTo(builder).build()
    }

    val deezerApi: DeezerApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.deezer.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(DeezerApiService::class.java)
    }

    val itunesApi: ITunesApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://itunes.apple.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ITunesApiService::class.java)
    }

    val audiusApi: AudiusApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://discoveryprovider.audius.co/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(AudiusApiService::class.java)
    }

    val radioBrowserApi: RadioBrowserApiService by lazy {
        val radioClient = okHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://de2.api.radio-browser.info/")
            .client(radioClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(RadioBrowserApiService::class.java)
    }

    val lyricsApi: LyricsApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://lrclib.net/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(LyricsApiService::class.java)
    }

    val pipedClient: PipedAudioClient by lazy {
        PipedAudioClient(okHttpClient, moshi, streamProbe)
    }

    val innerTubeService: InnerTubeMusicService by lazy {
        InnerTubeMusicService(okHttpClient, streamProbe)
    }

    val newPipeEngine: NewPipeExtractorEngine by lazy {
        NewPipeExtractorEngine(okHttpClient, streamProbe)
    }

    val subsonicClient: SubsonicClient by lazy {
        SubsonicClient(okHttpClient, moshi)
    }

    val sponsorBlockClient: SponsorBlockClient by lazy {
        SponsorBlockClient(okHttpClient)
    }

    val searchSuggestionsClient: SearchSuggestionsClient by lazy {
        SearchSuggestionsClient(okHttpClient)
    }

    val multiSourceLyricsClient: MultiSourceLyricsClient by lazy {
        MultiSourceLyricsClient(lyricsApi, okHttpClient)
    }

    val streamProbe: StreamProbe by lazy {
        StreamProbe(okHttpClient)
    }
}
