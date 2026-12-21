package com.dot1217.wingtap

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/** 터치 직전에 화면 위에 동그라미와 말풍선 주석을 그려 주는 투명 오버레이 뷰 */
class TouchIndicatorView(context: Context) : View(context) {

    private var cx = 0f
    private var cy = 0f
    private var label = ""
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val density = resources.displayMetrics.density

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7DD3FC")
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7DD3FC")
        style = Paint.Style.FILL
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F20C1424")
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAF1FB")
        textSize = 13f * density
        typeface = Typeface.DEFAULT_BOLD
    }

    fun showAt(x: Float, y: Float, text: String) {
        cx = x
        cy = y
        label = text.replace("\n", " ").trim().take(20)
        visibility = VISIBLE
        animator?.cancel()
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (progress <= 0f) return
        val grow = (progress / 0.35f).coerceAtMost(1f)
        val fade = if (progress < 0.65f) 1f else (1f - (progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val alpha = (fade * 255).toInt()
        val r = (18f + 30f * grow) * density

        ringPaint.alpha = alpha
        canvas.drawCircle(cx, cy, r, ringPaint)
        fillPaint.alpha = (alpha * 0.28f).toInt()
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.alpha = alpha
        canvas.drawCircle(cx, cy, 6f * density, fillPaint)

        if (label.isNotBlank()) {
            val pad = 10f * density
            val tw = textPaint.measureText(label)
            val th = textPaint.textSize
            var left = cx + r + 6f * density
            var top = cy - th - pad
            val screenW = if (width > 0) width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
            if (left + tw + pad * 2 > screenW) left = (screenW - tw - pad * 2 - 6f * density).coerceAtLeast(6f * density)
            if (top < 6f * density) top = cy + r + 6f * density
            bubblePaint.alpha = alpha
            textPaint.alpha = alpha
            canvas.drawRoundRect(left, top, left + tw + pad * 2, top + th + pad * 1.4f, 8f * density, 8f * density, bubblePaint)
            canvas.drawText(label, left + pad, top + th + pad * 0.35f, textPaint)
        }
    }
}
