package com.pixelpatcher.core.telephony

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TelephonyModule {

    @Binds
    @Singleton
    abstract fun bindTelephonyRepository(impl: RealTelephonyRepository): TelephonyRepository

    @Binds
    @Singleton
    abstract fun bindTelephonyStrings(impl: AndroidTelephonyStrings): TelephonyStrings
}
