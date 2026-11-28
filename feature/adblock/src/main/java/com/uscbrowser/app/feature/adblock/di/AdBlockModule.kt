package com.uscbrowser.app.feature.adblock.di

import com.uscbrowser.app.feature.adblock.data.AdBlockEngineImpl
import com.uscbrowser.app.feature.adblock.domain.AdBlockEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AdBlockModule {

    @Binds
    @Singleton
    abstract fun bindAdBlockEngine(impl: AdBlockEngineImpl): AdBlockEngine
}
