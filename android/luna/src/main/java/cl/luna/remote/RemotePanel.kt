package cl.luna.remote

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.*

/** Mando de una mano. La conexión y la cola Bluetooth pertenecen a la actividad. */
@android.annotation.SuppressLint("ViewConstructor", "SetTextI18n")
internal class RemotePanel(context: Context, navigate: (Int) -> Unit,
                           pointer: (Int,Int,Int,Int) -> Unit) : ScrollView(context) {
    private val red = Color.rgb(229,61,73)
    private val dark = Color.rgb(10,10,11)
    private val gray = Color.rgb(40,40,45)
    private val muted = Color.rgb(191,191,199)
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        setPadding(dp(15),dp(6),dp(15),dp(10))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    // Mostrar el toque desde el primer instante, incluso dentro del ScrollView.
    override fun shouldDelayChildPressedState() = false
    private fun shape(fill: Int, radius: Int, edge: Int = 0) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (edge != 0) setStroke(dp(1),edge)
    }

    private fun row(height: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        column.addView(this,LinearLayout.LayoutParams(-1,dp(height)))
    }

    private fun LinearLayout.item(view: View, width: Int = 0, height: Int = -1) {
        addView(view,LinearLayout.LayoutParams(dp(width),if (height < 0) height else dp(height),
            if (width == 0) 1f else 0f))
    }

    private fun icon(res: Int, label: String, fill: Int = 0) = ImageButton(context).apply {
        setImageResource(res)
        contentDescription = label
        setPadding(0,0,0,0)
        val face = shape(fill,80,if (fill == 0) 0 else 0x32ffffff)
        background = RippleDrawable(ColorStateList.valueOf(0x44ffffff),face,shape(Color.WHITE,80))
        if (fill != 0) elevation = dp(4).toFloat()
        if (fill == gray) face.colors = intArrayOf(0xff38383e.toInt(),0xff1c1c20.toInt())
        if (fill == red) face.colors = intArrayOf(0xffff555f.toInt(),0xffcc1c34.toInt())
        highlight(if (fill == red) 0x50ffffff else 0x58ff374a)
    }

    // El halo se desvanece al soltar o cancelar. No intercepta gestos ni pulsaciones largas.
    private fun View.highlight(tint: Int, radius: Int = 80) {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        foreground = StateListDrawable().apply {
            setExitFadeDuration(210)
            addState(intArrayOf(android.R.attr.state_pressed),
                shape(tint,radius,0xccffffff.toInt()))
        }
    }

    private fun label(size: Int) = TextView(context).apply {
        textSize = size.toFloat()
        gravity = Gravity.CENTER
        setTextColor(muted)
    }

    val state = label(14).apply {
        highlight(0x58ff374a,24)
        text = "Conectar TV"
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff),null,shape(Color.WHITE,24))
    }
    val more = icon(R.drawable.ic_more,"Opciones")
    val wifi = icon(R.drawable.ic_wifi,"Comprobar WiFi de la TV")
    val sergio = icon(R.drawable.ic_sergio,"SergioFlix IA")
    val youtube = icon(R.drawable.ic_youtube,"YouTube")

    fun destination(isSergio: Boolean, isYoutube: Boolean) {
        for (view in listOf(sergio,youtube)) {
            val active = if (view === sergio) isSergio else isYoutube
            view.isSelected = active
            view.alpha = if (active) 1f else .6f
            // El fondo es compacto, pero cada icono conserva 48 dp de zona táctil.
            val thumb = shape(if (active) 0xff414147.toInt() else 0,18,if (active) 0x36ffffff else 0)
            view.background = RippleDrawable(ColorStateList.valueOf(0x44ffffff),
                InsetDrawable(thumb,dp(3),dp(9),dp(3),dp(9)),
                InsetDrawable(shape(Color.WHITE,18),dp(3),dp(9),dp(3),dp(9)))
        }
        val name = if (isSergio) "SergioFlix IA" else if (isYoutube) "YouTube" else "la TV"
        text.hint = if (isSergio) name else "Buscar en $name"
        search.contentDescription = "Buscar en $name"
    }
    val message = label(13).apply {
        maxLines = 3
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val text = EditText(context).apply {
        hint = "Buscar en la TV"
        setHintTextColor(muted)
        setTextColor(Color.WHITE)
        textSize = 16f
        setTypeface(typeface,Typeface.BOLD)
        setPadding(dp(8),0,dp(6),0)
        background = null
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // Una sola consulta para el teclado (Buscar), con dos líneas visuales dentro de la barra.
        setHorizontallyScrolling(false)
        maxLines = 2
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
        isSaveEnabled = false
    }
    val search = icon(R.drawable.ic_search,"Buscar en TV",red)
    val keyboard = icon(R.drawable.ic_kb,"Abrir teclado")
    val pad = Touchpad(context,navigate,pointer).apply { highlight(0x24ff374a,34) }
    val back = icon(R.drawable.ic_back,"Volver",gray)
    val mic = icon(R.drawable.ic_mic,"Dictar",red)
    val mode = icon(R.drawable.ic_mouse,"Usar mouse",gray)
    val less = icon(R.drawable.ic_minus,"Bajar volumen")
    val mute = icon(R.drawable.ic_speaker,"Silenciar o restaurar sonido")
    val moreVolume = icon(R.drawable.ic_plus,"Subir volumen")
    val arrows = listOf(
        icon(R.drawable.ic_up,"Arriba") to 82, icon(R.drawable.ic_down,"Abajo") to 81,
        icon(R.drawable.ic_left,"Izquierda") to 80, icon(R.drawable.ic_right,"Derecha") to 79
    )
    private val deck = FrameLayout(context)
    private val head = row(56)
    private val brand = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(R.drawable.ic_s_play)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val destinations = LinearLayout(context)
    private val field = row(64)
    private val hint = label(13)
    private val actions: LinearLayout
    private val volume: LinearLayout

    init {
        setBackgroundColor(dark)
        isVerticalScrollBarEnabled = false
        addView(column,LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL))
        head.item(brand,32,32)
        head.item(state)
        head.item(destinations,96,48)
        head.item(wifi,48,48)
        head.item(more,48)
        destinations.background = InsetDrawable(shape(0xff1e1e22.toInt(),18),0,dp(6),0,dp(6))
        destinations.setPadding(0,0,0,0)
        destinations.item(youtube)
        destinations.item(sergio)
        field.background = shape(0xff19191d.toInt(),24,0x36ffffff)
        field.setPadding(dp(4),0,dp(7),0)
        field.item(keyboard,48)
        field.item(text)
        field.item(search,50,50)
        column.addView(message,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(0,dp(10),0,dp(12))
        })
        deck.background = shape(gray,52,0x46ffffff).apply {
            colors = intArrayOf(0xff37373c.toInt(),0xff161619.toInt())
        }
        column.addView(deck,LinearLayout.LayoutParams(-1,dp(306)))
        deck.addView(pad,LayoutParams(-1,-1).apply {
            setMargins(dp(52),dp(52),dp(52),dp(52))
        })
        val sides = intArrayOf(Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, Gravity.START or Gravity.CENTER_VERTICAL,
            Gravity.END or Gravity.CENTER_VERTICAL)
        arrows.forEachIndexed { i, (view,code) ->
            deck.addView(view,LayoutParams(dp(if (i < 2) 124 else 52),dp(if (i < 2) 52 else 124),sides[i]))
            view.setOnClickListener { navigate(code) }
        }
        column.addView(hint,-1,dp(32))
        actions = row(94)
        actions.item(back,66,66)
        actions.item(Space(context))
        actions.item(mic,82,82)
        mic.scaleType = ImageView.ScaleType.FIT_CENTER
        mic.setPadding(dp(21),dp(21),dp(21),dp(21))
        actions.item(Space(context))
        actions.item(mode,66,66)
        volume = row(58)
        volume.background = shape(gray,30,0x36ffffff)
        volume.item(less)
        volume.item(mute)
        volume.item(moreVolume)
        column.requestFocus()

        // Reservar espacio real para la barra de gestos y el teclado en Android 15.
        if (Build.VERSION.SDK_INT >= 35) setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            insets
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val height = MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom
        brand.visibility = if (availableWidth < dp(350) && destinations.visibility == VISIBLE) GONE else VISIBLE
        val compact = height < dp(610)
        column.layoutParams.width = minOf(availableWidth,dp(438))
        // Reservar el espacio de escritura antes de calcular el tamaño del mando.
        val showPad = height >= dp(415)
        val showVolume = height >= dp(484) || height in dp(331)..dp(414)
        head.layoutParams.height = dp(if (compact) 48 else 56)
        deck.visibility = if (showPad) VISIBLE else GONE
        hint.visibility = if (compact) GONE else VISIBLE
        volume.visibility = if (showVolume) VISIBLE else GONE
        val reserved = if (compact) 255 + (if (showVolume) 65 else 0) else 368
        val side = minOf(column.layoutParams.width - dp(30),height - dp(reserved)).coerceAtLeast(dp(159))
        (deck.layoutParams as LinearLayout.LayoutParams).apply {
            this.height = side
            width = if (compact) side else -1
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val padSize = if (side < dp(208)) 16f else 24f
        pad.textSize = padSize
        actions.layoutParams.height = if (compact) dp(88) else (height - side -
            dp(286)).coerceIn(dp(94),dp(128))
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }

    fun showStop(stop: Boolean) {
        mic.setImageResource(if (stop) R.drawable.ic_stop else R.drawable.ic_mic)
        mic.contentDescription = if (stop) "Detener" else "Dictar"
    }

    fun showMode(tv: Boolean) {
        pad.tvMode = tv
        mode.setImageResource(if (tv) R.drawable.ic_mouse else R.drawable.ic_tv)
        mode.contentDescription = if (tv) "Mouse y escritura para navegador" else "YouTube con flechas y OK"
        mode.setColorFilter(if (tv) Color.WHITE else red)
        hint.text = if (tv) "Desliza para navegar · Toca para elegir" else "Mouse · Toca el icono de TV para usar OK"
    }
}
