package cl.luna.remote

/** Una respuesta HTTP solo confirma búsquedas. El mando requiere su propio enlace. */
internal enum class LinkState(val color: Int, val label: String) {
    READY(0xff64d9ac.toInt(),"Mando conectado"),
    PARTIAL(0xffffc857.toInt(),"Conexión parcial · Reconectar"),
    OFFLINE(0xffff5664.toInt(),"Sin conexión · Reconectar");

    companion object {
        fun resolve(online: Boolean?, frame: Boolean, channel: Boolean,
                    bluetooth: Boolean, bluetoothVolume: Boolean): LinkState {
            val navigation = if (frame) channel else bluetooth
            return when {
                online == true && navigation && (!bluetoothVolume || bluetooth) -> READY
                online == false && !navigation && !bluetooth -> OFFLINE
                else -> PARTIAL
            }
        }
    }
}
