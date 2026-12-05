package com.lyricprompter.di

import android.content.Context
import com.lyricprompter.audio.routing.AudioRouter
import com.lyricprompter.audio.tts.CountInPlayer
import com.lyricprompter.audio.tts.PromptAudioCache
import com.lyricprompter.audio.tts.PromptSpeaker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AudioModule {

    @Provides
    @Singleton
    fun provideAudioRouter(@ApplicationContext context: Context): AudioRouter {
        return AudioRouter(context)
    }

    @Provides
    @Singleton
    fun providePromptSpeaker(
        @ApplicationContext context: Context,
        audioRouter: AudioRouter
    ): PromptSpeaker {
        return PromptSpeaker(context, audioRouter)
    }

    @Provides
    @Singleton
    fun providePromptAudioCache(
        @ApplicationContext context: Context,
        promptSpeaker: PromptSpeaker
    ): PromptAudioCache {
        return PromptAudioCache(context, promptSpeaker)
    }

    @Provides
    @Singleton
    fun provideCountInPlayer(
        promptSpeaker: PromptSpeaker,
        audioRouter: AudioRouter
    ): CountInPlayer {
        return CountInPlayer(promptSpeaker, audioRouter)
    }
}
