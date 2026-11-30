package com.neartok.app.core.di

import android.content.Context
import androidx.work.WorkManager
import com.neartok.app.BuildConfig
import com.neartok.app.core.network.BipPluginNetworkInterceptor
import com.neartok.app.core.network.GhostModeInterceptor
import com.neartok.app.core.network.MessageArchiveInterceptor
import com.neartok.app.core.network.RegionSpoofInterceptor
import com.neartok.app.core.network.SessionInterceptor
import com.neartok.app.core.network.SignatureInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun provideOkHttpClient(
        bipPluginInterceptor: BipPluginNetworkInterceptor,
        regionInterceptor: RegionSpoofInterceptor,
        ghostInterceptor: GhostModeInterceptor,
        messageInterceptor: MessageArchiveInterceptor,
        sessionInterceptor: SessionInterceptor,
        signatureInterceptor: SignatureInterceptor,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(bipPluginInterceptor)
            .addInterceptor(regionInterceptor)
            .addInterceptor(ghostInterceptor)
            .addInterceptor(messageInterceptor)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(signatureInterceptor)

        if (BuildConfig.DEBUG) {
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                    redactHeader("Cookie")
                    redactHeader("Authorization")
                    redactHeader("Set-Cookie")
                },
            )
        }
        return builder.build()
    }
}
