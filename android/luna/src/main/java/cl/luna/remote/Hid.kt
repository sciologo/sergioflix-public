package cl.luna.remote

import java.text.Normalizer

/** HID clásico. Android recibe por separado el identificador y los bytes del informe. */
internal object Hid {
    const val KEYBOARD = 1
    const val MOUSE = 2
    const val MEDIA = 3
    const val MUTE = 1
    const val LOUDER = 2
    const val QUIETER = 4
    const val ENTER = 40
    const val BACKSPACE = 42

    // El MU6100 interpreta Backspace como Volver en YouTube. En ese perfil
    // las correcciones se hacen en el celular antes del envío por frase.
    enum class InputMode(val title: String) {
        YOUTUBE("YouTube · editar aquí"), LIVE("En vivo"), PHRASE("Por frase");
        val sendChanges get() = this == LIVE
        fun allows(code: Int) = this != YOUTUBE || code != BACKSPACE
    }

    // Separar la tecla de su liberación y dejar tiempo para las sugerencias.
    enum class Pace(val title: String, val press: Long, val gap: Long) {
        TV("TV", 48, 82), SLOW("Lento", 65, 165), FAST("Rápido", 22, 22),
        YOUTUBE("YouTube", 85, 265);

        fun rest(current: ByteArray, next: ByteArray?): Long = when {
            next == null -> 0
            this == YOUTUBE && next[2].toInt() == ENTER -> 750
            this == YOUTUBE && current[2].toInt() == 44 -> 550
            this == YOUTUBE && next[2].toInt() == 44 -> 425
            next[2].toInt() == ENTER -> if (this == FAST) 160 else 420
            this == FAST -> gap
            current[2] == next[2] || current[2].toInt() == 44 -> gap + 65
            else -> gap
        }
    }

    /** Un informe mantiene su estado hasta la siguiente transición. */
    data class Frame(val bytes: ByteArray, val waitMs: Long)

    fun frames(keys: List<ByteArray>, pace: Pace): List<Frame> = buildList {
        keys.forEachIndexed { index, current ->
            // En YouTube, pulsar Shift/AltGr antes de la letra y soltarlo después,
            // como en un teclado físico. Nunca duplicar una letra a ciegas.
            val modifier = if (pace == Pace.YOUTUBE && current[0].toInt() != 0)
                current.copyOf().also { it[2] = 0 } else null
            if (modifier != null) add(Frame(modifier, 60))
            add(Frame(current, pace.press))
            if (modifier != null) add(Frame(modifier, 45))
            add(Frame(key(), pace.rest(current, keys.getOrNull(index + 1))))
        }
    }

    // Las apps de TV pueden aceptar las flechas aunque no dibujen el puntero.
    // Se ejecuta una sola acción al soltar, sin repetir mientras se desliza.
    fun navigation(dx: Float, dy: Float, durationMs: Long): Int? {
        val horizontal = kotlin.math.abs(dx)
        val vertical = kotlin.math.abs(dy)
        if (maxOf(horizontal, vertical) < 8) return if (durationMs >= 600) 41 else ENTER
        if (maxOf(horizontal, vertical) < 22) return null
        return if (horizontal > vertical) {
            if (dx > 0) 79 else 80
        } else if (dy > 0) 81 else 82
    }
    val descriptor = intArrayOf(
        // Teclado estándar de ocho bytes, con LED de bloqueo como salida.
        0x05,1, 0x09,6, 0xA1,1, 0x85,KEYBOARD, 0x05,7,
        0x19,0xE0, 0x29,0xE7, 0x15,0, 0x25,1, 0x75,1, 0x95,8, 0x81,2,
        0x95,1, 0x75,8, 0x81,1,
        0x05,8, 0x19,1, 0x29,5, 0x95,5, 0x75,1, 0x91,2,
        0x95,1, 0x75,3, 0x91,1,
        0x05,7, 0x19,0, 0x29,0x65, 0x15,0, 0x25,0x65, 0x95,6, 0x75,8, 0x81,0, 0xC0,
        // Mouse de tres botones, desplazamientos relativos X/Y y rueda.
        0x05,1, 0x09,2, 0xA1,1, 0x85,MOUSE, 0x09,1, 0xA1,0,
        0x05,9, 0x19,1, 0x29,3, 0x15,0, 0x25,1, 0x95,3, 0x75,1, 0x81,2,
        0x95,1, 0x75,5, 0x81,1,
        0x05,1, 0x09,0x30, 0x09,0x31, 0x09,0x38, 0x15,0x81, 0x25,127,
        0x75,8, 0x95,3, 0x81,6, 0xC0, 0xC0,
        // Página Consumer, informe independiente de silencio, subir y bajar volumen.
        0x05,12, 0x09,1, 0xA1,1, 0x85,MEDIA, 0x15,0, 0x25,1,
        0x09,0xE2, 0x09,0xE9, 0x09,0xEA, 0x75,1, 0x95,3, 0x81,2,
        0x75,5, 0x95,1, 0x81,1, 0xC0
    ).map { it.toByte() }.toByteArray()

