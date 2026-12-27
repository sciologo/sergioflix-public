package cl.luna.remote

import java.text.Normalizer

/**
 * Solo conoce lo que Luna envió, no puede leer el campo de la TV. El cursor remoto
 * queda al final. Ante una corrección se reemplaza solo desde la primera diferencia.
 * El siguiente paso se calcula al soltar la tecla para descartar ediciones pendientes
 * que el usuario ya cambió mientras el enlace estaba ocupado.
 */
internal class LiveText {
    private var sent = ""
    private var desired = ""
    private var spanish = true
    var submit = false
        private set

    fun edit(raw: String, latam: Boolean, enter: Boolean = false) {
        val next = Normalizer.normalize(raw, Normalizer.Form.NFC).replace(Regex("\\s"), " ")
        require(next.length <= 200) { "Usa hasta 200 caracteres." }
        Hid.characters(next, latam) // Validar antes de borrar o enviar nada.
        desired = next
        spanish = latam
        submit = enter
    }

    fun next(): List<ByteArray>? {
        if (sent != desired) {
            if (!desired.startsWith(sent)) {
                sent = sent.dropLast(1)
                return listOf(Hid.key(Hid.BACKSPACE))
            }
            val c = desired[sent.length]
            sent += c
            return Hid.characters(c.toString(), spanish)
        }
        if (!submit) return null
        reset()
        return listOf(Hid.key(Hid.ENTER))
    }

    fun reset() {
        sent = ""
        desired = ""
        submit = false
    }
}
