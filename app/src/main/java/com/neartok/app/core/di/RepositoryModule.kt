package com.neartok.app.core.di

import com.neartok.app.core.network.CompositeSignatureProvider
import com.neartok.app.core.network.SignatureProvider
import com.neartok.app.data.feed.DefaultFeedRepository
import com.neartok.app.data.figures.DefaultAiFigureRepository
import com.neartok.app.data.download.DefaultDownloadRepository
import com.neartok.app.domain.AiFigureRepository
import com.neartok.app.domain.DownloadRepository
import com.neartok.app.domain.FeedRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindFeedRepository(impl: DefaultFeedRepository): FeedRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(impl: DefaultDownloadRepository): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindAiFigureRepository(impl: DefaultAiFigureRepository): AiFigureRepository

    @Binds
    @Singleton
    abstract fun bindSignatureProvider(impl: CompositeSignatureProvider): SignatureProvider
}
