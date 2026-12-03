package com.culinary.core.data.di

import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.dao.PurchaseOrderDao
import com.culinary.core.database.dao.PurchaseOrderItemDao
import com.culinary.core.database.dao.SupplierDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 采购单与供应商 DAO 装配。 */
@Module
@InstallIn(SingletonComponent::class)
object PurchaseDaoModule {
    @Provides
    @Singleton
    fun providePurchaseOrderDao(database: CulinaryDatabase): PurchaseOrderDao =
        database.purchaseOrderDao()

    @Provides
    @Singleton
    fun providePurchaseOrderItemDao(database: CulinaryDatabase): PurchaseOrderItemDao =
        database.purchaseOrderItemDao()

    @Provides
    @Singleton
    fun provideSupplierDao(database: CulinaryDatabase): SupplierDao =
        database.supplierDao()
}
