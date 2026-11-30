package com.culinary.core.data.di

import com.culinary.core.common.Clock
import com.culinary.core.domain.platform.CredentialVault
import com.culinary.core.domain.repository.IdentityRemoteGateway
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.usecase.identity.IdentitySessionCoordinator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object IdentityCoordinatorModule {
    @Provides
    @Singleton
    fun provideIdentitySessionCoordinator(
        gateway: IdentityRemoteGateway,
        repository: IdentityRepository,
        credentialVault: CredentialVault,
        clock: Clock,
    ): IdentitySessionCoordinator =
        IdentitySessionCoordinator(gateway, repository, credentialVault, clock)
}
