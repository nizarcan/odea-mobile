/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import android.content.Context
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.intercept.Interceptor
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.transitionFactory
import coil3.serviceLoaderEnabled
import coil3.size.Dimension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.createHttpClientWithPreferences
import kotlin.math.abs

class CoilSingleton(
	private val context: Context,
	accountPreferences: AccountPreferences,
	dnsResolver: OdeaDnsResolver,
	private val storageManager: StorageManager,
	private val sessionManager: SessionManager,
	private val accountStore: AccountStore,
	private val caches: CoilCaches,
	accountSession: AccountSession
) : AutoCloseable {
	private val accountId = accountSession.accountId

	@OptIn(ExperimentalCoilApi::class)
	private val networkClient = createHttpClientWithPreferences(
		accountPreferences = accountPreferences,
		dnsResolver = dnsResolver,
		maxRequestsPerHost = IMAGE_REQUESTS_PER_HOST
	)

	@OptIn(ExperimentalCoilApi::class)
	private val networkFetcher = KtorNetworkFetcherFactory(networkClient)

	private fun isUsableMemoryHit(request: ImageRequest, requiredPx: Int): Boolean {
		if (!request.memoryCachePolicy.readEnabled) return false
		val rawKey = request.memoryCacheKey ?: return false
		val memoryKey = MemoryCache.Key(rawKey, request.memoryCacheKeyExtras)
		val cached = caches.memoryCache[memoryKey] ?: return false
		return caches.coverResolutions.canReuse(memoryKey, cached.image.width, cached.image.height, requiredPx)
	}

	private fun targetBucketPx(width: Dimension): Int? =
		(width as? Dimension.Pixels)?.let { pixels -> COVER_ART_BUCKETS.minBy { abs(it - pixels.px) } }

	// https://slack-chats.kotlinlang.org/t/8294624/hi-i-m-using-coil-to-load-images-in-compose-and-i-need-to-se
	private inner class SizeInterceptor : Interceptor {
		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val request = chain.request
			if (accountStore.isAvatarCacheKey(accountId, request.diskCacheKey)) return chain.proceed()

			val width = chain.size.width
			val targetPx = targetBucketPx(width)
			val requiredPx = targetPx ?: CoverResolutionTracker.ORIGINAL_PX

			// Fast path: if RAM already holds a high-enough bitmap, skip URL parsing and disk I/O
			if (isUsableMemoryHit(request, requiredPx)) {
				return chain.proceed()
			}

			val sizedRequest = if (targetPx != null && request.data is String) {
				val url = (request.data as String).replace(SIZE_PARAM_REGEX, "")
				val targetSize = targetPx.toString()

				val uri = url.toUri()
				val idParam = uri.getQueryParameter("id")
				// account ids can be identical between servers, so cache keys are namespaced
				val accountPrefix = accountStore.coverCachePrefix(accountId)
				val baseKey = idParam?.let { accountPrefix + it } ?: request.diskCacheKey

				// servers with server side image sizing (ABS) get a fixed width bucket in the URL,
				// everyone else keeps the historical `size` query parameter
				val serverSizedUrl = sessionManager.api.resizeCoverArtUrl(url, (width as Dimension.Pixels).px)
				val sized = sizedCoverArtUrl(
					baseUrl = url,
					subsonicTargetSize = targetSize,
					serverSizedUrl = serverSizedUrl,
					coverArtId = idParam
				)
				val sizedCacheKey = accountPrefix + sized.cacheKey

				val (finalData, finalCacheKey) = withContext(Dispatchers.IO) {
					val isCached = { key: String ->
						caches.diskCache.openSnapshot(key)?.use { true } == true
					}
					when {
						isCached(sizedCacheKey) -> sized.url.toUri() to sizedCacheKey
						baseKey != null && isCached(baseKey) -> request.data to baseKey
						else -> {
							val larger = if (serverSizedUrl == null) {
								largerCachedCoverArt(url, targetPx, idParam) { isCached(accountPrefix + it) }
							} else {
								null
							}
							val best = larger ?: sized
							best.url.toUri() to accountPrefix + best.cacheKey
						}
					}
				}

				// Memory keys stay size independent so the same cover at a smaller bucket can reuse
				// a larger cached bitmap, see `guardMemoryRead` for the other direction. Disk keys
				// stay bucketed exactly as before so existing caches keep hitting.
				val builder = request.newBuilder().data(finalData)
				request.diskCacheKey?.let {
					builder.diskCacheKey(finalCacheKey)
				}
				builder.build()
			} else {
				request
			}

			val memoryKey = request.memoryCacheKey?.let { MemoryCache.Key(it, request.memoryCacheKeyExtras) }
				?: return chain.withRequest(sizedRequest).proceed()

			val newRequest = guardMemoryRead(sizedRequest, memoryKey, requiredPx)
			val result = chain.withRequest(newRequest).proceed()
			if (
				result is SuccessResult &&
				result.dataSource != DataSource.MEMORY_CACHE &&
				newRequest.memoryCachePolicy.writeEnabled
			) {
				caches.coverResolutions.record(memoryKey, requiredPx, result.image.width, result.image.height)
			}
			return result
		}

		/**
		 * Coil only checks whether a memory cached bitmap is big enough when it was downsampled while
		 * decoding. Server resized covers never are, so a thumbnail cached under the shared key would
		 * be reused for the full size album art. Skip the memory read unless the cached bitmap came
		 * from a bucket at least as large as this one; the fresh load then replaces it.
		 */
		private fun guardMemoryRead(
			request: ImageRequest,
			memoryKey: MemoryCache.Key,
			requiredPx: Int
		): ImageRequest {
			val policy = request.memoryCachePolicy
			if (!policy.readEnabled) return request

			val cached = caches.memoryCache[memoryKey]
			if (cached == null) {
				caches.coverResolutions.forget(memoryKey)
				return request
			}

			val tracker = caches.coverResolutions
			if (tracker.canReuse(memoryKey, cached.image.width, cached.image.height, requiredPx)) {
				return request
			}

			return request.newBuilder()
				.memoryCachePolicy(if (policy.writeEnabled) CachePolicy.WRITE_ONLY else CachePolicy.DISABLED)
				.build()
		}
	}

	private inner class LocalCoverInterceptor : Interceptor {
		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val request = chain.request
			if (accountStore.isAvatarCacheKey(accountId, request.diskCacheKey)) return chain.proceed()

			val requiredPx = targetBucketPx(chain.size.width) ?: CoverResolutionTracker.ORIGINAL_PX
			if (isUsableMemoryHit(request, requiredPx)) {
				return chain.proceed()
			}

			val coverId = (request.data as? String)
				?.toUri()
				?.getQueryParameter("id")
				?: request.diskCacheKey
					?.substringAfter("|", missingDelimiterValue = request.diskCacheKey ?: "")
					?.substringBefore("#size=")

			val file = coverId?.let { id ->
				withContext(Dispatchers.IO) { storageManager.getCoverArtFile(id) }
			} ?: return chain.proceed()

			return chain.withRequest(
				request.newBuilder()
					.data(file)
					.diskCachePolicy(CachePolicy.DISABLED)
					.build()
			).proceed()
		}
	}

	private val sizeInterceptor = SizeInterceptor()
	private val localCoverInterceptor = LocalCoverInterceptor()

	private companion object {
		const val IMAGE_REQUESTS_PER_HOST = 4
		const val DEFAULT_CROSSFADE_MS = 200
		val SIZE_PARAM_REGEX = Regex("[?&]size=[0-9]+")
	}

	val coilImageLoader: ImageLoader by lazy { getImageLoader() }
	val staticCoilImageLoader: ImageLoader by lazy { getStaticImageLoader() }

	private fun getImageLoader(): ImageLoader {
		return ImageLoader.Builder(context)
			.components {
				add(networkFetcher)
				add(localCoverInterceptor)
				add(sizeInterceptor)
			}
			.diskCache { caches.diskCache }
			.memoryCache { caches.memoryCache }
			.transitionFactory(OdeaTransitionFactory(DEFAULT_CROSSFADE_MS))
			.build()
	}

	/**
	 * image loader which doesn't animate GIFs
	 *
	 * only used in `BlendBackground.kt` right now
	 */
	override fun close() {
		runCatching { networkClient.close() }
	}

	private fun getStaticImageLoader(): ImageLoader {
		return ImageLoader.Builder(context)
			.serviceLoaderEnabled(false)
			.components {
				add(networkFetcher)
				add(localCoverInterceptor)
				add(sizeInterceptor)
			}
			.diskCache { caches.diskCache }
			.memoryCache { caches.memoryCache }
			.transitionFactory(OdeaTransitionFactory(DEFAULT_CROSSFADE_MS))
			.build()
	}

}
