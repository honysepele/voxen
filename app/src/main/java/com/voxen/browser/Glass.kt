package com.voxen.browser

import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.WindowManager

/** Gaya "kaca" ala iOS: lapisan tembus pandang, tepi terang, latar aurora, blur di Android 12+. */
internal object Glass {
    private fun px(c: Context, v: Int) = v * c.resources.displayMetrics.density

    fun panel(c: Context, night: Boolean, radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if (night) intArrayOf(0x2EFFFFFF, 0x14FFFFFF) else intArrayOf(0xD9FFFFFF.toInt(), 0x99FFFFFF.toInt())
    ).apply {
        cornerRadius = px(c, radius)
        setStroke(px(c, 1).toInt(), if (night) 0x33FFFFFF else 0xF2FFFFFF.toInt())
    }

    fun canBlur(c: Context) = Build.VERSION.SDK_INT >= 31 &&
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled

    /** Latar lembar bawah. Tanpa dukungan blur dibuat lebih pekat agar teks tetap terbaca. */
    fun sheet(c: Context, night: Boolean) = GradientDrawable().apply {
        val a = if (canBlur(c)) 0xC4 else 0xF7
        setColor(if (night) Color.argb(a, 28, 28, 32) else Color.argb(a, 242, 242, 248))
        val r = px(c, 28)
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setStroke(px(c, 1).toInt(), if (night) 0x33FFFFFF else 0xFFFFFFFF.toInt())
    }

    fun blur(d: Dialog) {
        if (Build.VERSION.SDK_INT < 31 || !canBlur(d.context)) return
        val w = d.window ?: return
        w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        w.attributes = w.attributes.apply { blurBehindRadius = px(d.context, 18).toInt() }
        w.setBackgroundBlurRadius(px(d.context, 30).toInt())
    }

    class Aurora(private val night: Boolean) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun blob(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
            p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
        }
        override fun draw(c: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            c.drawColor(if (night) 0xFF0E0E10.toInt() else 0xFFF2F2F7.toInt())
            blob(c, w * 0.95f, h * 0.18f, w * 0.85f, if (night) 0x663A5BFF else 0x5564B5FF)
            blob(c, 0f, h * 0.55f, w * 0.90f, if (night) 0x55A23BFF else 0x44C58CFF)
            blob(c, w * 0.80f, h * 0.92f, w * 0.80f, if (night) 0x4400C2A8 else 0x44FF9FB8)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
