package com.example.arplan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PointF
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), GLSurfaceView.Renderer {

    private var session: Session? = null
    private var installRequested = false

    private lateinit var surface: GLSurfaceView
    private lateinit var overlay: OverlayView
    private lateinit var status: TextView
    private lateinit var summary: TextView
    private lateinit var btnClose: Button
    private lateinit var btnUnit: Button
    private lateinit var plan3d: Plan3DView
    private lateinit var row3d: android.view.View
    private lateinit var btn3d: Button
    private lateinit var txtH: TextView

    private val background = BackgroundRenderer()

    // Todo este estado se toca solo desde el hilo de OpenGL.
    private val anchors = mutableListOf<Anchor>()
    private var closed = false
    private var feet = false

    private val taps = ConcurrentLinkedQueue<FloatArray>()
    private val actions = ConcurrentLinkedQueue<Runnable>()

    private var viewportChanged = true
    private var width = 1
    private var height = 1
    private val viewM = FloatArray(16)
    private val projM = FloatArray(16)
    private val vpM = FloatArray(16)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        surface = findViewById(R.id.surface)
        overlay = findViewById(R.id.overlay)
        status = findViewById(R.id.status)
        summary = findViewById(R.id.summary)
        btnClose = findViewById(R.id.btnClose)
        btnUnit = findViewById(R.id.btnUnit)

        // Título en dos colores: "espacio" en verde y "3d" en negro.
        val title = SpannableString("espacio3d")
        title.setSpan(ForegroundColorSpan(0xFF16952E.toInt()), 0, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        title.setSpan(ForegroundColorSpan(Color.BLACK), 7, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        findViewById<TextView>(R.id.title).text = title
        plan3d = findViewById(R.id.plan3d)
        row3d = findViewById(R.id.row3d)
        btn3d = findViewById(R.id.btn3d)
        txtH = findViewById(R.id.txtH)

        surface.preserveEGLContextOnPause = true
        surface.setEGLContextClientVersion(2)
        surface.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        surface.setRenderer(this)
        surface.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        surface.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) taps.add(floatArrayOf(e.x, e.y))
            true
        }

        findViewById<Button>(R.id.btnUndo).setOnClickListener {
            actions.add(Runnable {
                if (closed) closed = false else anchors.removeLastOrNull()?.detach()
            })
        }
        btnClose.setOnClickListener {
            actions.add(Runnable { if (anchors.size >= 3) closed = !closed })
        }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            actions.add(Runnable {
                anchors.forEach { it.detach() }
                anchors.clear()
                closed = false
            })
        }
        btnUnit.setOnClickListener {
            actions.add(Runnable { feet = !feet })
            btnUnit.text = if (btnUnit.text == "m") "ft" else "m"
        }
        btn3d.setOnClickListener {
            val show = plan3d.visibility != android.view.View.VISIBLE
            plan3d.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
            row3d.visibility = plan3d.visibility
            btn3d.setText(if (show) R.string.view_ar else R.string.view_3d)
            plan3d.invalidate()
        }
        findViewById<Button>(R.id.btnHm).setOnClickListener { changeHeight(-0.1f) }
        findViewById<Button>(R.id.btnHp).setOnClickListener { changeHeight(0.1f) }
        txtH.text = plan3d.heightLabel()
    }

    override fun onResume() {
        super.onResume()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
            return
        }

        if (session == null) {
            try {
                val st = ArCoreApk.getInstance().requestInstall(this, !installRequested)
                if (st == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installRequested = true
                    return
                }
                val s = Session(this)
                val cfg = Config(s)
                cfg.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                cfg.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                    cfg.depthMode = Config.DepthMode.AUTOMATIC
                }
                s.configure(cfg)
                session = s
            } catch (e: Exception) {
                Toast.makeText(this, R.string.ar_error, Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }

        try {
            session?.resume()
        } catch (e: CameraNotAvailableException) {
            session = null
            Toast.makeText(this, R.string.ar_error, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        surface.onResume()
        viewportChanged = true
    }

    override fun onPause() {
        super.onPause()
        surface.onPause()
        session?.pause()
    }

    override fun onDestroy() {
        session?.close()
        session = null
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isEmpty() || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.need_camera, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    // ---- Renderer (hilo de OpenGL) ----

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        background.createOnGlThread()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0, 0, w, h)
        width = w
        height = h
        viewportChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return

        while (true) {
            val a = actions.poll() ?: break
            a.run()
        }

        if (viewportChanged) {
            @Suppress("DEPRECATION")
            val rotation = windowManager.defaultDisplay.rotation
            s.setDisplayGeometry(rotation, width, height)
            viewportChanged = false
        }
        s.setCameraTextureName(background.textureId)

        val frame = try {
            s.update()
        } catch (e: CameraNotAvailableException) {
            return
        }
        background.draw(frame)

        val cam = frame.camera
        val tracking = cam.trackingState == TrackingState.TRACKING

        while (true) {
            val t = taps.poll() ?: break
            if (tracking) addPoint(frame, t[0], t[1])
        }
        if (anchors.size < 3) closed = false

        cam.getViewMatrix(viewM, 0)
        cam.getProjectionMatrix(projM, 0, 0.05f, 100f)
        Matrix.multiplyMM(vpM, 0, projM, 0, viewM, 0)

        val n = anchors.size
        val world = anchors.map { it.pose.translation }
        val screen: List<PointF?> = world.map { w ->
            val o = FloatArray(4)
            Matrix.multiplyMV(o, 0, vpM, 0, floatArrayOf(w[0], w[1], w[2], 1f), 0)
            if (o[3] <= 0f) null
            else PointF(
                (o[0] / o[3] * 0.5f + 0.5f) * width,
                (1f - (o[1] / o[3] * 0.5f + 0.5f)) * height
            )
        }

        val floorPts = world.map { floatArrayOf(it[0], it[2]) }
        val ft = feet
        val cl = closed
        val segs = if (cl) n else n - 1
        val labels = ArrayList<String>()
        var perimeter = 0f
        for (i in 0 until segs) {
            val d = dist(world[i], world[(i + 1) % n])
            perimeter += d
            labels.add(length(d, ft))
        }
        val sum = when {
            cl -> getString(R.string.perimeter) + ": " + length(perimeter, ft) +
                "   " + getString(R.string.area) + ": " + area(polygonArea(world), ft)
            n >= 2 -> getString(R.string.perimeter) + ": " + length(perimeter, ft)
            else -> ""
        }
        val msg = when {
            !tracking -> getString(R.string.move_phone)
            cl -> getString(R.string.room_closed)
            n == 0 -> getString(R.string.tap_first)
            else -> getString(R.string.tap_next)
        }

        runOnUiThread {
            overlay.pts = screen
            overlay.labels = labels
            overlay.closed = cl
            overlay.invalidate()
            plan3d.setRoom(floorPts, ft)
            txtH.text = plan3d.heightLabel()
            status.text = msg
            summary.text = sum
            summary.visibility = if (sum.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            btnClose.isEnabled = n >= 3
            btnClose.alpha = if (n >= 3) 1f else 0.5f
            btnClose.setText(if (cl) R.string.reopen_room else R.string.close_room)
        }
    }

    private fun changeHeight(delta: Float) {
        val v = (plan3d.wallHeight + delta).coerceIn(1f, 6f)
        plan3d.wallHeight = Math.round(v * 10f) / 10f
        txtH.text = plan3d.heightLabel()
        plan3d.invalidate()
    }

    private fun addPoint(frame: Frame, x: Float, y: Float) {
        if (closed) return
        val hit = frame.hitTest(x, y).firstOrNull { h ->
            val t = h.trackable
            (t is Plane && t.isPoseInPolygon(h.hitPose)) ||
                t is DepthPoint ||
                (t is Point && t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL)
        } ?: return
        anchors.add(hit.createAnchor())
    }

    // ---- Matemática ----

    private fun dist(a: FloatArray, b: FloatArray): Float {
        val dx = a[0] - b[0]
        val dy = a[1] - b[1]
        val dz = a[2] - b[2]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Área de un polígono plano en 3D (suma de productos vectoriales). */
    private fun polygonArea(p: List<FloatArray>): Float {
        var sx = 0f
        var sy = 0f
        var sz = 0f
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            sx += a[1] * b[2] - a[2] * b[1]
            sy += a[2] * b[0] - a[0] * b[2]
            sz += a[0] * b[1] - a[1] * b[0]
        }
        return 0.5f * sqrt(sx * sx + sy * sy + sz * sz)
    }

    private fun length(m: Float, ft: Boolean): String = when {
        ft -> "%.2f ft".format(m * 3.28084f)
        m < 1f -> "%.0f cm".format(m * 100f)
        else -> "%.2f m".format(m)
    }

    private fun area(m2: Float, ft: Boolean): String =
        if (ft) "%.1f ft²".format(m2 * 10.7639f) else "%.2f m²".format(m2)
}
