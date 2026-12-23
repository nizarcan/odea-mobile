/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration

fun initKoin(config: KoinAppDeclaration? = null): KoinApplication {
	return startKoin {
		config?.invoke(this)
		modules(
			appModule,
			databaseModule,
			dataStoreModule,
			managerModule,
			repositoryModule,
			viewModelModule,
			workerModule
		)
		koin.createEagerInstances()
	}
}
