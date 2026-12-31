package com.nxd1frnt.clockdesk2.ui.view

import android.animation.ValueAnimator
import android.graphics.Region
import android.os.PowerManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapePaths
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import java.util.Calendar
import java.util.Date

class ClockTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {

    var digitAnimationsEnabled: Boolean = false
        set(value) {
            field = value
            if (!value) stopDigitAnimation()
        }

    var digitAnimation: ClockDigitAnimation = ClockDigitAnimation.SLIDE
        set(value) {
            if (field == value) return
            field = value
            stopDigitAnimation()
        }

    private var previousText: String? = null
    private var outgoingText: String? = null
    private var digitAnimator: ValueAnimator? = null
    private var digitProgress = 1f
    private val powerManager: PowerManager? by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private fun stopDigitAnimation() {
        digitAnimator?.cancel()
        digitAnimator = null
        outgoingText = null
        invalidate()
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        val next = text?.toString().orEmpty()
        val old = previousText
        previousText = next
        if (old == next) return
        stopDigitAnimation()
        val systemAnimations = MotionUtils.areAnimatorsEnabled()
        if (!digitAnimationsEnabled || isAnalogMode || isNumberOverlapMode || isInflateMode ||
            isSplitContainerMode || isOpticalContrastMode || !isShown ||
            powerManager?.isPowerSaveMode == true || !systemAnimations || old == null ||
            old.length != next.length || old.indices.any { old[it] != next[it] &&
                (!old[it].isDigit() || !next[it].isDigit()) }) return
        outgoingText = old
        digitProgress = 0f
        // Start the clock only when the updated text can actually be drawn. Layout or
        // a busy UI thread must not consume the animation before its first frame.
        invalidate()
    }

