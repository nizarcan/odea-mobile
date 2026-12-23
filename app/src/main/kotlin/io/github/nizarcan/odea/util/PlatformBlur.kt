/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:Suppress("DEPRECATION")

package io.github.nizarcan.odea.util

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import coil3.request.ImageRequest
import coil3.request.allowHardware

private class ReusableRenderScriptBlur(context: Context) {
	private val renderScript: RenderScript = RenderScript.create(context.applicationContext)
	private val script: ScriptIntrinsicBlur =
		ScriptIntrinsicBlur.create(renderScript, Element.U8_4(renderScript))
	private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

	private var srcBitmap: Bitmap? = null
	private var srcCanvas: Canvas? = null
	private var srcComposeCanvas: androidx.compose.ui.graphics.Canvas? = null
	private var dstBitmap: Bitmap? = null
	private var inAlloc: Allocation? = null
	private var outAlloc: Allocation? = null
	private var cachedW = 0
	private var cachedH = 0
	private var cachedScaledW = 0
	private var cachedScaledH = 0
	private val srcRect = Rect()
	private val dstRect = Rect()

	fun ensureBuffers(width: Int, height: Int, scale: Float): Pair<androidx.compose.ui.graphics.Canvas, Bitmap>? {
		if (width <= 0 || height <= 0) return null
		val clampedScale = scale.coerceIn(0.05f, 1.0f)
		val scaledW = (width * clampedScale).toInt().coerceAtLeast(1)
		val scaledH = (height * clampedScale).toInt().coerceAtLeast(1)

		if (width != cachedW || height != cachedH || scaledW != cachedScaledW || scaledH != cachedScaledH) {
			releaseBuffers()
			val src = createBitmap(scaledW, scaledH)
			val dst = createBitmap(scaledW, scaledH)
			srcBitmap = src
			srcCanvas = Canvas(src).apply { scale(scaledW.toFloat() / width, scaledH.toFloat() / height) }
			srcComposeCanvas = androidx.compose.ui.graphics.Canvas(srcCanvas!!)
			dstBitmap = dst
			inAlloc = Allocation.createFromBitmap(
				renderScript,
				src,
				Allocation.MipmapControl.MIPMAP_NONE,
				Allocation.USAGE_GRAPHICS_TEXTURE
			)
			outAlloc = Allocation.createFromBitmap(renderScript, dst)
			cachedW = width
			cachedH = height
			cachedScaledW = scaledW
			cachedScaledH = scaledH
			srcRect.set(0, 0, scaledW, scaledH)
			dstRect.set(0, 0, width, height)
		} else {
			srcBitmap?.eraseColor(android.graphics.Color.TRANSPARENT)
		}

		return srcComposeCanvas!! to dstBitmap!!
	}

	fun blurAndDraw(targetCanvas: Canvas, radius: Float) {
		val src = srcBitmap ?: return
		val dst = dstBitmap ?: return
		val input = inAlloc ?: return
		val output = outAlloc ?: return

		input.copyFrom(src)
		script.setRadius(radius.coerceIn(1f, 25f))
		script.setInput(input)
		script.forEach(output)
		output.copyTo(dst)

		targetCanvas.drawBitmap(dst, srcRect, dstRect, paint)
	}

	private fun releaseBuffers() {
		inAlloc?.destroy()
		inAlloc = null
		outAlloc?.destroy()
		outAlloc = null
		srcBitmap?.recycle()
		srcBitmap = null
		dstBitmap?.recycle()
		dstBitmap = null
		srcCanvas = null
		srcComposeCanvas = null
	}

	fun destroy() {
		releaseBuffers()
		script.destroy()
		renderScript.destroy()
	}
}

@SuppressLint("UnnecessaryComposedModifier")
fun Modifier.backwardsCompatibleBlur(radius: Dp): Modifier {
	if (PlatformSupport.SUPPORTS_COMPOSE_BLUR) {
		return this.then(Modifier.blur(radius))
	}

	return this.composed {
		val context = LocalContext.current
		val blurHelper = remember(context) { ReusableRenderScriptBlur(context) }

		DisposableEffect(blurHelper) {
			onDispose { blurHelper.destroy() }
		}

		this.drawWithContent {
			val originalWidth = this.drawContext.size.width.toInt()
			val originalHeight = this.drawContext.size.height.toInt()
			val buffers = blurHelper.ensureBuffers(originalWidth, originalHeight, 0.3f)
				?: return@drawWithContent

			val offscreenCanvas = buffers.first
			drawIntoCanvas {
				val originalCanvas = drawContext.canvas
				drawContext.canvas = offscreenCanvas
				drawContent()
				drawContext.canvas = originalCanvas
			}

			drawIntoCanvas { canvas ->
				blurHelper.blurAndDraw(canvas.nativeCanvas, radius.value)
			}
		}
	}
}

@Suppress("DEPRECATION")
fun blurBitmapWithRenderShit(
	context: Context,
	input: Bitmap,
	output: Bitmap,
	radius: Float,
	scale: Float
): Bitmap {
	val clampedScale = scale.coerceIn(0.05f, 1.0f)

	val targetWidth = (input.width * clampedScale).toInt().coerceAtLeast(1)
	val targetHeight = (input.height * clampedScale).toInt().coerceAtLeast(1)

	val scaledInput = input.scale(targetWidth, targetHeight)
	val scaledOutput = createBitmap(targetWidth, targetHeight)

	val renderShit = RenderScript.create(context)
	val inAlloc = Allocation.createFromBitmap(
		renderShit,
		scaledInput,
		Allocation.MipmapControl.MIPMAP_NONE,
		Allocation.USAGE_GRAPHICS_TEXTURE
	)
	val outAlloc = Allocation.createFromBitmap(renderShit, scaledOutput)
	val script = ScriptIntrinsicBlur.create(renderShit, Element.U8_4(renderShit))

	try {
		script.setRadius(radius.coerceIn(1f, 25f))
		script.setInput(inAlloc)
		script.forEach(outAlloc)
		outAlloc.copyTo(scaledOutput)
	} finally {
		script.destroy()
		inAlloc.destroy()
		outAlloc.destroy()
		renderShit.destroy()
	}

	val canvas = Canvas(output)
	val paint = Paint(Paint.FILTER_BITMAP_FLAG)
	canvas.drawBitmap(
		scaledOutput, null, Rect(
			0, 0, output.width, output.height
		), paint
	)

	if (scaledInput != input) scaledInput.recycle()
	scaledOutput.recycle()
	return output
}

/*
 * if we're running android < 12, this basically fixes the issue where
 * blend rotation doesn't update in real time (it only did if you interacted with the now playing screen)
 */
@Composable
fun PlatformLayerComposable(
	modifier: Modifier,
	content: @Composable (() -> Unit)
) {
	if (PlatformSupport.SUPPORTS_COMPOSE_BLUR) {
		Box(modifier = modifier) {
			content()
		}
		return
	}

	AndroidView(
		factory = { context ->
			ComposeView(context).apply {
				setContent(content)
			}
		},
		modifier = modifier,
	)
}

/*
 * if you don't disable this on the coil builder for the blend background,
 * you'll always be greeted with this error on android 7 > x < 12:
 *  "Software rendering doesn't support hardware bitmaps"
 * ...how many people are on the island again, beatoriche?
 */
fun ImageRequest.Builder.disableHardwareIfCucked(): ImageRequest.Builder {
	return this.allowHardware(!PlatformSupport.IS_BITMAP_HARDWARE_RENDERING_BROKEN)
}
