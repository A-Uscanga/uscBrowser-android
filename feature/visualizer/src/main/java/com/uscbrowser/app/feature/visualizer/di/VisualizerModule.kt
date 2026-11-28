package com.uscbrowser.app.feature.visualizer.di

import com.uscbrowser.app.feature.visualizer.data.WebAudioCaptureController
import com.uscbrowser.app.feature.visualizer.domain.AudioCaptureController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class VisualizerModule {

    @Binds
    @Singleton
    abstract fun bindAudioCaptureController(impl: WebAudioCaptureController): AudioCaptureController
}
