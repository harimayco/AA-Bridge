package dev.caraalink.mml

/**
 * A `vnccmd:` connection command, e.g. `vnccmd:v=1;t=L;p=5900` or `vnccmd:v=1;t=AAP`.
 *
 * Reverse-engineered from MM-Link 1.3.0 (`AbstractC0354mi` / `C0332li`): fields are `k=v`
 * separated by `;`, the first field must be `v=1`, type `t` is 1..16 chars of `[A-Z0-9_]`.
 * See docs/mm-link-plan.md section 1.8. Clean-room: format only, no code copied.
 */
data class MmlCommand(val type: String, val fields: Map<String, String> = emptyMap()) {

    fun format(): String = buildString {
        append("vnccmd:v=1;t=").append(type)
        for ((k, v) in fields) {
            if (k == "v" || k == "t") continue
            append(';').append(k).append('=').append(v)
        }
    }

    companion object {
        private val FIELD = Regex("^[A-Za-z0-9\\\$_.+!*'(),=]+$")
        private val TYPE = Regex("^[A-Z0-9_]{1,16}$")

        fun parse(raw: String): MmlCommand? {
            val s = raw.trim()
            if (!s.startsWith("vnccmd:")) return null
            val body = s.substring(7)
            if (body.isEmpty()) return null
            var type: String? = null
            var sawVersion = false
            val fields = LinkedHashMap<String, String>()
            for (part in body.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) return null
                val k = part.substring(0, eq)
                val v = part.substring(eq + 1)
                if (k == "v") {
                    if (v != "1" || sawVersion || fields.isNotEmpty() || type != null) return null
                    sawVersion = true
                } else if (k == "t") {
                    if (k in fields || type != null || !TYPE.matches(v)) return null
                    type = v
                } else {
                    if (!FIELD.matches(k) || !FIELD.matches(v)) return null
                    if (fields.containsKey(k)) return null
                    fields[k] = v
                }
            }
            if (!sawVersion) return null
            return type?.let { MmlCommand(it, fields) }
        }

        fun listen(port: Int) = MmlCommand("L", mapOf("p" to port.toString()))
        fun connect(host: String, port: Int) = MmlCommand("C", mapOf("a" to host, "p" to port.toString()))
        fun accessory() = MmlCommand("AAP")
        fun usbTether() = MmlCommand("USB")
    }
}
