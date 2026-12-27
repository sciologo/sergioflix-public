package cl.luna.remote

import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un dedo mueve, toque hace clic, mantener y mover arrastra, dos dedos desplazan. */
internal class Touchpad(context: Context, private val navigate: (Int) -> Unit,
                        private val send: (Int,Int,Int,Int) -> Unit) : TextView(context) {
    var tvMode = false
        set(value) {
            release()
            field = value
            text = if (value) "Desliza para navegar · Toca para elegir\nMantén pulsado para volver"
                else "Desliza para mover · Toca para hacer clic\nDos dedos para desplazar"
        }
    private var x = 0f
    private var y = 0f
    private var wheel = 0f
    private var moved = false
    private var drag = false
    private val density = resources.displayMetrics.density
    private val hold = Runnable {
        drag = true
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        send(1,0,0,0)
    }

    init {
        gravity = Gravity.CENTER
        isClickable = true
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (tvMode) navigate(Hid.ENTER)
        else {
            send(1,0,0,0)
            send(0,0,0,0)
        }
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (tvMode) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    x = e.x
                    y = e.y
                    moved = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> moved = true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent.requestDisallowInterceptTouchEvent(false)
                    if (!moved && e.actionMasked == MotionEvent.ACTION_UP) {
                        val key = Hid.navigation((e.x-x)/density, (e.y-y)/density, e.eventTime-e.downTime)
                        if (key == Hid.ENTER) performClick() else if (key != null) navigate(key)
                    }
                }
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                x = e.x
                y = e.y
                moved = false
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                moved = true
                release()
                val finger = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP && e.actionIndex == 0) 1 else 0
                x = e.getX(finger)
                y = e.getY(finger)
                wheel = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.x - x) / density
                val dy = (e.y - y) / density
                if (!moved && !drag && abs(dx) + abs(dy) < 4f) return true
                moved = true
                removeCallbacks(hold)
                if (e.pointerCount > 1) {
                    wheel += dy / 14f
                    if (abs(wheel) >= 1) {
                        send(0,0,0,wheel.toInt())
                        wheel -= wheel.toInt()
                    }
                } else {
                    val speed = if (abs(dx) + abs(dy) > 8f) 3f else 1.6f
                    send(if (drag) 1 else 0,(dx * speed).roundToInt(),(dy * speed).roundToInt(),0)
                }
                x = e.x
                y = e.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!drag && !moved && e.actionMasked == MotionEvent.ACTION_UP) performClick()
                release()
                parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    fun release() {
        removeCallbacks(hold)
        if (drag) send(0,0,0,0)
        drag = false
    }
}
