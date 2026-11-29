package com.example.arplan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Vista 3D de la habitación: levanta las paredes sobre los puntos marcados.
 * Un dedo gira la vista y dos dedos hacen zoom.
 */
class Plan3DView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Esquinas en el suelo como (x, z) en metros. */
    private var room: List<FloatArray> = emptyList()
    private var feet = false

    /** Altura de las paredes en metros. */
    var wallHeight = 2.5f

    private var yaw = 0.6f
    private var pitch = 0.7f
    private var zoom = 1f
    private var lastX = 0f
    private var lastY = 0f

    private val d = resources.displayMetrics.density
    private val floorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x665B54E6; style = Paint.Style.FILL }
    private val wallFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x30F2C230; style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2C230.toInt(); style = Paint.Style.STROKE
        strokeWidth = 2f * d; strokeJoin = Paint.Join.ROUND
    }
    private val chip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2C230.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A2200.toInt(); textSize = 12f * d
        typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFECEBFF.toInt(); textSize = 15f * d; textAlign = Paint.Align.CENTER
    }

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom = (zoom * detector.scaleFactor).coerceIn(0.4f, 4f)
            invalidate()
            return true
        }
    })

    fun setRoom(points: List<FloatArray>, useFeet: Boolean) {
        room = points
        feet = useFeet
        if (visibility == VISIBLE) invalidate()
    }

    fun heightLabel(): String {
        val v = if (feet) "%.2f ft".format(wallHeight * 3.28084f) else "%.2f m".format(wallHeight)
        return context.getString(R.string.wall_height) + ": " + v
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1 && !scaler.isInProgress) {
                    yaw += (e.x - lastX) * 0.01f
                    pitch = (pitch + (e.y - lastY) * 0.01f).coerceIn(0.15f, 1.5f)
                    invalidate()
                }
                lastX = e.getX(0); lastY = e.getY(0)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val i = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(i); lastY = e.getY(i)
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF13122B.toInt())
        val n = room.size
        if (n < 3) {
            c.drawText(context.getString(R.string.need_three), width / 2f, height / 2f, hint)
            return
        }

        var cx = 0f
        var cz = 0f
        room.forEach { cx += it[0]; cz += it[1] }
        cx /= n; cz /= n
        var r = wallHeight / 2f
        room.forEach { r = max(r, hypot(it[0] - cx, it[1] - cz)) }
        if (r < 0.1f) r = 0.1f
        val s = 0.42f * min(width, height) / r * zoom
        val ox = width / 2f
        val oy = height / 2f
        val h2 = wallHeight / 2f
        val cp = cos(pitch); val sp = sin(pitch)
        val cw = cos(yaw); val sw = sin(yaw)

        // Devuelve pantalla x, pantalla y y profundidad (mayor = más cerca).
        fun proj(x: Float, y: Float, z: Float): FloatArray {
            val x1 = x * cw - z * sw
            val z1 = x * sw + z * cw
            val y2 = y * cp - z1 * sp
            val z2 = y * sp + z1 * cp
            return floatArrayOf(ox + x1 * s, oy - y2 * s, z2)
        }

        val floor = room.map { proj(it[0] - cx, -h2, it[1] - cz) }
        val top = room.map { proj(it[0] - cx, h2, it[1] - cz) }

        val fp = Path()
        floor.forEachIndexed { i, p -> if (i == 0) fp.moveTo(p[0], p[1]) else fp.lineTo(p[0], p[1]) }
        fp.close()
        c.drawPath(fp, floorFill)
        c.drawPath(fp, edge)

        // Paredes de la más lejana a la más cercana.
        val order = (0 until n).sortedBy { i ->
            val j = (i + 1) % n
            floor[i][2] + floor[j][2] + top[i][2] + top[j][2]
        }
        for (i in order) {
            val j = (i + 1) % n
            val wp = Path().apply {
                moveTo(floor[i][0], floor[i][1]); lineTo(floor[j][0], floor[j][1])
                lineTo(top[j][0], top[j][1]); lineTo(top[i][0], top[i][1]); close()
            }
            c.drawPath(wp, wallFill)
            c.drawPath(wp, edge)
        }

        // Largo de cada pared, en el centro de su cara.
        for (i in 0 until n) {
            val j = (i + 1) % n
            val len = hypot(room[j][0] - room[i][0], room[j][1] - room[i][1])
            val mx = (floor[i][0] + floor[j][0] + top[i][0] + top[j][0]) / 4f
            val my = (floor[i][1] + floor[j][1] + top[i][1] + top[j][1]) / 4f
            drawChip(c, if (feet) "%.2f ft".format(len * 3.28084f) else "%.2f m".format(len), mx, my)
        }

        var a2 = 0f
        for (i in 0 until n) {
            val p = room[i]; val q = room[(i + 1) % n]
            a2 += p[0] * q[1] - q[0] * p[1]
        }
        val area = abs(a2) / 2f
        val ctr = proj(0f, -h2, 0f)
        drawChip(c, if (feet) "%.1f ft²".format(area * 10.7639f) else "%.2f m²".format(area), ctr[0], ctr[1])
    }

    private fun drawChip(c: Canvas, text: String, x: Float, y: Float) {
        val w = txt.measureText(text) + 14f * d
        c.drawRoundRect(x - w / 2, y - 11f * d, x + w / 2, y + 11f * d, 8f * d, 8f * d, chip)
        c.drawText(text, x, y + txt.textSize * 0.35f, txt)
    }
}
