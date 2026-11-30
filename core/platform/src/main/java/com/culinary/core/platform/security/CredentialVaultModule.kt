package com.culinary.core.platform.security

import com.culinary.core.domain.platform.CredentialVault
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CredentialVaultModule {
    @Binds
    @Singleton
    abstract fun bindCredentialVault(impl: AndroidCredentialVault): CredentialVault
}
