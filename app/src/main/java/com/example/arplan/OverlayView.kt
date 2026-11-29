package com.example.arplan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/** Dibuja puntos, líneas y etiquetas de medida encima de la cámara. */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Posición en pantalla de cada punto (null si está detrás de la cámara). */
    var pts: List<PointF?> = emptyList()

    /** labels[i] es el texto del tramo entre el punto i y el siguiente. */
    var labels: List<String> = emptyList()
    var closed = false

    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2C230.toInt(); strokeWidth = 3f * d
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x555B54E6; style = Paint.Style.FILL
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5B54E6.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f * d
    }
    private val chip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2C230.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A2200.toInt(); textSize = 14f * d
        typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        val n = pts.size
        if (n == 0) return

        if (closed && n >= 3 && pts.all { it != null }) {
            val path = Path()
            pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(p!!.x, p.y) else path.lineTo(p!!.x, p.y) }
            path.close()
            c.drawPath(path, fill)
        }

        val segs = if (closed) n else n - 1
        for (i in 0 until segs) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            if (a == null || b == null) continue
            c.drawLine(a.x, a.y, b.x, b.y, line)
            val text = labels.getOrNull(i) ?: continue
            val mx = (a.x + b.x) / 2f
            val my = (a.y + b.y) / 2f
            val w = txt.measureText(text) + 16f * d
            c.drawRoundRect(mx - w / 2, my - 14f * d, mx + w / 2, my + 14f * d, 10f * d, 10f * d, chip)
            c.drawText(text, mx, my + txt.textSize * 0.35f, txt)
        }

        for (p in pts) {
            if (p == null) continue
            c.drawCircle(p.x, p.y, 7f * d, dot)
            c.drawCircle(p.x, p.y, 7f * d, ring)
        }
    }
}
