package com.uscbrowser.app.feature.browser.di

import com.uscbrowser.app.feature.browser.data.TabRepositoryImpl
import com.uscbrowser.app.feature.browser.domain.TabRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BrowserModule {

    @Binds
    @Singleton
    abstract fun bindTabRepository(impl: TabRepositoryImpl): TabRepository
}