    fun key(code: Int = 0, shift: Boolean = false, altGr: Boolean = false) =
        byteArrayOf(if (shift) 2 else if (altGr) 64 else 0, 0, code.toByte(), 0, 0, 0, 0, 0)

    private fun delta(n: Int) = n.coerceIn(-127,127).toByte()
    fun mouse(buttons: Int = 0, x: Int = 0, y: Int = 0, wheel: Int = 0) =
        byteArrayOf((buttons and 7).toByte(), delta(x), delta(y), delta(wheel))

    // El host interpreta posiciones físicas. Se elige la distribución de la TV.
    private fun letter(c: Char, spanish: Boolean): ByteArray {
        val lower = c.lowercaseChar()
        if (lower in 'a'..'z') return key(4 + (lower - 'a'), c.isUpperCase())
        if (c in '0'..'9') return key(if (c == '0') 39 else 30 + (c - '1'))
        if (c == ' ') return key(44)
        if (spanish) {
            if (lower == 'ñ') return key(51, c.isUpperCase())
            if (c == '@') return key(20, altGr = true)
        }
        val plain = if (spanish) "1234567890'¿´+}ñ{ |,.-" else "1234567890-=[]\\ ;'`,./"
        val shifted = if (spanish) "!\"#$%&/()=?¡¨*]Ñ[ °;:_" else "!@#$%^&*()_+{}| :\"~<>?"
        val index = plain.indexOf(c).takeIf { it >= 0 } ?: shifted.indexOf(c)
        require(index >= 0) { "No se puede escribir «$c» con esta distribución." }
        return key(if (index < 10) 30 + index else 45 + index - 10, c in shifted)
    }

    /** Validar la consulta completa antes de enviar la primera tecla. */
    fun encode(raw: String, spanish: Boolean, enter: Boolean): List<ByteArray> {
        val value = Normalizer.normalize(raw, Normalizer.Form.NFC).replace(Regex("\\s+"), " ").trim()
        require(value.length in 1..200) { "Usa de 1 a 200 caracteres." }
        return characters(value, spanish) + if (enter) listOf(key(ENTER)) else emptyList()
    }

    // En vivo hay que preservar incluso un espacio aislado al final de la consulta.
    fun characters(value: String, spanish: Boolean): List<ByteArray> {
        val output = mutableListOf<ByteArray>()
        for (c in value) {
            val accent = "áéíóúüÁÉÍÓÚÜ".indexOf(c)
            if (accent >= 0 && spanish) {
                output.add(key(47, shift = accent % 6 == 5))
                output.add(letter("aeiouuAEIOUU"[accent], true))
            } else {
                output.add(letter(c, spanish))
                if (spanish && c in "´¨") output.add(key(44))
            }
        }
        return output
    }
}
