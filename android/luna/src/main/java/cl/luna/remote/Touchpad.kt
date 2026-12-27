package cl.luna.remote

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
            text = if (value) "OK" else "Clic"
            contentDescription = if (value) "Aceptar. Mantén pulsado para volver" else "Mouse. Toca para hacer clic"
            invalidate()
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
        setTextColor(Color.WHITE)
        textSize = 24f
        setTypeface(typeface, Typeface.BOLD)
        background = GradientDrawable().apply {
            setColor(0xff111114.toInt())
            cornerRadius = 34 * density
            setStroke(density.toInt().coerceAtLeast(1),0x22ffffff)
        }
    }

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width,height) * .34f
        val cx = width / 2f
        val cy = height / 2f
        ink.color = 0x34ffffff
        val dx = (cx / density / 10).toInt() - 1
        val dy = (cy / density / 10).toInt() - 1
        for (i in -dx..dx) for (j in -dy..dy)
            canvas.drawCircle(cx + i*10*density,cy + j*10*density,.8f*density,ink)
        ink.color = 0xffe53d49.toInt()
        canvas.drawCircle(cx,cy,radius,ink)
        ink.color = if (isPressed) 0xff4c3036.toInt() else 0xff212125.toInt()
        canvas.drawCircle(cx,cy,(radius - 1.5f*density).coerceAtLeast(0f),ink)
        super.onDraw(canvas)
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (tvMode) {
            performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            navigate(Hid.ENTER)
        }
        else {
            send(1,0,0,0)
            send(0,0,0,0)
        }
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        isPressed = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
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
        isPressed = false
        removeCallbacks(hold)
        if (drag) send(0,0,0,0)
        drag = false
    }
}
