package com.arac.medyamerkezi

import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.WebView
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlin.math.abs

class FullScreenCarActivityService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(sessionInfo: SessionInfo): Session = object : Session() {
        override fun onCreateScreen(intent: Intent) = FullScreenScreen(carContext)
    }

    private inner class FullScreenScreen(carContext: CarContext) :
        androidx.car.app.Screen(carContext), SurfaceCallback {

        private val handler = Handler(Looper.getMainLooper())
        private var display: VirtualDisplay? = null
        private var presentation: Presentation? = null
        private var controller: KokpitController? = null
        private var contentFrame: FrameLayout? = null
        private var contentRoot: View? = null
        private var visibleArea: Rect? = null
        private var width = 0
        private var height = 0
        private var dpi = 0
        private var tapping = false
        private var dragging = false
        private var touchDownTime = 0L
        private var touchX = 0f
        private var touchY = 0f
        private var dragStartTime = 0L
        private var lastScaleTap = 0L

        private val tapUp = Runnable { finishTap() }
        private val dragEnd = Runnable {
            if (dragging) {
                dragging = false
                dispatchTouch(MotionEvent.ACTION_UP, touchX, touchY, dragStartTime)
            }
        }

        init {
            try {
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
            } catch (error: SecurityException) {
                Log.e("Oscar", "Android Auto yüzey erişim izni alınamadı.", error)
            }
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    release()
                }
            })
        }

        override fun onGetTemplate(): Template {
            val homeAction = Action.Builder()
                .setIcon(
                    CarIcon.Builder(
                        IconCompat.createWithResource(getCarContext(), R.drawable.ic_notification_oscar)
                    ).build()
                )
                .setOnClickListener {
                    val currentController = controller
                    if (currentController != null) {
                        currentController.goHomeSafe()
                    } else {
                        contentRoot?.findViewById<View>(R.id.btnGlobalHome)?.performClick()
                    }
                }
                .build()

            return NavigationTemplate.Builder()
                .setActionStrip(ActionStrip.Builder().addAction(homeAction).build())
                .setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
                .build()
        }

        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            val surface = surfaceContainer.surface ?: return
            val surfaceWidth = surfaceContainer.width
            val surfaceHeight = surfaceContainer.height
            val surfaceDpi = surfaceContainer.dpi
            if (surfaceWidth <= 0 || surfaceHeight <= 0 || surfaceDpi <= 0) return

            try {
                if (
                    display != null &&
                    surfaceWidth == width &&
                    surfaceHeight == height &&
                    surfaceDpi == dpi &&
                    presentation?.isShowing == true
                ) {
                    display?.setSurface(surface)
                    fitVisibleArea()
                    handler.post { controller?.resumeMediaAfterSurfaceRestored() }
                    return
                }

                if (display != null && presentation?.isShowing == true && controller != null) {
                    try {
                        display?.resize(surfaceWidth, surfaceHeight, surfaceDpi)
                        display?.setSurface(surface)
                        width = surfaceWidth
                        height = surfaceHeight
                        dpi = surfaceDpi
                        fitVisibleArea()
                        controller?.onOrientationChanged()
                        handler.post { controller?.resumeMediaAfterSurfaceRestored() }
                        return
                    } catch (error: Exception) {
                        Log.w("Oscar", "Araç ekranı boyutu güncellenemedi; arayüz yeniden oluşturulacak.", error)
                    }
                }

                release()
                width = surfaceWidth
                height = surfaceHeight
                dpi = surfaceDpi
                val displayManager = getCarContext()
                    .getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                display = displayManager.createVirtualDisplay(
                    "OscarFullScreen",
                    width,
                    height,
                    dpi,
                    surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                )

                val virtualDisplay = display
                    ?: throw IllegalStateException("Araç ekranı için sanal ekran oluşturulamadı.")
                val dialog = Presentation(
                    this@FullScreenCarActivityService,
                    virtualDisplay.display,
                    androidx.appcompat.R.style.Theme_AppCompat_NoActionBar
                )
                try {
                    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                } catch (_: Exception) {}
                presentation = dialog

                val frame = FrameLayout(dialog.context).apply {
                    setBackgroundColor(Color.BLACK)
                }
                val root = LayoutInflater.from(dialog.context)
                    .inflate(R.layout.layout_tvbox_kokpit, frame, false)
                frame.addView(
                    root,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                contentFrame = frame
                contentRoot = root
                dialog.setContentView(
                    frame,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                dialog.window?.apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        setDecorFitsSystemWindows(false)
                    }
                    setBackgroundDrawable(ColorDrawable(Color.BLACK))
                    decorView.setPadding(0, 0, 0, 0)
                    setLayout(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    addFlags(
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    )
                }
                controller = KokpitController(dialog.context, root).also { it.setup() }
                fitVisibleArea()
                dialog.show()
                dialog.window?.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                controller?.resumeMediaAfterSurfaceRestored()
            } catch (error: Exception) {
                Log.e("Oscar", "Tam ekran araç arayüzü başlatılamadı.", error)
                release()
                CarToast.makeText(
                    getCarContext(),
                    "Tam ekran araç arayüzü açılamadı.",
                    CarToast.LENGTH_LONG
                ).show()
            }
        }

        override fun onVisibleAreaChanged(area: Rect) {
            visibleArea = Rect(area)
            fitVisibleArea()
        }

        private fun fitVisibleArea() {
            val frame = contentFrame ?: return
            val area = visibleArea
            if (width <= 0 || height <= 0) return
            val leftPad = if (area != null && area.width() > 0) area.left.coerceIn(0, width) else 0
            val rightPad = if (area != null && area.width() > 0) (width - area.right).coerceIn(0, width) else 0
            val bottomPad = if (area != null && area.height() > 0) (height - area.bottom).coerceIn(0, height) else 0
            if (leftPad + rightPad >= width || bottomPad >= height) return
            // Sağ üstteki zorunlu ActionStrip tuşu yüzünden oluşan üst siyah şeridi (area.top) 0 bırakıyoruz.
            frame.setPadding(leftPad, 0, rightPad, bottomPad)
            frame.requestLayout()
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            handler.removeCallbacks(dragEnd)
            handler.removeCallbacks(tapUp)
            cancelActiveTouch()
            tapping = false
            dragging = false
            controller?.pauseMediaForSurfaceLoss()
            display?.setSurface(null)
        }

        override fun onClick(x: Float, y: Float) {
            finishTap()
            endDrag()
            touchX = x
            touchY = y
            touchDownTime = SystemClock.uptimeMillis()
            tapping = true
            dispatchTouch(MotionEvent.ACTION_DOWN, touchX, touchY, touchDownTime)
            handler.postDelayed(tapUp, 70)
        }

        private fun finishTap() {
            handler.removeCallbacks(tapUp)
            if (!tapping) return
            tapping = false
            dispatchTouch(MotionEvent.ACTION_UP, touchX, touchY, touchDownTime)
        }

        private fun findBestScrollableView(root: View): View? {
            if (!root.isShown || root.visibility != View.VISIBLE || root.width <= 40 || root.height <= 40) {
                return null
            }
            var bestView: View? = null
            var bestScore = -1L

            fun walk(view: View) {
                if (!view.isShown || view.visibility != View.VISIBLE || view.width <= 40 || view.height <= 40) {
                    return
                }
                val isScrollable = view is WebView ||
                    view is AbsListView ||
                    view is ScrollView ||
                    view is HorizontalScrollView
                if (isScrollable) {
                    val area = view.width.toLong() * view.height.toLong()
                    val priorityBoost = if (view is WebView) 2L else 1L
                    val score = area * priorityBoost
                    if (score > bestScore) {
                        bestScore = score
                        bestView = view
                    }
                }
                if (view is ViewGroup && view !is WebView) {
                    for (i in 0 until view.childCount) {
                        walk(view.getChildAt(i))
                    }
                }
            }

            walk(root)
            return bestView
        }

        private fun findScrollAnchor(): PointF {
            val frame = contentFrame
            val padLeft = frame?.paddingLeft ?: 0
            val padTop = frame?.paddingTop ?: 0

            controller?.getFilmScrollAnchor()?.let { anchor ->
                return PointF(anchor.x + padLeft, anchor.y + padTop)
            }

            val root = contentRoot
            val target = root?.let { findBestScrollableView(it) }
            if (frame != null && target != null) {
                val frameLoc = IntArray(2)
                val targetLoc = IntArray(2)
                frame.getLocationInWindow(frameLoc)
                target.getLocationInWindow(targetLoc)
                val cx = (targetLoc[0] - frameLoc[0]) + target.width / 2f
                val cy = (targetLoc[1] - frameLoc[1]) + target.height / 2f
                if (cx > 0f && cy > 0f && cx < width && cy < height) {
                    return PointF(cx, cy)
                }
            }

            val area = visibleArea
            return if (area != null && area.width() > 0 && area.height() > 0) {
                PointF(area.exactCenterX(), area.exactCenterY())
            } else {
                PointF(width / 2f, height / 2f)
            }
        }

        override fun onScroll(dx: Float, dy: Float) {
            finishTap()
            handler.removeCallbacks(dragEnd)
            val safeMinX = 24f.coerceAtMost((width / 4f).coerceAtLeast(0f))
            val safeMaxX = (width - 25f).coerceAtLeast(safeMinX)
            val safeMinY = 24f.coerceAtMost((height / 4f).coerceAtLeast(0f))
            val safeMaxY = (height - 25f).coerceAtLeast(safeMinY)

            if (!dragging) {
                dragging = true
                val anchor = findScrollAnchor()
                touchX = anchor.x.coerceIn(safeMinX, safeMaxX)
                touchY = anchor.y.coerceIn(safeMinY, safeMaxY)
                dragStartTime = SystemClock.uptimeMillis()
                dispatchTouch(MotionEvent.ACTION_DOWN, touchX, touchY, dragStartTime)
            }

            val nextX = touchX - dx
            val nextY = touchY - dy
            if (nextX < safeMinX || nextX > safeMaxX || nextY < safeMinY || nextY > safeMaxY) {
                // Kenara dayanıldığında sürüklemeyi kesintisiz sürdürmek için merkeze yeniden çapa at.
                dispatchTouch(MotionEvent.ACTION_UP, touchX, touchY, dragStartTime)
                val anchor = findScrollAnchor()
                touchX = anchor.x.coerceIn(safeMinX, safeMaxX)
                touchY = anchor.y.coerceIn(safeMinY, safeMaxY)
                dragStartTime = SystemClock.uptimeMillis()
                dispatchTouch(MotionEvent.ACTION_DOWN, touchX, touchY, dragStartTime)
                touchX = (touchX - dx).coerceIn(safeMinX, safeMaxX)
                touchY = (touchY - dy).coerceIn(safeMinY, safeMaxY)
            } else {
                touchX = nextX
                touchY = nextY
            }

            dispatchTouch(MotionEvent.ACTION_MOVE, touchX, touchY, dragStartTime)
            handler.postDelayed(dragEnd, 220)
        }

        override fun onFling(vx: Float, vy: Float) {
            endDrag()
            if (controller?.getFilmScrollAnchor() != null) {
                controller?.flingFilmGrid(vx, vy)
                return
            }
            val target = contentRoot?.let { findBestScrollableView(it) } ?: return
            val clampedVx = (-vx).toInt().coerceIn(-4000, 4000)
            val clampedVy = (-vy).toInt().coerceIn(-4000, 4000)
            when (target) {
                is WebView -> target.flingScroll(clampedVx, clampedVy)
                is ScrollView -> if (abs(vy) >= abs(vx)) target.fling(clampedVy)
                is AbsListView -> if (abs(vy) >= abs(vx)) target.fling(clampedVy)
                is HorizontalScrollView -> if (abs(vx) > abs(vy)) target.fling(clampedVx)
            }
        }

        override fun onScale(x: Float, y: Float, factor: Float) {
            if (factor !in 1.8f..2.2f) return
            val now = SystemClock.uptimeMillis()
            if (now - lastScaleTap < 250) return
            lastScaleTap = now
            onClick(x, y)
        }

        private fun endDrag() {
            handler.removeCallbacks(dragEnd)
            dragEnd.run()
        }

        private fun cancelActiveTouch() {
            if (!tapping && !dragging) return
            dispatchTouch(MotionEvent.ACTION_CANCEL, touchX, touchY, if (dragging) dragStartTime else touchDownTime)
        }

        private fun dispatchTouch(action: Int, x: Float, y: Float, downTime: Long) {
            val target = contentRoot ?: return
            val frame = contentFrame ?: return
            val targetX = (x - frame.paddingLeft).coerceIn(
                0f,
                (target.width - 1).coerceAtLeast(0).toFloat()
            )
            val targetY = (y - frame.paddingTop).coerceIn(
                0f,
                (target.height - 1).coerceAtLeast(0).toFloat()
            )
            val properties = MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
            val coordinates = MotionEvent.PointerCoords().apply {
                this.x = targetX
                this.y = targetY
                pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f
                size = 0.1f
            }
            val event = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                action,
                1,
                arrayOf(properties),
                arrayOf(coordinates),
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0
            )
            target.dispatchTouchEvent(event)
            event.recycle()
        }

        private fun release() {
            handler.removeCallbacksAndMessages(null)
            tapping = false
            dragging = false
            val oldController = controller
            controller = null
            contentRoot = null
            contentFrame = null
            val oldPresentation = presentation
            presentation = null
            val oldDisplay = display
            display = null
            try {
                oldController?.release()
            } finally {
                try {
                    oldPresentation?.dismiss()
                } finally {
                    try {
                        oldDisplay?.setSurface(null)
                    } finally {
                        oldDisplay?.release()
                    }
                }
            }
        }
    }
}
