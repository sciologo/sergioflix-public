package cl.luna.remote

/** El perfil viaja completo con cada orden. Nunca se elige otra TV por estar encendida. */
internal data class TvTarget(val model: String, val ip: String, val name: String,
                             val size: Int, val bluetoothKey: String) {
    val label get() = "$name · $size″"
    fun usesFrameRemote(pin: String) = matches("QN43LS03AAGXZS") && pin.isNotBlank()
    fun matches(reported: String) = ip.isNotBlank() && model == reported

    companion object {
        fun profiles(muIp: String, frameIp: String): List<TvTarget> {
            // Conservar la clave de vinculación de las versiones anteriores para el MU6100.
            val mu = TvTarget("UN55MU6100",muIp,"MU6100",55,"host")
            val frame = TvTarget("QN43LS03AAGXZS",frameIp,"The Frame",43,"host_frame")
            return listOf(mu,frame).filter { it.ip.isNotEmpty() }.ifEmpty { listOf(mu) }
        }
    }
}
