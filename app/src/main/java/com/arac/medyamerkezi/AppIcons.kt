package com.arac.medyamerkezi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

object AppIcons {

    fun createIcon(context: Context, appId: String): Drawable {
        val size = (72 * context.resources.displayMetrics.density).toInt().coerceAtLeast(128)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val w = size.toFloat()
        val h = size.toFloat()
        val r = w * 0.24f
        val bgRect = RectF(0f, 0f, w, h)

        when (appId) {
            "youtube" -> {
                drawGradRect(c, bgRect, r, 0xFFFF2A2A.toInt(), 0xFFB90000.toInt())
                p.color = Color.WHITE
                val path = Path().apply {
                    moveTo(w * 0.40f, h * 0.30f); lineTo(w * 0.72f, h * 0.50f); lineTo(w * 0.40f, h * 0.70f); close()
                }
                c.drawPath(path, p)
            }
            "ytmusic" -> {
                drawGradRect(c, bgRect, r, 0xFFFF1E1E.toInt(), 0xFFB91C1C.toInt())
                p.color = Color.WHITE
                p.style = Paint.Style.STROKE
                p.strokeWidth = w * 0.065f
                c.drawCircle(w * 0.50f, h * 0.50f, w * 0.31f, p)
                p.style = Paint.Style.FILL
                val play = Path().apply {
                    moveTo(w * 0.43f, h * 0.36f); lineTo(w * 0.65f, h * 0.50f); lineTo(w * 0.43f, h * 0.64f); close()
                }
                c.drawPath(play, p)
            }
            "ytkids" -> {
                drawGradRect(c, bgRect, r, 0xFFFF3B30.toInt(), 0xFFFF9500.toInt())
                p.color = Color.WHITE
                c.drawRoundRect(RectF(w * 0.16f, h * 0.22f, w * 0.84f, h * 0.72f), w * 0.14f, w * 0.14f, p)
                p.color = 0xFFE11D48.toInt()
                val play = Path().apply {
                    moveTo(w * 0.44f, h * 0.35f); lineTo(w * 0.64f, h * 0.47f); lineTo(w * 0.44f, h * 0.59f); close()
                }
                c.drawPath(play, p)
                drawCenteredText(c, "KIDS", w * 0.5f, h * 0.88f, w * 0.19f, Color.WHITE)
            }
            "tv" -> {
                drawGradRect(c, bgRect, r, 0xFF2563EB.toInt(), 0xFF1E3A8A.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.06f
                c.drawRoundRect(RectF(w * 0.18f, h * 0.24f, w * 0.82f, h * 0.68f), w * 0.10f, w * 0.10f, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(w * 0.36f, h * 0.74f, w * 0.64f, h * 0.80f), w * 0.03f, w * 0.03f, p)
                p.color = 0xFFEF4444.toInt()
                c.drawRoundRect(RectF(w * 0.24f, h * 0.30f, w * 0.46f, h * 0.43f), w * 0.04f, w * 0.04f, p)
                drawCenteredText(c, "HD", w * 0.35f, h * 0.40f, w * 0.11f, Color.WHITE)
            }
            "iptv" -> {
                drawGradRect(c, bgRect, r, 0xFF06B6D4.toInt(), 0xFF4F46E5.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.055f; p.strokeCap = Paint.Cap.ROUND
                c.drawArc(RectF(w * 0.24f, h * 0.14f, w * 0.76f, h * 0.56f), 215f, 110f, false, p)
                c.drawArc(RectF(w * 0.34f, h * 0.24f, w * 0.66f, h * 0.52f), 215f, 110f, false, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(w * 0.16f, h * 0.44f, w * 0.84f, h * 0.80f), w * 0.12f, w * 0.12f, p)
                drawCenteredText(c, "IPTV", w * 0.50f, h * 0.70f, w * 0.24f, 0xFF1E3A8A.toInt())
            }
            "films" -> {
                drawGradRect(c, bgRect, r, 0xFF7C3AED.toInt(), 0xFF4338CA.toInt())
                p.color = Color.WHITE
                c.drawRoundRect(RectF(w * 0.18f, h * 0.36f, w * 0.82f, h * 0.78f), w * 0.08f, w * 0.08f, p)
                c.drawRoundRect(RectF(w * 0.18f, h * 0.22f, w * 0.82f, h * 0.33f), w * 0.05f, w * 0.05f, p)
                p.color = 0xFF7C3AED.toInt()
                val play = Path().apply {
                    moveTo(w * 0.43f, h * 0.46f); lineTo(w * 0.63f, h * 0.57f); lineTo(w * 0.43f, h * 0.68f); close()
                }
                c.drawPath(play, p)
            }
            "series" -> {
                drawGradRect(c, bgRect, r, 0xFFDB2777.toInt(), 0xFF7E22CE.toInt())
                p.color = Color.WHITE
                c.drawRoundRect(RectF(w * 0.18f, h * 0.20f, w * 0.82f, h * 0.80f), w * 0.07f, w * 0.07f, p)
                p.color = 0xFFBE185D.toInt()
                c.drawRoundRect(RectF(w * 0.27f, h * 0.29f, w * 0.73f, h * 0.38f), w * 0.03f, w * 0.03f, p)
                c.drawRoundRect(RectF(w * 0.27f, h * 0.46f, w * 0.73f, h * 0.55f), w * 0.03f, w * 0.03f, p)
                c.drawRoundRect(RectF(w * 0.27f, h * 0.63f, w * 0.73f, h * 0.72f), w * 0.03f, w * 0.03f, p)
            }
            "radio" -> {
                drawGradRect(c, bgRect, r, 0xFF0EA5E9.toInt(), 0xFF0369A1.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.06f
                c.drawLine(w * 0.28f, h * 0.34f, w * 0.68f, h * 0.18f, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(w * 0.18f, h * 0.34f, w * 0.82f, h * 0.78f), w * 0.10f, w * 0.10f, p)
                p.color = 0xFF0284C7.toInt()
                c.drawCircle(w * 0.36f, h * 0.58f, w * 0.10f, p)
                c.drawRoundRect(RectF(w * 0.54f, h * 0.46f, w * 0.74f, h * 0.53f), w * 0.03f, w * 0.03f, p)
                c.drawRoundRect(RectF(w * 0.54f, h * 0.60f, w * 0.74f, h * 0.67f), w * 0.03f, w * 0.03f, p)
            }
            "netflix" -> {
                drawGradRect(c, bgRect, r, 0xFF1F1F1F.toInt(), 0xFF0A0A0A.toInt())
                p.color = 0xFFB91C1C.toInt()
                c.drawRect(w * 0.28f, h * 0.20f, w * 0.41f, h * 0.80f, p)
                c.drawRect(w * 0.59f, h * 0.20f, w * 0.72f, h * 0.80f, p)
                p.color = 0xFFE50914.toInt()
                val diag = Path().apply {
                    moveTo(w * 0.28f, h * 0.20f); lineTo(w * 0.41f, h * 0.20f)
                    lineTo(w * 0.72f, h * 0.80f); lineTo(w * 0.59f, h * 0.80f); close()
                }
                c.drawPath(diag, p)
            }
            "bein" -> {
                drawGradRect(c, bgRect, r, 0xFF7E22CE.toInt(), 0xFF4C1D95.toInt())
                drawCenteredText(c, "beIN", w * 0.5f, h * 0.54f, w * 0.30f, Color.WHITE)
                p.color = 0xFF38BDF8.toInt()
                c.drawRoundRect(RectF(w * 0.28f, h * 0.62f, w * 0.72f, h * 0.66f), w * 0.02f, w * 0.02f, p)
                drawCenteredText(c, "CONNECT", w * 0.5f, h * 0.80f, w * 0.13f, 0xFFE9D5FF.toInt())
            }
            "facebook" -> {
                drawGradRect(c, bgRect, r, 0xFF1877F2.toInt(), 0xFF0E4FA8.toInt())
                drawCenteredText(c, "f", w * 0.54f, h * 0.82f, w * 0.78f, Color.WHITE)
            }
            "instagram" -> {
                drawGradRect(c, bgRect, r, 0xFFF58529.toInt(), 0xFF8134AF.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.07f
                c.drawRoundRect(RectF(w * 0.22f, h * 0.22f, w * 0.78f, h * 0.78f), w * 0.16f, w * 0.16f, p)
                c.drawCircle(w * 0.50f, h * 0.50f, w * 0.14f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(w * 0.67f, h * 0.33f, w * 0.045f, p)
            }
            "tiktok" -> {
                drawGradRect(c, bgRect, r, 0xFF18181B.toInt(), 0xFF050507.toInt())
                drawCenteredText(c, "♪", w * 0.47f, h * 0.69f, w * 0.58f, 0xFF25F4EE.toInt())
                drawCenteredText(c, "♪", w * 0.53f, h * 0.73f, w * 0.58f, 0xFFFE2C55.toInt())
                drawCenteredText(c, "♪", w * 0.50f, h * 0.71f, w * 0.58f, Color.WHITE)
            }
            "mackolik" -> {
                drawGradRect(c, bgRect, r, 0xFF0055A5.toInt(), 0xFF002B5B.toInt())
                p.color = 0xFFFFCC00.toInt()
                c.drawCircle(w * 0.50f, h * 0.34f, w * 0.14f, p)
                drawCenteredText(c, "m", w * 0.50f, h * 0.41f, w * 0.22f, 0xFF002B5B.toInt())
                drawCenteredText(c, "MAÇKOLİK", w * 0.50f, h * 0.76f, w * 0.15f, Color.WHITE)
            }
            "tod" -> {
                drawGradRect(c, bgRect, r, 0xFFFFB800.toInt(), 0xFFFF6A00.toInt())
                drawCenteredText(c, "TOD", w * 0.50f, h * 0.62f, w * 0.36f, 0xFF111827.toInt())
            }
            "disney" -> {
                drawGradRect(c, bgRect, r, 0xFF113CCF.toInt(), 0xFF06154F.toInt())
                p.color = 0xFF38BDF8.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.045f
                c.drawArc(RectF(w * 0.18f, h * 0.16f, w * 0.82f, h * 0.66f), 200f, 140f, false, p)
                p.style = Paint.Style.FILL
                drawCenteredText(c, "Disney+", w * 0.50f, h * 0.64f, w * 0.22f, Color.WHITE)
            }
            "mubi" -> {
                drawGradRect(c, bgRect, r, 0xFF001489.toInt(), 0xFF000B4F.toInt())
                p.color = Color.WHITE
                val rDot = w * 0.065f
                c.drawCircle(w * 0.34f, h * 0.34f, rDot, p)
                c.drawCircle(w * 0.50f, h * 0.34f, rDot, p)
                c.drawCircle(w * 0.34f, h * 0.50f, rDot, p)
                c.drawCircle(w * 0.50f, h * 0.50f, rDot, p)
                c.drawCircle(w * 0.66f, h * 0.42f, rDot, p)
                drawCenteredText(c, "MUBI", w * 0.50f, h * 0.78f, w * 0.19f, Color.WHITE)
            }
            "prime" -> {
                drawGradRect(c, bgRect, r, 0xFF00A8E1.toInt(), 0xFF005B8F.toInt())
                drawCenteredText(c, "prime", w * 0.50f, h * 0.54f, w * 0.26f, Color.WHITE)
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.055f; p.strokeCap = Paint.Cap.ROUND
                c.drawArc(RectF(w * 0.24f, h * 0.48f, w * 0.76f, h * 0.76f), 20f, 140f, false, p)
                p.style = Paint.Style.FILL
            }
            "hbomax", "blutv" -> {
                drawGradRect(c, bgRect, r, 0xFF1D4ED8.toInt(), 0xFF0B0F2E.toInt())
                drawCenteredText(c, "HBO", w * 0.50f, h * 0.48f, w * 0.27f, Color.WHITE)
                p.color = 0xFF38BDF8.toInt()
                c.drawRoundRect(RectF(w * 0.24f, h * 0.54f, w * 0.76f, h * 0.58f), w * 0.02f, w * 0.02f, p)
                drawCenteredText(c, "max", w * 0.50f, h * 0.80f, w * 0.29f, 0xFFE0E7FF.toInt())
            }
            "exxen" -> {
                drawGradRect(c, bgRect, r, 0xFFFFD100.toInt(), 0xFFE5A100.toInt())
                drawCenteredText(c, "EXXEN", w * 0.50f, h * 0.60f, w * 0.23f, 0xFF111111.toInt())
            }
            "puhutv" -> {
                drawGradRect(c, bgRect, r, 0xFF1E293B.toInt(), 0xFF0F172A.toInt())
                drawCenteredText(c, "puhu", w * 0.50f, h * 0.52f, w * 0.26f, 0xFFF43F5E.toInt())
                drawCenteredText(c, "tv", w * 0.50f, h * 0.76f, w * 0.22f, Color.WHITE)
            }
            "gain" -> {
                drawGradRect(c, bgRect, r, 0xFFE11D48.toInt(), 0xFF9F1239.toInt())
                drawCenteredText(c, "GAİN", w * 0.50f, h * 0.62f, w * 0.30f, Color.WHITE)
            }
            "chrome" -> {
                drawGradRect(c, bgRect, r, 0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt())
                val oval = RectF(w * 0.16f, h * 0.16f, w * 0.84f, h * 0.84f)
                p.color = 0xFFEA4335.toInt(); c.drawArc(oval, 210f, 120f, true, p)
                p.color = 0xFFFBBC05.toInt(); c.drawArc(oval, 330f, 120f, true, p)
                p.color = 0xFF34A853.toInt(); c.drawArc(oval, 90f, 120f, true, p)
                p.color = Color.WHITE; c.drawCircle(w * 0.5f, h * 0.5f, w * 0.17f, p)
                p.color = 0xFF4285F4.toInt(); c.drawCircle(w * 0.5f, h * 0.5f, w * 0.13f, p)
            }
            "gallery" -> {
                drawGradRect(c, bgRect, r, 0xFFF59E0B.toInt(), 0xFFDB2777.toInt())
                p.color = 0xFFFFFBEB.toInt()
                c.drawCircle(w * 0.35f, h * 0.34f, w * 0.09f, p)
                val m1 = Path().apply {
                    moveTo(w * 0.14f, h * 0.78f); lineTo(w * 0.42f, h * 0.44f); lineTo(w * 0.64f, h * 0.78f); close()
                }
                c.drawPath(m1, p)
                p.color = 0xFFFDE68A.toInt()
                val m2 = Path().apply {
                    moveTo(w * 0.46f, h * 0.78f); lineTo(w * 0.68f, h * 0.52f); lineTo(w * 0.88f, h * 0.78f); close()
                }
                c.drawPath(m2, p)
            }
            "mirror" -> {
                drawGradRect(c, bgRect, r, 0xFF06B6D4.toInt(), 0xFF3B82F6.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.06f
                c.drawRoundRect(RectF(w * 0.22f, h * 0.20f, w * 0.78f, h * 0.64f), w * 0.08f, w * 0.08f, p)
                p.style = Paint.Style.FILL
                val tri = Path().apply {
                    moveTo(w * 0.50f, h * 0.56f); lineTo(w * 0.34f, h * 0.78f); lineTo(w * 0.66f, h * 0.78f); close()
                }
                c.drawPath(tri, p)
            }
            "kokpit" -> {
                drawGradRect(c, bgRect, r, 0xFF10B981.toInt(), 0xFF047857.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.07f
                c.drawArc(RectF(w * 0.20f, h * 0.22f, w * 0.80f, h * 0.82f), 150f, 240f, false, p)
                p.style = Paint.Style.FILL
                c.drawCircle(w * 0.50f, h * 0.56f, w * 0.08f, p)
                p.strokeWidth = w * 0.06f; p.strokeCap = Paint.Cap.ROUND
                c.drawLine(w * 0.50f, h * 0.56f, w * 0.68f, h * 0.38f, p)
            }
            "exit" -> {
                drawGradRect(c, bgRect, r, 0xFFEF4444.toInt(), 0xFF991B1B.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.08f; p.strokeCap = Paint.Cap.ROUND
                c.drawArc(RectF(w * 0.26f, h * 0.28f, w * 0.74f, h * 0.76f), -50f, 280f, false, p)
                c.drawLine(w * 0.50f, h * 0.18f, w * 0.50f, h * 0.48f, p)
                p.style = Paint.Style.FILL
            }
            else -> { // settings
                drawGradRect(c, bgRect, r, 0xFF64748B.toInt(), 0xFF1E293B.toInt())
                p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.11f
                c.drawCircle(w * 0.50f, h * 0.50f, w * 0.22f, p)
                p.style = Paint.Style.FILL
                for (i in 0 until 8) {
                    c.save(); c.rotate(i * 45f, w * 0.5f, h * 0.5f)
                    c.drawRoundRect(RectF(w * 0.45f, h * 0.16f, w * 0.55f, h * 0.28f), w * 0.03f, w * 0.03f, p)
                    c.restore()
                }
                p.color = 0xFF38BDF8.toInt()
                c.drawCircle(w * 0.50f, h * 0.50f, w * 0.09f, p)
            }
        }
        return BitmapDrawable(context.resources, bmp)
    }

    private fun drawGradRect(c: Canvas, rect: RectF, radius: Float, topColor: Int, bottomColor: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, rect.width(), rect.height(), topColor, bottomColor, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, radius, radius, paint)
    }

    private fun drawCenteredText(c: Canvas, text: String, cx: Float, baselineY: Float, textSizePx: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSizePx
            this.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            this.textAlign = Paint.Align.CENTER
        }
        c.drawText(text, cx, baselineY, paint)
    }
}
