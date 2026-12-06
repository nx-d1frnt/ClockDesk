package com.nxd1frnt.clockdesk2.background

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.nxd1frnt.clockdesk2.utils.Logger
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class BlurTransformation(
    context: Context,
    private val radius: Int = 25,
    private val sampling: Int = 1, // downsampling factor: 1 = original size, 2 = half size, etc.
    private val onBlurStarted: (() -> Unit)? = null // Добавлен callback
) : BitmapTransformation() {

    private val appContext: Context = context.applicationContext

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        // Callback здесь НЕ участвует, чтобы не ломать кэш
        messageDigest.update("BlurTransformation.v2(radius=$radius, sampling=$sampling)".toByteArray(Charsets.UTF_8))
    }

    override fun transform(
        pool: BitmapPool,
        toTransform: Bitmap,
        outWidth: Int,
        outHeight: Int
    ): Bitmap {
        if (radius <= 0) return toTransform

        val width = toTransform.width
        val height = toTransform.height
        // Glide may leave Bitmap models at their original size, and CENTER_INSIDE
        // never upscales small covers. Normalize both to the requested processing
        // size so a blur pixel represents the same fraction of either image.
        val targetWidth = outWidth.takeIf { it > 0 } ?: width
        val targetHeight = outHeight.takeIf { it > 0 } ?: height
        val scale = min(targetWidth.toDouble() / width, targetHeight.toDouble() / height)
        val sample = sampling.coerceAtLeast(1)
        val scaledWidth = (width * scale / sample).roundToInt().coerceAtLeast(1)
        val scaledHeight = (height * scale / sample).roundToInt().coerceAtLeast(1)

        var bitmap = pool.get(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888)
        if (bitmap.isRecycled) {
            bitmap = Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.ARGB_8888)
        }

        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint()
        paint.flags = android.graphics.Paint.FILTER_BITMAP_FLAG
        // Explicit bounds also prevent bitmap density from changing the scale.
        canvas.drawBitmap(toTransform, null, RectF(0f, 0f, scaledWidth.toFloat(), scaledHeight.toFloat()), paint)

        // Уведомляем главный поток о начале ресурсоемкой операции (RenderScript или BoxBlur)
        onBlurStarted?.let { callback ->
            Handler(Looper.getMainLooper()).post {
                callback()
            }
        }

        blurBitmapInPlace(appContext, bitmap, radius)

        return bitmap
    }

    override fun equals(other: Any?): Boolean {
        // Callback НЕ участвует в сравнении
        return other is BlurTransformation &&
                other.radius == radius &&
                other.sampling == sampling
    }

    override fun hashCode(): Int {
        // Callback НЕ участвует в хэше
        return "BlurTransformation($radius,$sampling)".hashCode()
    }

    companion object {
        fun blurBitmapInPlace(context: Context, bitmap: Bitmap, radius: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                try {
                    applyRenderScriptBlur(context, bitmap, radius)
                    Logger.d("BlurTransformation") { "Applied RenderScript blur with radius $radius" }
                    return
                } catch (_: Throwable) {
                }
            }
            applyKotlinBoxBlur(bitmap, radius)
            Logger.d("BlurTransformation") { "Applied Kotlin Box Blur with radius $radius" }
        }

        private fun applyRenderScriptBlur(context: Context, bitmap: Bitmap, radius: Int) {
            var rs: RenderScript? = null
            var input: Allocation? = null
            var output: Allocation? = null
            var script: ScriptIntrinsicBlur? = null

            try {
                rs = RenderScript.create(context)
                input = Allocation.createFromBitmap(rs, bitmap, Allocation.MipmapControl.MIPMAP_NONE, Allocation.USAGE_SCRIPT)
                output = Allocation.createTyped(rs, input.type)
                script = ScriptIntrinsicBlur.create(rs, Element.U8_4(rs))

                script.setRadius(radius.coerceIn(1, 25).toFloat())
                script.setInput(input)
                script.forEach(output)
                output.copyTo(bitmap)
            } finally {
                script?.destroy()
                output?.destroy()
                input?.destroy()
                rs?.destroy()
            }
        }

        // Box Blur algorithm as a fallback for devices where RenderScript is not available (O(W*H) sliding window)
        private fun applyKotlinBoxBlur(bitmap: Bitmap, radius: Int) {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0 || radius <= 0) return

            val currentPixels = IntArray(w * h)
            bitmap.getPixels(currentPixels, 0, w, 0, 0, w, h)

            val passes = 3
            val r = max(1, radius / passes)
            val tempPixels = IntArray(w * h)

            for (pass in 0 until passes) {
                // Horizontal pass
                for (y in 0 until h) {
                    val rowStart = y * w
                    var sumA = 0; var sumR = 0; var sumG = 0; var sumB = 0
                    val initRight = min(w - 1, r)
                    for (i in 0..initRight) {
                        val p = currentPixels[rowStart + i]
                        sumA += (p ushr 24) and 0xFF
                        sumR += (p ushr 16) and 0xFF
                        sumG += (p ushr 8) and 0xFF
                        sumB += p and 0xFF
                    }
                    for (x in 0 until w) {
                        if (x > 0) {
                            val addIdx = x + r
                            if (addIdx < w) {
                                val p = currentPixels[rowStart + addIdx]
                                sumA += (p ushr 24) and 0xFF
                                sumR += (p ushr 16) and 0xFF
                                sumG += (p ushr 8) and 0xFF
                                sumB += p and 0xFF
                            }
                            val remIdx = x - r - 1
                            if (remIdx >= 0) {
                                val p = currentPixels[rowStart + remIdx]
                                sumA -= (p ushr 24) and 0xFF
                                sumR -= (p ushr 16) and 0xFF
                                sumG -= (p ushr 8) and 0xFF
                                sumB -= p and 0xFF
                            }
                        }
                        val left = max(0, x - r)
                        val right = min(w - 1, x + r)
                        val kernelSize = right - left + 1
                        tempPixels[rowStart + x] =
                            ((sumA / kernelSize) shl 24) or
                            ((sumR / kernelSize) shl 16) or
                            ((sumG / kernelSize) shl 8) or
                            (sumB / kernelSize)
                    }
                }

                // Vertical pass
                for (x in 0 until w) {
                    var sumA = 0; var sumR = 0; var sumG = 0; var sumB = 0
                    val initBottom = min(h - 1, r)
                    for (i in 0..initBottom) {
                        val p = tempPixels[i * w + x]
                        sumA += (p ushr 24) and 0xFF
                        sumR += (p ushr 16) and 0xFF
                        sumG += (p ushr 8) and 0xFF
                        sumB += p and 0xFF
                    }
                    for (y in 0 until h) {
                        if (y > 0) {
                            val addIdx = y + r
                            if (addIdx < h) {
                                val p = tempPixels[addIdx * w + x]
                                sumA += (p ushr 24) and 0xFF
                                sumR += (p ushr 16) and 0xFF
                                sumG += (p ushr 8) and 0xFF
                                sumB += p and 0xFF
                            }
                            val remIdx = y - r - 1
                            if (remIdx >= 0) {
                                val p = tempPixels[remIdx * w + x]
                                sumA -= (p ushr 24) and 0xFF
                                sumR -= (p ushr 16) and 0xFF
                                sumG -= (p ushr 8) and 0xFF
                                sumB -= p and 0xFF
                            }
                        }
                        val top = max(0, y - r)
                        val bottom = min(h - 1, y + r)
                        val kernelSize = bottom - top + 1
                        currentPixels[y * w + x] =
                            ((sumA / kernelSize) shl 24) or
                            ((sumR / kernelSize) shl 16) or
                            ((sumG / kernelSize) shl 8) or
                            (sumB / kernelSize)
                    }
                }
            }

            bitmap.setPixels(currentPixels, 0, w, 0, 0, w, h)
        }
    }
}
