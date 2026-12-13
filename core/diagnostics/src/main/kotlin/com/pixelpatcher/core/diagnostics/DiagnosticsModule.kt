package com.pixelpatcher.core.diagnostics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DiagnosticsModule {

    @Binds
    @Singleton
    abstract fun bindDiagnosticsEngine(impl: LiveDiagnosticsOrchestrator): DiagnosticsEngine

    @Binds
    @Singleton
    abstract fun bindDiagnosticsStrings(impl: AndroidDiagnosticsStrings): DiagnosticsStrings
}
