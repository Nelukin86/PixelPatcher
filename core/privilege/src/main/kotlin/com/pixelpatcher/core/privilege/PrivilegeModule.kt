package com.pixelpatcher.core.privilege

import com.pixelpatcher.core.privilege.localadb.LocalAdbTransport
import com.pixelpatcher.core.privilege.localadb.NoOpLocalAdbTransport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PrivilegeModule {

    @Binds
    @Singleton
    abstract fun bindLocalAdbTransport(impl: NoOpLocalAdbTransport): LocalAdbTransport

    @Binds
    @Singleton
    abstract fun bindPrivilegeBridge(impl: AdaptivePrivilegeBridge): PrivilegeBridge
}