    private fun startDigitAnimation() {
        digitAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 250L
            // Keep progress within 0..1: it also controls opacity and flip scale.
            interpolator = when (digitAnimation) {
                ClockDigitAnimation.SLIDE -> MotionUtils.EMPHASIZED_DECELERATE
                ClockDigitAnimation.FADE -> MotionUtils.EMPHASIZED
                ClockDigitAnimation.FLIP -> AccelerateDecelerateInterpolator()
            }
            addUpdateListener {
                digitProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        stopDigitAnimation()
        contourBitmap?.recycle()
        contourBitmap = null
        contourPixels = null
        cachedContour = null
        cachedContourKey = null
        super.onDetachedFromWindow()
    }

    @Suppress("DEPRECATION")
    private fun drawAnimatedDigits(canvas: Canvas): Boolean {
        val old = outgoingText ?: return false
        val current = text.toString()
        val textLayout = layout ?: return false
        if (digitProgress >= 1f || old.length != current.length || textLayout.text.toString() != current) return false
        if (digitAnimator == null) startDigitAnimation()
        val changed = current.indices.filter { old[it] != current[it] }
        val xOffset = compoundPaddingLeft.toFloat() - scrollX
        val yOffset = baseline.toFloat() - textLayout.getLineBaseline(0) - scrollY
        val saved = canvas.save()
        for (index in changed) {
            val line = textLayout.getLineForOffset(index)
            val left = xOffset + textLayout.getPrimaryHorizontal(index)
            val right = xOffset + textLayout.getPrimaryHorizontal(index + 1)
            canvas.clipRect(minOf(left, right), yOffset + textLayout.getLineTop(line),
                maxOf(left, right), yOffset + textLayout.getLineBottom(line), Region.Op.DIFFERENCE)
        }
        super.onDraw(canvas)
        canvas.restoreToCount(saved)
        val originalAlpha = paint.alpha
        paint.color = currentTextColor
        for (index in changed) {
            val line = textLayout.getLineForOffset(index)
            val left = xOffset + textLayout.getPrimaryHorizontal(index)
            val right = xOffset + textLayout.getPrimaryHorizontal(index + 1)
            val top = yOffset + textLayout.getLineTop(line)
            val bottom = yOffset + textLayout.getLineBottom(line)
            val distance = bottom - top
            val cell = canvas.save()
            canvas.clipRect(minOf(left, right), top, maxOf(left, right), bottom)
            val base = yOffset + textLayout.getLineBaseline(line)
            when (digitAnimation) {
                ClockDigitAnimation.SLIDE -> {
                    paint.alpha = (originalAlpha * (1f - digitProgress)).toInt()
                    canvas.drawText(old, index, index + 1, left, base - distance * digitProgress, paint)
                    paint.alpha = (originalAlpha * digitProgress).toInt()
                    canvas.drawText(current, index, index + 1, left, base + distance * (1f - digitProgress), paint)
                }
                ClockDigitAnimation.FADE -> {
                    paint.alpha = (originalAlpha * (1f - digitProgress)).toInt()
                    canvas.drawText(old, index, index + 1, left, base, paint)
                    paint.alpha = (originalAlpha * digitProgress).toInt()
                    canvas.drawText(current, index, index + 1, left, base, paint)
                }
                ClockDigitAnimation.FLIP -> {
                    val outgoing = digitProgress < 0.5f
                    val scale = if (outgoing) 1f - digitProgress * 2f else digitProgress * 2f - 1f
                    canvas.scale(1f, scale, (left + right) / 2f, (top + bottom) / 2f)
                    paint.alpha = originalAlpha
                    canvas.drawText(if (outgoing) old else current, index, index + 1, left, base, paint)
                }
            }
            canvas.restoreToCount(cell)
        }
        paint.alpha = originalAlpha
        return true
    }

    var isAnalogMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var isNumberOverlapMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var isInflateMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var isSingleLineGridMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (isNumberOverlapMode || isInflateMode) {
                    requestLayout()
                    invalidate()
                }
            }
        }

    var isTwoLineMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (!isAnalogMode) {
                    requestLayout()
                    invalidate()
                }
            }
        }

    var showBackdrop: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                if (isAnalogMode) {
                    invalidate()
                }
            }
        }

    var isExpressiveAnalogMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var isSplitContainerMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var isOpticalContrastMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    var expressivePaletteOverride: com.nxd1frnt.clockdesk2.utils.UiMonetPalette? = null
        set(value) {
            if (field != value) {
                field = value
                if (isExpressiveAnalogMode || isSplitContainerMode || isOpticalContrastMode) {
                    invalidate()
                }
            }
        }

    var customFontVariationSettings: String? = null
        set(value) {
            if (field != value) {
                field = value
                if (isAnalogMode || isNumberOverlapMode || isInflateMode) {
                    invalidate()
                }
            }
        }

    private val overlapCutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private val inflateOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val inflateTypeface: Typeface? by lazy {
        try {
            ResourcesCompat.getFont(context, R.font.inflate_vf)
        } catch (_: Throwable) {
            null
        }
    }

    private val overlapBounds = Rect()
    private val overlapHsl = FloatArray(3)

    private var calendar: Calendar = Calendar.getInstance()

    private val backdropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val hourHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val minuteHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val secondHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val expressivePath = Path()
    private val splitLeftRect = RectF()
    private val splitRightRect = RectF()
    private val opticalPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setTime(date: Date) {
        calendar.time = date
        if (isAnalogMode || isNumberOverlapMode || isInflateMode || isSplitContainerMode || isOpticalContrastMode) {
            invalidate()
        }
    }

    private fun resolveSpecDimension(desired: Int, measureSpec: Int): Int {
        val size = MeasureSpec.getSize(measureSpec)
        return when (MeasureSpec.getMode(measureSpec)) {
            MeasureSpec.EXACTLY -> size
            MeasureSpec.AT_MOST -> minOf(desired, size)
            else -> desired
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (isAnalogMode) {
            val widthSize = MeasureSpec.getSize(widthMeasureSpec)
            val heightSize = MeasureSpec.getSize(heightMeasureSpec)
            val widthMode = MeasureSpec.getMode(widthMeasureSpec)
            val heightMode = MeasureSpec.getMode(heightMeasureSpec)

            val desiredSize = (textSize * 2.2f).toInt().coerceAtLeast(60)

            val size = when {
                widthMode == MeasureSpec.EXACTLY && heightMode == MeasureSpec.EXACTLY -> {
                    minOf(widthSize, heightSize)
                }
                widthMode == MeasureSpec.EXACTLY -> {
                    minOf(desiredSize, widthSize)
                }
                heightMode == MeasureSpec.EXACTLY -> {
                    minOf(desiredSize, heightSize)
                }
                widthMode == MeasureSpec.AT_MOST && heightMode == MeasureSpec.AT_MOST -> {
                    minOf(desiredSize, minOf(widthSize, heightSize))
                }
                widthMode == MeasureSpec.AT_MOST -> {
                    minOf(desiredSize, widthSize)
                }
                heightMode == MeasureSpec.AT_MOST -> {
                    minOf(desiredSize, heightSize)
                }
                else -> desiredSize
            }

            val finalSize = size.coerceAtLeast(40)
            setMeasuredDimension(finalSize, finalSize)
        } else if (isNumberOverlapMode || isInflateMode) {
            val wFactor = when {
                isSingleLineGridMode && isInflateMode -> 2.85f
                isSingleLineGridMode -> 3.05f
                isInflateMode -> 1.45f
                else -> 1.55f
            }
            val hFactor = when {
                isSingleLineGridMode -> 1.0f
                isInflateMode -> 1.75f
                else -> 1.65f
            }
            val desiredW = (textSize * wFactor + compoundPaddingLeft + compoundPaddingRight).toInt().coerceAtLeast(48)
            val desiredH = (textSize * hFactor + compoundPaddingTop + compoundPaddingBottom).toInt().coerceAtLeast(48)
            val w = resolveSpecDimension(desiredW, widthMeasureSpec).coerceAtLeast(40)
            val h = resolveSpecDimension(desiredH, heightMeasureSpec).coerceAtLeast(40)
            setMeasuredDimension(w, h)
        } else if (isSplitContainerMode) {
            val desiredW = (textSize * 2.7f + compoundPaddingLeft + compoundPaddingRight).toInt().coerceAtLeast(64)
            val desiredH = (textSize * 1.25f + compoundPaddingTop + compoundPaddingBottom).toInt().coerceAtLeast(36)
            val w = resolveSpecDimension(desiredW, widthMeasureSpec).coerceAtLeast(48)
            val h = resolveSpecDimension(desiredH, heightMeasureSpec).coerceAtLeast(32)
            setMeasuredDimension(w, h)
        } else if (isOpticalContrastMode) {
            val (hStr, mStr) = extractHourMinuteStrings()
            val tf = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD
            opticalPaint.typeface = tf
            opticalPaint.textSize = textSize
            opticalPaint.isFakeBoldText = true
            applyOpticalVariation(opticalPaint, "'wght' 900, 'wdth' 115")
            val hw = opticalPaint.measureText(hStr)
            val cw = opticalPaint.measureText(":")
            opticalPaint.isFakeBoldText = false
            applyOpticalVariation(opticalPaint, "'wght' 300, 'wdth' 85")
            val mw = opticalPaint.measureText(mStr)
            val desiredW = (hw + cw + mw + compoundPaddingLeft + compoundPaddingRight + textSize * 0.16f).toInt().coerceAtLeast(48)
            val desiredH = (textSize * 1.15f + compoundPaddingTop + compoundPaddingBottom).toInt().coerceAtLeast(32)
            val w = resolveSpecDimension(desiredW, widthMeasureSpec).coerceAtLeast(40)
            val h = resolveSpecDimension(desiredH, heightMeasureSpec).coerceAtLeast(32)
            setMeasuredDimension(w, h)
        } else if (isTwoLineMode) {
            val rawText = text?.toString() ?: ""
            val parts = rawText.split('\n')
            val line1 = if (parts.isNotEmpty()) parts[0].replace("\u2060", "") else ""
            val line2 = if (parts.size > 1) parts[1].replace("\u2060", "") else ""

            val line1Width = paint.measureText(line1)
            val line2Width = paint.measureText(line2)
            val maxTextWidth = maxOf(line1Width, line2Width)
            val neededWidth = (maxTextWidth + compoundPaddingLeft + compoundPaddingRight + 16).toInt()

            val widthSize = MeasureSpec.getSize(widthMeasureSpec)
            val widthMode = MeasureSpec.getMode(widthMeasureSpec)

            val targetWidth = if (widthMode == MeasureSpec.EXACTLY) {
                maxOf(widthSize, neededWidth)
            } else {
                neededWidth
            }

            val overrideWidthSpec = MeasureSpec.makeMeasureSpec(targetWidth, MeasureSpec.EXACTLY)
            super.onMeasure(overrideWidthSpec, heightMeasureSpec)
            setMeasuredDimension(maxOf(measuredWidth, targetWidth), measuredHeight)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    override fun onSetAlpha(alpha: Int): Boolean {
        if (isAnalogMode || isNumberOverlapMode || isInflateMode || isSplitContainerMode || isOpticalContrastMode) return false
        return super.onSetAlpha(alpha)
    }

    override fun onDraw(canvas: Canvas) {
        if (isNumberOverlapMode) {
            drawNumberOverlap(canvas)
            return
        }
        if (isInflateMode) {
            drawInflate(canvas)
            return
        }
        if (isSplitContainerMode) {
            drawSplitContainer(canvas)
            return
        }
        if (isOpticalContrastMode) {
            drawOpticalContrast(canvas)
            return
        }
        if (!isAnalogMode) {
            if (!drawAnimatedDigits(canvas)) super.onDraw(canvas)
            return
        }
        if (isExpressiveAnalogMode) {
            drawExpressiveAnalog(canvas)
            return
        }

        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0 || height <= 0) return

        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) * 0.95f
        val color = currentTextColor

        // 1. Dark Circular Backdrop Disc (if enabled)
        if (showBackdrop) {
            backdropPaint.color = Color.argb(170, 24, 24, 26)
            canvas.drawCircle(cx, cy, radius * 0.88f, backdropPaint)
        }

        // 2. Extra Bold Large Numbers (12, 3, 6, 9)
        numberPaint.color = color
        numberPaint.alpha = Color.alpha(color)
        numberPaint.typeface = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD
        numberPaint.textSize = radius * 0.44f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val varSettings = resolveFontVariationSettings()
                if (!varSettings.isNullOrEmpty()) {
                    numberPaint.fontVariationSettings = varSettings
                }
            } catch (e: Throwable) {}
        }

        val fontMetrics = numberPaint.fontMetrics
        val textOffset = (fontMetrics.descent + fontMetrics.ascent) / 2f
        val numberRadius = radius * 0.58f

        // Draw 12, 3, 6, 9
        canvas.drawText("12", cx, cy - numberRadius - textOffset, numberPaint)
        canvas.drawText("3", cx + numberRadius, cy - textOffset, numberPaint)
        canvas.drawText("6", cx, cy + numberRadius - textOffset, numberPaint)
        canvas.drawText("9", cx - numberRadius, cy - textOffset, numberPaint)

        // Time calculation
        val hours = calendar.get(Calendar.HOUR)
        val minutes = calendar.get(Calendar.MINUTE)
        val seconds = calendar.get(Calendar.SECOND)

        val hourAngle = (hours % 12 + minutes / 60f) * 30f
        val minuteAngle = (minutes + seconds / 60f) * 6f

        // 3. Hour Hand (Chunky Rounded Pill)
        hourHandPaint.color = color
        hourHandPaint.alpha = (Color.alpha(color) * 0.90f).toInt().coerceIn(0, 255)
        hourHandPaint.strokeWidth = radius * 0.14f
        drawHand(canvas, cx, cy, hourAngle, radius * 0.42f, hourHandPaint)

        // 4. Minute Hand (Sleek Rounded Pill)
        minuteHandPaint.color = color
        minuteHandPaint.alpha = Color.alpha(color)
        minuteHandPaint.strokeWidth = radius * 0.07f
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.72f, minuteHandPaint)

        // 5. Center Pin Dot
        centerDotPaint.color = color
        centerDotPaint.alpha = Color.alpha(color)
        canvas.drawCircle(cx, cy, radius * 0.05f, centerDotPaint)
    }

    private fun extractHourMinuteStrings(): Pair<String, String> {
        val raw = text?.toString().orEmpty().trim()
        val colonIdx = raw.indexOf(':')
        if (colonIdx > 0 && colonIdx < raw.length - 1) {
            val h = raw.substring(0, colonIdx).filter { it.isDigit() }.ifEmpty { "09" }
            val m = raw.substring(colonIdx + 1).takeWhile { it.isDigit() }.ifEmpty { "30" }
            return h to m
        }
        val digits = raw.filter { it.isDigit() }
        if (digits.length >= 4) {
            return digits.substring(0, 2) to digits.substring(2, 4)
        }
        val locale = java.util.Locale.getDefault()
        val h = String.format(locale, "%02d", calendar.get(Calendar.HOUR_OF_DAY))
        val m = String.format(locale, "%02d", calendar.get(Calendar.MINUTE))
        return h to m
    }

    private fun applyOpticalVariation(targetPaint: Paint, settings: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                targetPaint.fontVariationSettings = settings
            } catch (_: Throwable) {}
        }
    }

    private fun drawExpressiveAnalog(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = minOf(cx, cy) * 0.94f
        val palette = expressivePaletteOverride ?: UiMonetThemeManager.getPalette(context)
        // View.alpha is applied by the RenderNode; baking it into onDraw paints makes DisplayLists invisible when recorded at alpha=0.
        val viewAlpha = (Color.alpha(currentTextColor) / 255f).coerceIn(0f, 1f)

        // 1. 12-lobe scalloped M3 Expressive dial backdrop
        ExpressiveShapePaths.buildScallopPath(expressivePath, cx, cy, radius * 0.95f, lobes = 12, depthFraction = 0.08f)
        backdropPaint.color = ColorUtils.setAlphaComponent(palette.surfaceContainerHigh, (viewAlpha * 235).toInt().coerceIn(0, 255))
        canvas.drawPath(expressivePath, backdropPaint)

        // 2. Bold cardinal numerals (12, 3, 6, 9)
        numberPaint.color = ColorUtils.setAlphaComponent(palette.onSurface, (viewAlpha * 255).toInt().coerceIn(0, 255))
        numberPaint.typeface = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD
        numberPaint.textSize = radius * 0.36f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val varSettings = resolveFontVariationSettings()
                if (!varSettings.isNullOrEmpty()) numberPaint.fontVariationSettings = varSettings
            } catch (_: Throwable) {}
        }
        val fm = numberPaint.fontMetrics
        val textOffset = (fm.descent + fm.ascent) / 2f
        val numRadius = radius * 0.60f
        canvas.drawText("12", cx, cy - numRadius - textOffset, numberPaint)
        canvas.drawText("3", cx + numRadius, cy - textOffset, numberPaint)
        canvas.drawText("6", cx, cy + numRadius - textOffset, numberPaint)
        canvas.drawText("9", cx - numRadius, cy - textOffset, numberPaint)

        val hours = calendar.get(Calendar.HOUR)
        val minutes = calendar.get(Calendar.MINUTE)
        val seconds = calendar.get(Calendar.SECOND)
        val hourAngle = (hours % 12 + minutes / 60f) * 30f
        val minuteAngle = (minutes + seconds / 60f) * 6f
        val secondAngle = seconds * 6f

        // 3. Chunky primary hour hand
        hourHandPaint.color = ColorUtils.setAlphaComponent(palette.primary, (viewAlpha * 255).toInt().coerceIn(0, 255))
        hourHandPaint.strokeWidth = radius * 0.14f
        drawHand(canvas, cx, cy, hourAngle, radius * 0.42f, hourHandPaint)

        // 4. Sleek onSurface minute hand
        minuteHandPaint.color = ColorUtils.setAlphaComponent(palette.onSurface, (viewAlpha * 255).toInt().coerceIn(0, 255))
        minuteHandPaint.strokeWidth = radius * 0.075f
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.70f, minuteHandPaint)

        // 5. Expressive tertiary second hand + center pin
        secondHandPaint.color = ColorUtils.setAlphaComponent(palette.tertiary, (viewAlpha * 255).toInt().coerceIn(0, 255))
        secondHandPaint.strokeWidth = (radius * 0.03f).coerceAtLeast(2f)
        drawHand(canvas, cx, cy, secondAngle, radius * 0.76f, secondHandPaint)

        centerDotPaint.color = secondHandPaint.color
        canvas.drawCircle(cx, cy, radius * 0.065f, centerDotPaint)
    }

    private fun drawSplitContainer(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val (hStr, mStr) = extractHourMinuteStrings()
        val palette = expressivePaletteOverride ?: UiMonetThemeManager.getPalette(context)
        // View.alpha is applied by the RenderNode; baking it into onDraw paints makes DisplayLists invisible when recorded at alpha=0.
        val viewAlpha = (Color.alpha(currentTextColor) / 255f).coerceIn(0f, 1f)
        val pad = 4f
        val gap = (w * 0.035f).coerceAtLeast(4f)
        val boxW = ((w - pad * 2f - gap) * 0.5f).coerceAtLeast(16f)
        val boxH = (h - pad * 2f).coerceAtLeast(16f)

        splitLeftRect.set(pad, pad, pad + boxW, pad + boxH)
        splitRightRect.set(pad + boxW + gap, pad, w - pad, pad + boxH)

        // Left: Pill container (primaryContainer)
        backdropPaint.color = ColorUtils.setAlphaComponent(palette.primaryContainer, (viewAlpha * 255).toInt().coerceIn(0, 255))
        canvas.drawRoundRect(splitLeftRect, boxH * 0.5f, boxH * 0.5f, backdropPaint)

        // Right: Squircle container (tertiaryContainer)
        backdropPaint.color = ColorUtils.setAlphaComponent(palette.tertiaryContainer, (viewAlpha * 255).toInt().coerceIn(0, 255))
        val squircleR = boxH * 0.28f
        canvas.drawRoundRect(splitRightRect, squircleR, squircleR, backdropPaint)

        val tf = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD
        numberPaint.typeface = tf
        numberPaint.textAlign = Paint.Align.CENTER
        numberPaint.isFakeBoldText = true
        numberPaint.textSize = (boxH * 0.58f).coerceAtMost(boxW * 0.54f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val varSettings = resolveFontVariationSettings()
                if (!varSettings.isNullOrEmpty()) numberPaint.fontVariationSettings = varSettings
            } catch (_: Throwable) {}
        }
        val fm = numberPaint.fontMetrics
        val textY = splitLeftRect.centerY() - (fm.descent + fm.ascent) * 0.5f

        numberPaint.color = ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (viewAlpha * 255).toInt().coerceIn(0, 255))
        canvas.drawText(hStr, splitLeftRect.centerX(), textY, numberPaint)

        numberPaint.color = ColorUtils.setAlphaComponent(palette.onTertiaryContainer, (viewAlpha * 255).toInt().coerceIn(0, 255))
        canvas.drawText(mStr, splitRightRect.centerX(), textY, numberPaint)
    }

    private fun drawOpticalContrast(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val (hStr, mStr) = extractHourMinuteStrings()
        val palette = expressivePaletteOverride ?: UiMonetThemeManager.getPalette(context)
        // View.alpha is applied by the RenderNode; baking it into onDraw paints makes DisplayLists invisible when recorded at alpha=0.
        val viewAlpha = (Color.alpha(currentTextColor) / 255f).coerceIn(0f, 1f)
        val tf = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD

        opticalPaint.typeface = tf
        opticalPaint.textAlign = Paint.Align.LEFT

        // Fit horizontally if constrained
        opticalPaint.textSize = textSize
        opticalPaint.isFakeBoldText = true
        applyOpticalVariation(opticalPaint, "'wght' 900, 'wdth' 115")
        val hw0 = opticalPaint.measureText(hStr)
        val cw0 = opticalPaint.measureText(":")
        opticalPaint.isFakeBoldText = false
        applyOpticalVariation(opticalPaint, "'wght' 300, 'wdth' 85")
        val mw0 = opticalPaint.measureText(mStr)
        val rawTotal = hw0 + cw0 + mw0
        val availW = (w - compoundPaddingLeft - compoundPaddingRight).coerceAtLeast(16f)
        val drawSize = if (rawTotal > availW && rawTotal > 0f) textSize * (availW / rawTotal) else textSize

        opticalPaint.textSize = drawSize
        opticalPaint.isFakeBoldText = true
        applyOpticalVariation(opticalPaint, "'wght' 900, 'wdth' 115")
        val hw = opticalPaint.measureText(hStr)
        val cw = opticalPaint.measureText(":")

        opticalPaint.isFakeBoldText = false
        applyOpticalVariation(opticalPaint, "'wght' 300, 'wdth' 85")
        val mw = opticalPaint.measureText(mStr)
        val totalW = hw + cw + mw
        val startX = (w - totalW) * 0.5f

        val fm = opticalPaint.fontMetrics
        val baseY = h * 0.5f - (fm.descent + fm.ascent) * 0.5f

        // Heavy hours
        opticalPaint.isFakeBoldText = true
        applyOpticalVariation(opticalPaint, "'wght' 900, 'wdth' 115")
        opticalPaint.color = currentTextColor
        opticalPaint.alpha = (viewAlpha * 255).toInt().coerceIn(0, 255)
        canvas.drawText(hStr, startX, baseY, opticalPaint)

        // Accent colon
        opticalPaint.isFakeBoldText = false
        opticalPaint.color = ColorUtils.setAlphaComponent(palette.primary, (viewAlpha * 235).toInt().coerceIn(0, 255))
        canvas.drawText(":", startX + hw, baseY, opticalPaint)

        // Light narrow minutes
        applyOpticalVariation(opticalPaint, "'wght' 300, 'wdth' 85")
        opticalPaint.color = currentTextColor
        opticalPaint.alpha = (viewAlpha * 215).toInt().coerceIn(0, 255)
        canvas.drawText(mStr, startX + hw + cw, baseY, opticalPaint)
    }

    private fun drawHand(canvas: Canvas, cx: Float, cy: Float, angleDegrees: Float, length: Float, paint: Paint) {
        canvas.save()
        canvas.rotate(angleDegrees, cx, cy)
        canvas.drawLine(cx, cy, cx, cy - length, paint)
        canvas.restore()
    }

    private fun resolveFontVariationSettings(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return customFontVariationSettings ?: try {
            fontVariationSettings
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawNumberOverlap(canvas: Canvas) {
        // View.alpha is applied by the RenderNode; multiplying it in onDraw bakes 0 alpha during entrance animations.
        val primaryColor = currentTextColor
        val (diagonalLight, diagonalAccent) = deriveOverlapColors(primaryColor)

        val layerId = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        drawOverlappedDigitGrid(
            typefaceToUse = paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD,
            variationToUse = resolveFontVariationSettings(),
            stepXRatio = 0.78f,
            stepYRatio = 0.78f,
            strokeWidthRatio = 0.085f,
            strokePaint = overlapCutoutPaint
        ) { i, ch, drawX, drawY ->
            if (i > 0) {
                canvas.drawText(ch, drawX, drawY, overlapCutoutPaint)
            }
            val useLight = if (isSingleLineGridMode) (i % 2 == 0) else (i == 0 || i == 3)
            numberPaint.color = if (useLight) diagonalLight else diagonalAccent
            canvas.drawText(ch, drawX, drawY, numberPaint)
        }
        canvas.restoreToCount(layerId)
    }

    private fun drawInflate(canvas: Canvas) {
        val baseColor = currentTextColor
        val palette = deriveInflatePalette(baseColor)

        // InflateClockView uses OVERLAPPED_WIDTH_RATIO=0.32 (step 0.68) and OVERLAPPED_HEIGHT_RATIO=0.15 (step 0.85),
        // with OUTER_OUTLINE_TEXT stroke drawn behind each digit's fill.
        drawOverlappedDigitGrid(
            typefaceToUse = inflateTypeface ?: paint.typeface ?: typeface ?: Typeface.DEFAULT_BOLD,
            variationToUse = "'wght' 1000",
            stepXRatio = 0.68f,
            stepYRatio = 0.85f,
            strokeWidthRatio = 0.10f,
            strokePaint = inflateOutlinePaint
        ) { i, ch, drawX, drawY ->
            val paletteIdx = when {
                !isSingleLineGridMode -> i
                i == 2 -> 0
                i > 2 -> i - 1
                else -> i
            }
            val (fillColor, outlineColor) = palette[paletteIdx]
            inflateOutlinePaint.color = outlineColor
            canvas.drawText(ch, drawX, drawY, inflateOutlinePaint)
            numberPaint.color = fillColor
            canvas.drawText(ch, drawX, drawY, numberPaint)
        }
    }

    private inline fun drawOverlappedDigitGrid(
        typefaceToUse: Typeface,
        variationToUse: String?,
        stepXRatio: Float,
        stepYRatio: Float,
        strokeWidthRatio: Float,
        strokePaint: Paint,
        drawDigit: (index: Int, ch: String, drawX: Float, drawY: Float) -> Unit
    ) {
        val availW = (width - paddingLeft - paddingRight).toFloat()
        val availH = (height - paddingTop - paddingBottom).toFloat()
        if (availW <= 0f || availH <= 0f) return

        val digits = text?.toString()?.filter { it.isDigit() }?.take(4)?.padStart(4, '0')
            ?: String.format("%02d%02d", calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE))

        numberPaint.typeface = typefaceToUse
        numberPaint.textAlign = Paint.Align.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                numberPaint.fontVariationSettings = if (!variationToUse.isNullOrEmpty()) variationToUse else null
            } catch (_: Throwable) {}
        }

        val refSize = 100f
        numberPaint.textSize = refSize
        numberPaint.getTextBounds("8", 0, 1, overlapBounds)
        val refCharW = overlapBounds.width().coerceAtLeast(1).toFloat()
        val refCharH = overlapBounds.height().coerceAtLeast(1).toFloat()
        val refColonW = if (isSingleLineGridMode) {
            numberPaint.getTextBounds(":", 0, 1, overlapBounds)
            overlapBounds.width().coerceAtLeast((refCharW * 0.25f).toInt()).toFloat()
        } else 0f

        val unitGridW = if (isSingleLineGridMode) {
            refCharW + 2f * refCharW * stepXRatio + (refCharW + refColonW) * stepXRatio + refSize * strokeWidthRatio
        } else {
            refCharW * (1f + stepXRatio) + refSize * strokeWidthRatio
        }
        val unitGridH = if (isSingleLineGridMode) {
            refCharH + refSize * strokeWidthRatio
        } else {
            refCharH * (1f + stepYRatio) + refSize * strokeWidthRatio
        }

        val digitSize = refSize * minOf(availW / unitGridW, availH / unitGridH)
        numberPaint.textSize = digitSize
        strokePaint.typeface = numberPaint.typeface
        strokePaint.textAlign = Paint.Align.LEFT
        strokePaint.textSize = digitSize
        strokePaint.strokeWidth = digitSize * strokeWidthRatio
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                strokePaint.fontVariationSettings = numberPaint.fontVariationSettings
            } catch (_: Throwable) {}
        }

        numberPaint.getTextBounds("8", 0, 1, overlapBounds)
        val cellW = overlapBounds.width().toFloat()
        val stepX = cellW * stepXRatio
        val stepY = overlapBounds.height().toFloat() * stepYRatio
        val gridCenterX = paddingLeft + availW / 2f
        val gridCenterY = paddingTop + availH / 2f

        if (isSingleLineGridMode) {
            numberPaint.getTextBounds(":", 0, 1, overlapBounds)
            val colonW = overlapBounds.width().coerceAtLeast((cellW * 0.25f).toInt()).toFloat()
            val colonStep = (cellW + colonW) * 0.5f * stepXRatio
            val items = arrayOf(
                digits.substring(0, 1),
                digits.substring(1, 2),
                ":",
                digits.substring(2, 3),
                digits.substring(3, 4)
            )
            val totalSpan = 2f * stepX + 2f * colonStep
            var cx = gridCenterX - totalSpan / 2f
            for (i in items.indices) {
                val ch = items[i]
                numberPaint.getTextBounds(ch, 0, 1, overlapBounds)
                val drawX = cx - (overlapBounds.left + overlapBounds.right) / 2f
                val drawY = gridCenterY - (overlapBounds.top + overlapBounds.bottom) / 2f
                drawDigit(i, ch, drawX, drawY)
                cx += if (i == 1 || i == 2) colonStep else stepX
            }
        } else {
            for (i in 0 until 4) {
                val col = i % 2
                val row = i / 2
                val cellCx = gridCenterX + (col - 0.5f) * stepX
                val cellCy = gridCenterY + (row - 0.5f) * stepY
                val ch = digits.substring(i, i + 1)
                numberPaint.getTextBounds(ch, 0, 1, overlapBounds)
                val drawX = cellCx - (overlapBounds.left + overlapBounds.right) / 2f
                val drawY = cellCy - (overlapBounds.top + overlapBounds.bottom) / 2f
                drawDigit(i, ch, drawX, drawY)
            }
        }
        numberPaint.textAlign = Paint.Align.CENTER
    }

    private fun deriveInflatePalette(baseColor: Int): Array<Pair<Int, Int>> {
        val alphaInt = Color.alpha(baseColor)
        ColorUtils.colorToHSL(baseColor, overlapHsl)
        val hue = overlapHsl[0]
        val sat = overlapHsl[1]

        fun tone(hueShift: Float, s: Float, l: Float): Int {
            if (sat <= 0.08f) {
                val g = (l * 255f).toInt().coerceIn(0, 255)
                return Color.argb(alphaInt, g, g, g)
            }
            val tmp = floatArrayOf((hue + hueShift + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
            return ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(tmp), alphaInt)
        }

        // Matches DIGITAL_CLOCK_INFLATE.json's alternating deep/light fill & outline contrast.
        return arrayOf(
            tone(0f, maxOf(sat, 0.55f), 0.48f) to tone(15f, maxOf(sat * 0.6f, 0.35f), 0.90f),
            tone(0f, maxOf(sat * 0.7f, 0.45f), 0.90f) to tone(0f, maxOf(sat, 0.55f), 0.36f),
            tone(45f, maxOf(sat * 0.85f, 0.55f), 0.82f) to tone(0f, maxOf(sat, 0.55f), 0.28f),
            tone(18f, maxOf(sat * 0.65f, 0.40f), 0.54f) to tone(0f, maxOf(sat * 0.5f, 0.30f), 0.94f)
        )
    }

    private fun deriveOverlapColors(baseColor: Int): Pair<Int, Int> {
        val alphaInt = Color.alpha(baseColor)
        ColorUtils.colorToHSL(baseColor, overlapHsl)
        val sat = overlapHsl[1]
        val light = overlapHsl[2]

        if (sat <= 0.08f) {
            // Achromatic (white/gray/black): keep same neutral tone with subtle tonal contrast.
            val contrast = if (light > 0.5f) {
                ColorUtils.setAlphaComponent(baseColor, (alphaInt * 0.72f).toInt().coerceIn(0, 255))
            } else {
                ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseColor, Color.WHITE, 0.35f), alphaInt)
            }
            return baseColor to contrast
        }

        // Chromatic: match Pixel NumberOverlap's same-hue contrast (near-white tint vs richer pastel accent).
        val lightTint = if (light > 0.88f) {
            baseColor
        } else {
            ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseColor, Color.WHITE, 0.72f), alphaInt)
        }
        val accent = if (light > 0.88f) {
            overlapHsl[1] = sat.coerceAtLeast(0.55f)
            overlapHsl[2] = 0.78f
            ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(overlapHsl), alphaInt)
        } else {
            baseColor
        }
        return lightTint to accent
    }

    private val weatherGlyphRect = Rect()

    /**
     * Populates [outRect] with tight visual bounds (in local view coordinates) of the clock's
     * top surface for weather interactions, and returns the corner radius in px (or -1f if invalid).
     */
    fun getWeatherTopSurfaceBounds(outRect: RectF): Float {
        if (width <= 0 || height <= 0 || !isShown) return -1f

        if (isAnalogMode) {
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy) * 0.95f * 0.88f
            outRect.set(cx - r, cy - r, cx + r, cy + r)
            return r
        }

        if (isNumberOverlapMode || isInflateMode) {
            outRect.set(
                paddingLeft.toFloat(),
                height * 0.08f,
                (width - paddingRight).toFloat(),
                height * 0.92f
            )
            return 0f
        }

        val textLayout = layout
        val currentText = text
        if (textLayout != null && !currentText.isNullOrEmpty() && textLayout.lineCount > 0) {
            val start = textLayout.getLineStart(0).coerceIn(0, currentText.length)
            val end = textLayout.getLineEnd(0).coerceIn(start, currentText.length)
            val line0 = currentText.substring(start, end).trim()
            if (line0.isNotEmpty()) {
                paint.getTextBounds(line0, 0, line0.length, weatherGlyphRect)
                val top = (totalPaddingTop + textLayout.getLineBaseline(0) + weatherGlyphRect.top)
                    .toFloat()
                    .coerceIn(0f, height.toFloat())
                val left = (totalPaddingLeft + textLayout.getLineLeft(0))
                    .coerceIn(0f, width.toFloat())
                val right = (totalPaddingLeft + textLayout.getLineRight(0))
                    .coerceIn(left, width.toFloat())
                val bottom = (totalPaddingTop + textLayout.getLineBaseline(textLayout.lineCount - 1) + weatherGlyphRect.bottom)
                    .toFloat()
                    .coerceIn(top, height.toFloat())
                if (right > left && bottom > top) {
                    outRect.set(left, top, right, bottom)
                    return 0f
                }
            }
        }

        outRect.set(
            paddingLeft.toFloat(),
            paddingTop.toFloat(),
            (width - paddingRight).toFloat(),
            (height - paddingBottom).toFloat()
        )
        return 0f
    }

    class TopContourProfile(
        val widthPx: Float,
        val topY: FloatArray
    )

    private var cachedContour: TopContourProfile? = null
    private var cachedContourKey: String? = null
    private var isSamplingContour = false
    private var contourBitmap: Bitmap? = null
    private var contourPixels: IntArray? = null

    /**
     * Samples the top-most visible glyph/dial contour in local view coordinates by rendering
     * into a small cached downscaled bitmap whenever text, size, or style changes.
     */
    fun getWeatherTopContour(): TopContourProfile? {
        if (width <= 0 || height <= 0 || !isShown || isSamplingContour) return null
        if (digitAnimator?.isRunning == true && cachedContour != null) return cachedContour

        val key = "${text}|$width|$height|$textSize|$isAnalogMode|$isExpressiveAnalogMode|$isNumberOverlapMode|$isInflateMode|$isSplitContainerMode|$isOpticalContrastMode|${typeface?.hashCode()}|$showBackdrop"
        if (key == cachedContourKey && cachedContour != null) return cachedContour

        val bw = (width * 0.25f).toInt().coerceIn(32, 140)
        val bh = (height * 0.25f).toInt().coerceIn(32, 140)

        var bmp = contourBitmap
        if (bmp == null || bmp.width != bw || bmp.height != bh || bmp.isRecycled) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            contourBitmap = bmp
        } else {
            bmp.eraseColor(Color.TRANSPARENT)
        }

        isSamplingContour = true
        try {
            val c = Canvas(bmp)
            c.scale(bw / width.toFloat(), bh / height.toFloat())
            // Call onDraw directly so edit-mode background/outline drawables are not sampled as glyphs
            onDraw(c)
        } finally {
            isSamplingContour = false
        }

        val needed = bw * bh
        var pixels = contourPixels
        if (pixels == null || pixels.size != needed) {
            pixels = IntArray(needed)
            contourPixels = pixels
        }
        bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)

        val rawY = FloatArray(bw)
        val scaleY = height.toFloat() / bh
        for (x in 0 until bw) {
            var found = Float.NaN
            for (y in 0 until bh) {
                val alpha = (pixels[y * bw + x] ushr 24) and 0xFF
                if (alpha >= 20) {
                    found = y * scaleY
                    break
                }
            }
            rawY[x] = found
        }

        val jumpLimit = height * 0.12f
        val smoothed = FloatArray(bw)
        for (x in 0 until bw) {
            val cur = rawY[x]
            if (cur.isNaN()) {
                smoothed[x] = Float.NaN
                continue
            }
            val left = if (x > 0) rawY[x - 1] else Float.NaN
            val right = if (x + 1 < bw) rawY[x + 1] else Float.NaN
            if (!left.isNaN() && !right.isNaN() &&
                kotlin.math.abs(left - cur) <= jumpLimit &&
                kotlin.math.abs(right - cur) <= jumpLimit
            ) {
                smoothed[x] = (left + cur * 2f + right) * 0.25f
            } else {
                smoothed[x] = cur
            }
        }

        val profile = TopContourProfile(width.toFloat(), smoothed)
        cachedContour = profile
        cachedContourKey = key
        return profile
    }
}
