package com.arac.medyamerkezi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

class RadioWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var playing = false
    private var phase = 0f
    private val path = Path()

    private val density = resources.displayMetrics.density

    private val paintPrimary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.6f * density
        color = 0xFF34D399.toInt()
    }

    private val paintSecondary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.8f * density
        color = 0xAA38BDF8.toInt()
    }

    private val paintGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.4f * density
        color = 0x77A7F3D0.toInt()
    }

    fun setPlaying(isPlaying: Boolean) {
        if (playing == isPlaying) return
        playing = isPlaying
        if (playing) {
            postInvalidateOnAnimation()
        } else {
            invalidate()
        }
    }

    fun setWaveColors(primary: Int, secondary: Int) {
        paintPrimary.color = primary
        paintSecondary.color = secondary
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val midY = h * 0.5f
        val maxAmp = if (playing) h * 0.36f else h * 0.05f

        drawWave(canvas, w, midY, maxAmp * 0.55f, 2.2f, phase * 0.85f + 1.4f, paintGlow)
        drawWave(canvas, w, midY, maxAmp * 0.78f, 2.8f, -phase * 1.1f + 0.6f, paintSecondary)
        drawWave(canvas, w, midY, maxAmp, 3.2f, phase * 1.35f, paintPrimary)

        if (playing) {
            phase += 0.09f
            if (phase > (PI * 200).toFloat()) phase = 0f
            postInvalidateOnAnimation()
        }
    }

    private fun drawWave(
        canvas: Canvas,
        width: Float,
        midY: Float,
        amp: Float,
        cycles: Float,
        shift: Float,
        paint: Paint
    ) {
        path.reset()
        val steps = 64
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = t * width
            val envelope = sin(t * PI).toFloat()
            val y = midY + sin((t * cycles * 2.0 * PI) + shift).toFloat() * amp * envelope
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }

    override fun onDetachedFromWindow() {
        playing = false
        super.onDetachedFromWindow()
    }
}
