package com.arac.medyamerkezi

import android.app.Presentation
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.AppManager
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

class FullScreenCarActivityService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(sessionInfo: SessionInfo): Session {
        return object : Session() {
            override fun onCreateScreen(intent: android.content.Intent): Screen =
                FullScreenScreen(carContext)
        }
    }

    private inner class FullScreenScreen(context: CarContext) : Screen(context), SurfaceCallback {
        private val handler = Handler(Looper.getMainLooper())
        private var display: VirtualDisplay? = null
        private var presentation: Presentation? = null
        private var controller: KokpitController? = null
        private var frame: FrameLayout? = null
        private var width = 0
        private var height = 0
        private var dpi = 0
        private var visibleArea: android.graphics.Rect? = null
        private var dragging = false
        private var tapping = false
        private var dragX = 0f
        private var dragY = 0f
        private var tapX = 0f
        private var tapY = 0f
        private var tapDown = 0L
        private val tapUp = Runnable {
            if (tapping) {
                tapping = false
                dispatchTouch(MotionEvent.ACTION_UP, tapX, tapY)
            }
        }

        init {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    release()
                }
            })
        }

        override fun onGetTemplate(): Template =
            NavigationTemplate.Builder()
                .setActionStrip(
                    ActionStrip.Builder()
                        .addAction(
                            Action.Builder()
                                .setTitle("Ana ekran")
                                .setOnClickListener { controller?.goHomeSafe() }
                                .build()
                        )
                        .build()
                )
                .build()

        override fun onSurfaceAvailable(container: SurfaceContainer) {
            val surface: Surface = container.surface ?: return
            if (container.width <= 0 || container.height <= 0) return

            try {
                if (display != null &&
                    container.width == width &&
                    container.height == height &&
                    container.dpi == dpi &&
                    presentation?.isShowing == true
                ) {
                    display?.setSurface(surface)
                    return
                }

                release()
                width = container.width
                height = container.height
                dpi = container.dpi

                val displayManager =
                    this@FullScreenCarActivityService.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                display = displayManager.createVirtualDisplay(
                    "AracMedyaTamEkran",
                    width,
                    height,
                    dpi,
                    surface,
                    android.hardware.display.VirtualDisplay.FLAG_PRESENTATION
                )

                presentation = Presentation(
                    this@FullScreenCarActivityService,
                    display!!.display,
                    R.style.CarTheme
                ).apply {
                    window?.apply {
                        setBackgroundDrawable(ColorDrawable(0xFF090D16.toInt()))
                        decorView.setPadding(0, 0, 0, 0)
                        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        addFlags(
                            android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN or
                                android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        )
                    }
                    show()
                }

                frame = FrameLayout(this@FullScreenCarActivityService).apply {
                    setBackgroundColor(0xFF090D16.toInt())
                    val inflater = android.view.LayoutInflater.from(presentation!!.context)
                    val rootView = inflater.inflate(R.layout.layout_tvbox_kokpit, this, false)
                    addView(rootView, FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ))
                    presentation!!.setContentView(this)
                }

                val root = frame!!
                controller = KokpitController(presentation!!.context, root)
                controller?.setup()
                fitVisibleArea()
            } catch (t: Throwable) {
                android.util.Log.e("AracMedya", "Tam ekran yuzeyi acilamadi", t)
                release()
            }
        }

        override fun onVisibleAreaChanged(area: android.graphics.Rect) {
            visibleArea = android.graphics.Rect(area)
            fitVisibleArea()
        }

        private fun fitVisibleArea() {
            val currentFrame = frame ?: return
            val area = visibleArea
            if (area == null || width <= 0 || area.width() <= 0) {
                currentFrame.setPadding(0, 0, 0, 0)
                return
            }
            val areaDifference = width - area.width()
            var left = 0
            var right = 0
            if (areaDifference > width / 5) {
                left = area.left.coerceAtLeast(0)
                right = (width - area.right).coerceAtLeast(0)
            }
            var top = 0
            var bottom = 0
            if (height > 0 && area.height() > 0 && height - area.height() > height / 5) {
                top = area.top.coerceAtLeast(0)
                bottom = (height - area.bottom).coerceAtLeast(0)
            }
            currentFrame.setPadding(left, top, right, bottom)
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            release()
        }

        override fun onClick(x: Float, y: Float) {
            handler.removeCallbacks(tapUp)
            tapping = true
            tapX = x
            tapY = y
            dispatchTouch(MotionEvent.ACTION_DOWN, x, y)
            handler.postDelayed(tapUp, 45)
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            if (tapping) {
                handler.removeCallbacks(tapUp)
                tapping = false
                dispatchTouch(MotionEvent.ACTION_UP, tapX, tapY)
            }
            if (!dragging) {
                dragging = true
                dragX = width / 2f
                dragY = height / 2f
                tapDown = android.os.SystemClock.uptimeMillis()
                dispatchTouch(MotionEvent.ACTION_DOWN, dragX, dragY)
            }
            dragX = (dragX - distanceX).coerceIn(0f, width.toFloat())
            dragY = (dragY - distanceY).coerceIn(0f, height.toFloat())
            dispatchTouch(MotionEvent.ACTION_MOVE, dragX, dragY)
            handler.removeCallbacks(dragEnd)
            handler.postDelayed(dragEnd, 220)
        }

        override fun onFling(velocityX: Float, velocityY: Float) {
            dragEnd.run()
        }

        override fun onScale(focusX: Float, focusY: Float, scale: Float) {
            if (scale !in 1.8f..2.2f) return
            onClick(focusX, focusY)
        }

        private val dragEnd = Runnable {
            if (dragging) {
                dragging = false
                dispatchTouch(MotionEvent.ACTION_UP, dragX, dragY)
            }
        }

        private fun dispatchTouch(action: Int, x: Float, y: Float) {
            val window = presentation?.window ?: return
            val properties = MotionEvent.PointerProperties().apply {
                id = 0
                toolType = InputDevice.TOOL_TYPE_FINGER
            }
            val coordinates = MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f
                size = 0.1f
            }
            val now = android.os.SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(
                if (tapDown == 0L) now else tapDown,
                now,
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
            window.decorView.dispatchTouchEvent(event)
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) tapDown = now
            if (action == MotionEvent.ACTION_UP) tapDown = 0L
        }

        private fun release() {
            handler.removeCallbacks(dragEnd)
            handler.removeCallbacks(tapUp)
            dragging = false
            tapping = false
            tapDown = 0L
            controller?.release()
            controller = null
            presentation?.dismiss()
            presentation = null
            frame = null
            display?.release()
            display = null
        }
    }
}
