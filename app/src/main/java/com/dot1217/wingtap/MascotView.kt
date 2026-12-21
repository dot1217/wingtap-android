package com.dot1217.wingtap

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * v2.0 마스코트 캐릭터 뷰.
 * PC 버전과 같은 자모 획(ㅊ·ㅇ·ㄱ·ㄴ·ㅎ·ㅋ)을 Canvas 벡터로 그리고, 상태(대기·듣는중·일하는중·완료·오류)에 따라
 * 표정·움직임·반짝이가 바뀐다. 어느 크기에서도 또렷하도록 벡터로만 그린다.
 */
class MascotView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Stroke(
        val kind: String,
        val pts: List<Pair<Float, Float>> = emptyList(),
        val ring: Triple<Float, Float, Float>? = null,
        val w: Float = 24f
    )

    private val glyphStrokes: Map<String, List<Stroke>> = mapOf(
        "ㅊ" to listOf(
            Stroke("line", listOf(100f to 28f, 100f to 48f), w = 24f),
            Stroke("line", listOf(48f to 62f, 152f to 62f), w = 26f),
            Stroke("line", listOf(100f to 62f, 24f to 158f), w = 26f),
            Stroke("line", listOf(100f to 62f, 176f to 158f), w = 26f)
        ),
        "ㅇ" to listOf(Stroke("ring", ring = Triple(100f, 100f, 52f), w = 44f)),
        "ㄱ" to listOf(Stroke("line", listOf(44f to 46f, 154f to 46f, 154f to 154f), w = 28f)),
        "ㄴ" to listOf(Stroke("line", listOf(46f to 46f, 46f to 154f, 156f to 154f), w = 28f)),
        "ㅎ" to listOf(
            Stroke("line", listOf(100f to 26f, 100f to 42f), w = 22f),
            Stroke("line", listOf(70f to 54f, 130f to 54f), w = 22f),
            Stroke("ring", ring = Triple(100f, 120f, 31f), w = 26f)
        ),
        "ㅋ" to listOf(
            Stroke("line", listOf(44f to 44f, 154f to 44f, 154f to 154f), w = 26f),
            Stroke("line", listOf(102f to 104f, 154f to 104f), w = 24f)
        )
    )

    private val glyphSpots: Map<String, List<Triple<Float, Float, Float>>> = mapOf(
        "ㅇ" to listOf(Triple(60f, 44f, 8f), Triple(78f, 32f, 4f)),
        "ㄱ" to listOf(Triple(56f, 30f, 5f), Triple(72f, 26f, 3f)),
        "ㄴ" to listOf(Triple(30f, 50f, 5f), Triple(30f, 70f, 3f)),
        "ㅎ" to listOf(Triple(72f, 104f, 5f), Triple(62f, 90f, 3f)),
        "ㅋ" to listOf(Triple(56f, 30f, 5f), Triple(72f, 26f, 3f)),
        "ㅊ" to listOf(Triple(58f, 48f, 5f), Triple(46f, 62f, 3f))
    )

    private var character: WingCharacter = Characters.FALLBACK
    private var state: MascotBus.State = MascotBus.State.IDLE

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val rect = RectF()

    private val handler = Handler(Looper.getMainLooper())
    private var attached = false
    private var blinkUntil = 0.0
    private var nextBlink = 0.0
    private val frame = object : Runnable {
        override fun run() {
            if (!attached) return
            invalidate()
            handler.postDelayed(this, 70)
        }
    }

    fun setCharacter(ch: WingCharacter) {
        character = ch
        invalidate()
    }

    fun setState(s: MascotBus.State) {
        if (state != s) {
            state = s
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        handler.postDelayed(frame, 70)
    }

    override fun onDetachedFromWindow() {
        attached = false
        handler.removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val now = System.currentTimeMillis() / 1000.0
        if (now >= nextBlink) {
            blinkUntil = now + 0.13
            nextBlink = now + 2.6 + Math.random() * 2.6
        }
        val body = min(width, height).toFloat() * 0.80f
        val cx = width / 2f
        val cy = height / 2f + body * 0.02f
        val k = body / 200f

        val (bob, dx) = motion(now, body)
        val bx = cx - body / 2f + dx
        val by = cy - body / 2f + bob + (if (state == MascotBus.State.ERROR) 4f * k else 0f)

        val col = character.colorInt
        val deep = character.deepInt
        val light = character.lightInt
        val hi = Characters.mix(light, col, 0.30f)

        // 바닥 그림자
        fillPaint.color = Color.argb(70, 5, 11, 22)
        canvas.drawOval(cx - body * 0.30f, by + body * 0.86f, cx + body * 0.30f, by + body * 0.96f, fillPaint)

        val strokes = glyphStrokes[character.glyph]
        if (strokes != null) {
            // 진한 외곽선 → 본색
            for (pass in 0..1) {
                val delta = if (pass == 0) 14f else 0f
                val paintColor = if (pass == 0) deep else col
                for (s in strokes) {
                    val w = (s.w + delta) * k
                    if (s.kind == "line") {
                        strokePaint.color = paintColor
                        strokePaint.strokeWidth = w
                        path.reset()
                        s.pts.forEachIndexed { i, p ->
                            val x = bx + p.first * k
                            val y = by + p.second * k
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, strokePaint)
                    } else {
                        val r = s.ring ?: continue
                        strokePaint.color = paintColor
                        strokePaint.strokeWidth = w
                        canvas.drawCircle(bx + r.first * k, by + r.second * k, r.third * k, strokePaint)
                    }
                }
            }
            // 하이라이트
            for (s in strokes) {
                if (s.kind == "line") {
                    strokePaint.color = hi
                    strokePaint.strokeWidth = (s.w * 0.22f * k).coerceAtLeast(1f)
                    val off = -s.w * 0.22f
                    path.reset()
                    s.pts.forEachIndexed { i, p ->
                        val x = bx + (p.first + off * 0.6f) * k
                        val y = by + (p.second + off) * k
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, strokePaint)
                } else {
                    val r = s.ring ?: continue
                    strokePaint.color = hi
                    strokePaint.strokeWidth = (s.w * 0.26f * k).coerceAtLeast(1f)
                    val rr = (r.third - s.w * 0.24f) * k
                    val ox = bx + r.first * k
                    val oy = by + r.second * k
                    rect.set(ox - rr, oy - rr, ox + rr, oy + rr)
                    canvas.drawArc(rect, 105f, -62f, false, strokePaint)
                }
            }
            // 반짝이 점
            fillPaint.color = Color.WHITE
            for (spot in glyphSpots[character.glyph].orEmpty()) {
                canvas.drawCircle(bx + spot.first * k, by + spot.second * k, spot.third * k, fillPaint)
            }
        } else {
            // 획 정보가 없는 글자는 둥근 사각 몸통 + 글자로 대신한다
            rect.set(bx + 8 * k, by + 8 * k, bx + 192 * k, by + 192 * k)
            fillPaint.color = col
            canvas.drawRoundRect(rect, 30 * k, 30 * k, fillPaint)
            strokePaint.color = deep
            strokePaint.strokeWidth = 4 * k
            canvas.drawRoundRect(rect, 30 * k, 30 * k, strokePaint)
            textPaint.color = Color.WHITE
            textPaint.textSize = 92 * k
            canvas.drawText(character.glyph, bx + 100 * k, by + 128 * k, textPaint)
        }

        drawFacePlate(canvas, bx, by, body, light)
        drawFace(canvas, bx, by, body, now)
        drawExtras(canvas, cx, cy, body, col, now)
    }

    private fun motion(now: Double, body: Float): Pair<Float, Float> {
        val tau = Math.PI * 2
        return when (state) {
            MascotBus.State.LISTENING -> Pair(
                (sin(now * tau / 1.8) * body * 0.030).toFloat(),
                (sin(now * tau / 2.6) * body * 0.016).toFloat()
            )
            MascotBus.State.WORKING -> Pair((-abs(sin(now * tau / 0.95)) * body * 0.040).toFloat(), 0f)
            MascotBus.State.DONE -> Pair((sin(now * tau / 1.25) * body * 0.040).toFloat(), 0f)
            MascotBus.State.ERROR -> Pair(0f, 0f)
            else -> Pair((sin(now * tau / 3.6) * body * 0.024).toFloat(), 0f)
        }
    }

    private fun drawFacePlate(canvas: Canvas, bx: Float, by: Float, body: Float, light: Int) {
        val face = character.face
        val el = face.eyeL; val er = face.eyeR; val mo = face.mouth
        val rad = face.eyeRad * body
        var fx = bx + (el[0] + er[0]) / 2f * body
        val ey = by + (el[1] + er[1]) / 2f * body
        val my = by + mo[1] * body
        val fcy = (ey + my) / 2f
        var rx = abs(er[0] - el[0]) / 2f * body + rad * 1.45f
        var ry = abs(my - ey) / 2f + rad * 1.75f

        val strokes = glyphStrokes[character.glyph].orEmpty()
        val rings = strokes.filter { it.kind == "ring" }
        if (rings.isNotEmpty()) {
            val ring = rings.last().ring
            if (ring != null) {
                val k = body / 200f
                val rcx = bx + ring.first * k
                val rcy = by + ring.second * k
                val rHole = maxOf(4f, (ring.third - strokes.last().w / 2f - 1.5f) * k)
                val off = abs(fcy - rcy)
                val avail = maxOf(2f, rHole - off - 1f)
                val f = minOf(1f, avail / maxOf(ry, 1f), (rHole * 0.95f) / maxOf(rx, 1f))
                rx *= f; ry *= f
                fx = rcx
            }
        }
        // light 색이 너무 밝으면 얼굴 받침이 배경처럼 보일 수 있어 "light"를 그대로 쓴다
        fillPaint.color = light
        canvas.drawOval(fx - rx, fcy - ry, fx + rx, fcy + ry, fillPaint)
    }

    private fun drawFace(canvas: Canvas, bx: Float, by: Float, body: Float, now: Double) {
        val face = character.face
        val rad = face.eyeRad * body
        val ex1 = bx + face.eyeL[0] * body
        val ey1 = by + face.eyeL[1] * body
        val ex2 = bx + face.eyeR[0] * body
        val ey2 = by + face.eyeR[1] * body
        val mx = bx + face.mouth[0] * body
        val my = by + face.mouth[1] * body
        val ink = Color.parseColor("#1B2740")
        val blink = now < blinkUntil && state != MascotBus.State.ERROR
        val lineW = (body * 0.028f).coerceAtLeast(2f)

        when (state) {
            MascotBus.State.DONE -> {
                strokePaint.color = ink
                strokePaint.strokeWidth = lineW
                for ((ex, ey) in listOf(ex1 to ey1, ex2 to ey2)) {
                    rect.set(ex - rad * 1.15f, ey - rad * 1.05f, ex + rad * 1.15f, ey + rad * 1.25f)
                    canvas.drawArc(rect, 200f, 140f, false, strokePaint)
                }
            }
            MascotBus.State.ERROR -> {
                strokePaint.color = ink
                strokePaint.strokeWidth = lineW
                for ((ex, ey) in listOf(ex1 to ey1, ex2 to ey2)) {
                    rect.set(ex - rad, ey - rad * 0.8f, ex + rad, ey + rad * 1.1f)
                    canvas.drawArc(rect, 20f, 140f, false, strokePaint)
                }
            }
            MascotBus.State.WORKING -> {
                strokePaint.color = ink
                strokePaint.strokeWidth = lineW
                for ((ex, ey) in listOf(ex1 to ey1, ex2 to ey2)) {
                    canvas.drawLine(ex - rad * 0.9f, ey + rad * 0.15f, ex + rad * 0.9f, ey - rad * 0.15f, strokePaint)
                }
            }
            else -> {
                val r = if (state == MascotBus.State.LISTENING) rad * 1.18f else rad
                val ry = if (blink) r * 0.12f else r
                fillPaint.color = ink
                for ((ex, ey) in listOf(ex1 to ey1, ex2 to ey2)) {
                    canvas.drawOval(ex - r, ey - ry, ex + r, ey + ry, fillPaint)
                    if (!blink && ry > 1f) {
                        fillPaint.color = Color.WHITE
                        canvas.drawOval(ex - r * 0.42f, ey - ry * 0.58f, ex + r * 0.08f, ey - ry * 0.12f, fillPaint)
                        fillPaint.color = ink
                    }
                }
            }
        }

        // 입
        strokePaint.color = ink
        strokePaint.strokeWidth = lineW
        when (state) {
            MascotBus.State.ERROR -> {
                rect.set(mx - rad * 1.35f, my - rad * 0.5f, mx + rad * 1.35f, my + rad * 1.5f)
                canvas.drawArc(rect, 200f, 140f, false, strokePaint)
            }
            MascotBus.State.WORKING -> canvas.drawLine(mx - rad * 0.8f, my, mx + rad * 0.8f, my, strokePaint)
            MascotBus.State.LISTENING -> {
                rect.set(mx - rad * 0.5f, my - rad * 0.25f, mx + rad * 0.5f, my + rad * 0.55f)
                canvas.drawOval(rect, strokePaint)
            }
            MascotBus.State.DONE -> {
                rect.set(mx - rad * 1.7f, my - rad * 1.2f, mx + rad * 1.7f, my + rad * 1.4f)
                canvas.drawArc(rect, 15f, 150f, false, strokePaint)
            }
            else -> {
                rect.set(mx - rad * 1.45f, my - rad * 1.0f, mx + rad * 1.45f, my + rad * 1.25f)
                canvas.drawArc(rect, 20f, 140f, false, strokePaint)
            }
        }
    }

    private fun drawExtras(canvas: Canvas, cx: Float, cy: Float, body: Float, col: Int, now: Double) {
        when (state) {
            MascotBus.State.WORKING -> {
                fillPaint.color = col
                for (i in 0 until 3) {
                    val ph = ((now * 2.4 + i * 0.35) % 1.0)
                    val r = body * (0.016f + 0.012f * sin(ph * Math.PI).toFloat())
                    val dx = cx + body * 0.40f + i * body * 0.085f
                    val dy = cy - body * 0.48f - (ph * body * 0.07f).toFloat()
                    canvas.drawCircle(dx, dy, r, fillPaint)
                }
            }
            MascotBus.State.DONE -> {
                fillPaint.color = col
                val pts = listOf(0.46f to -0.44f, 0.54f to -0.28f, 0.38f to -0.58f)
                pts.forEachIndexed { i, p ->
                    val r = body * (0.016f + 0.011f * abs(sin(now * 4.0 + i)).toFloat())
                    canvas.drawCircle(cx + p.first * body, cy + p.second * body, r, fillPaint)
                }
            }
            MascotBus.State.LISTENING -> {
                strokePaint.color = col
                for (i in 0 until 2) {
                    val ph = ((now * 2.0 + i * 0.5) % 1.0)
                    val r = body * (0.015f + 0.024f * sin(ph * Math.PI).toFloat())
                    strokePaint.strokeWidth = (body * 0.014f).coerceAtLeast(1.5f)
                    canvas.drawCircle(cx + body * 0.48f + i * body * 0.07f, cy - body * 0.08f - i * body * 0.04f, r, strokePaint)
                }
            }
            else -> Unit
        }
    }

    companion object {
        /** 캐릭터 PNG 자산을 그대로 보여 줄 때 쓰는 화면 밀도 기준 크기 */
        fun assetName(ch: WingCharacter): String = "characters/${ch.image}"
    }
}
