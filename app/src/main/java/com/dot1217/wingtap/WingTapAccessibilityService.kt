package com.dot1217.wingtap

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class WingTapAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: WingTapAccessibilityService? = null
            private set
    }

    private lateinit var wm: WindowManager
    private var indicatorView: TouchIndicatorView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WindowManager::class.java)
        try {
            serviceInfo = serviceInfo?.apply {
                eventTypes = AccessibilityEvent.TYPES_ALL_MASK
                feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
                flags = flags or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                notificationTimeout = 100
            }
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        removeIndicator()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        removeIndicator()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // 화면 캡처 (Android 11+ AccessibilityService.takeScreenshot)
    // ------------------------------------------------------------------

    suspend fun captureScreenSuspend(): Bitmap? = suspendCancellableCoroutine { cont ->
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        var bmp: Bitmap? = null
                        try {
                            val hb = result.hardwareBuffer
                            val wrapped = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                            bmp = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                            hb.close()
                        } catch (_: Exception) {
                            bmp = null
                        }
                        if (cont.isActive) cont.resume(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            )
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    // ------------------------------------------------------------------
    // 화면 크기와 제스처
    // ------------------------------------------------------------------

    private fun screenSize(): Pair<Int, Int> {
        return try {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } catch (_: Exception) {
            val dm: DisplayMetrics = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    fun performTap(xNorm: Float, yNorm: Float, label: String, longPress: Boolean = false) {
        try {
            val (w, h) = screenSize()
            val x = (xNorm / 1000f * w).coerceIn(2f, w - 2f)
            val y = (yNorm / 1000f * h).coerceIn(2f, h - 2f)
            showIndicator(x, y, label)
            val path = Path().apply { moveTo(x, y) }
            val duration = if (longPress) 650L else 60L
            val stroke = GestureDescription.StrokeDescription(path, 0, duration)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
        }
    }

    fun performSwipe(x1n: Float, y1n: Float, x2n: Float, y2n: Float, label: String, duration: Long = 350L) {
        try {
            val (w, h) = screenSize()
            val x1 = (x1n / 1000f * w).coerceIn(2f, w - 2f)
            val y1 = (y1n / 1000f * h).coerceIn(2f, h - 2f)
            val x2 = (x2n / 1000f * w).coerceIn(2f, w - 2f)
            val y2 = (y2n / 1000f * h).coerceIn(2f, h - 2f)
            showIndicator(x1, y1, label)
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, duration)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
        }
    }

    /** 위로 쓸어올리기 = 화면을 아래로 스크롤 */
    fun scroll(up: Boolean) {
        if (up) performSwipe(500f, 780f, 500f, 260f, "위로 올리기")
        else performSwipe(500f, 260f, 500f, 780f, "아래로 내리기")
    }

    // ------------------------------------------------------------------
    // 텍스트 입력 (ACTION_SET_TEXT)
    // ------------------------------------------------------------------

    fun inputText(text: String): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            val target = if (focused != null && focused.isEditable) focused else findEditable(root)
            if (target == null) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) {
            false
        }
    }

    private fun findEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditable(child)
            if (found != null) return found
        }
        return null
    }

    // ------------------------------------------------------------------
    // 터치 직전 동그라미 · 주석 오버레이 (접근성 오버레이, 권한 불필요)
    // ------------------------------------------------------------------

    private fun showIndicator(x: Float, y: Float, label: String) {
        mainExecutor.execute {
            try {
                val view = indicatorView ?: TouchIndicatorView(this).also { v ->
                    val lp = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                    }
                    wm.addView(v, lp)
                    indicatorView = v
                }
                view.showAt(x, y, label)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeIndicator() {
        try {
            indicatorView?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        indicatorView = null
    }
}
