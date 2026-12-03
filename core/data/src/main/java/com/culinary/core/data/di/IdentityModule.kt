package com.culinary.core.data.di

import com.culinary.core.data.identity.SupabaseIdentityRemoteGateway
import com.culinary.core.data.repository.IdentityRepositoryImpl
import com.culinary.core.data.repository.SupabaseWorkHubRepository
import com.culinary.core.domain.repository.WorkHubRepository
import com.culinary.core.domain.repository.IdentityRepository
import com.culinary.core.domain.repository.IdentityRemoteGateway
import com.culinary.core.domain.repository.StaffRequestRemoteGateway
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class IdentityModule {
    @Binds
    @Singleton
    abstract fun bindIdentityRepository(impl: IdentityRepositoryImpl): IdentityRepository

    @Binds
    @Singleton
    abstract fun bindWorkHubRepository(impl: SupabaseWorkHubRepository): WorkHubRepository

    @Binds
    @Singleton
    abstract fun bindIdentityRemoteGateway(impl: SupabaseIdentityRemoteGateway): IdentityRemoteGateway

    @Binds
    @Singleton
    abstract fun bindStaffRequestRemoteGateway(impl: SupabaseIdentityRemoteGateway): StaffRequestRemoteGateway
}
