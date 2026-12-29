package dev.pchub

import org.json.JSONObject

/** Checking is before the first answer. Stopping lasts from the shutdown order until the PC goes quiet. */
enum class Power { Checking, On, Waking, Stopping, Off }

/** A PC that you added. [id] is its network adapter's address, which never changes. */
data class SavedPc(
    val id: String,
    /** The name you chose. It starts as the computer name. */
    val name: String,
    /** The PC's own name in Windows. */
    val computer: String,
    val address: String,
    /** SHA-256 of the PC's SSH host key, so the app can tell it is talking to the right PC. */
    val hostKey: String,
    /** The shortcut that Windows App gave us for this PC. Null until you link it. */
    val shortcut: String? = null,
    /** The Remote Desktop certificate this PC showed last time. */
    val certificate: String? = null,
    /** The Windows username, to fill in when asking for the password. */
    val username: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("computer", computer).put("address", address).put("hostKey", hostKey).putOpt("shortcut", shortcut).putOpt("certificate", certificate).putOpt("username", username)

    companion object {
        fun fromJson(json: JSONObject) = SavedPc(
            json.getString("id"),
            json.getString("name"),
            // PCs saved before 29 December 2026 have only one name, which was the computer name.
            json.optString("computer").ifEmpty { json.getString("name") },
            json.getString("address"),
            json.getString("hostKey"),
            json.optString("shortcut").ifEmpty { null },
            json.optString("certificate").ifEmpty { null },
            json.optString("username").ifEmpty { null },
        )

        private val mac = Regex("[0-9A-F]{12}")
        private val ipv4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")
        private val sha256 = Regex("[A-Za-z0-9+/]{43}")

        /** Reads the QR code that tools/pc-setup.ps1 shows. Codes before PCHUB2 had no username. Returns null if it is any other code. */
        fun fromQr(text: String): SavedPc? {
            val parts = text.split("|")
            if (!(parts.size == 6 && parts[0] == "PCHUB2") && !(parts.size == 5 && parts[0] == "PCHUB1")) return null
            val (_, name, address, id, hostKey) = parts
            val numbers = ipv4.matchEntire(address)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
            if (name.isBlank() || numbers.any { it > 255 } || !mac.matches(id) || !sha256.matches(hostKey)) return null
            return SavedPc(id, name, name, address, hostKey, username = parts.getOrNull(5)?.ifBlank { null })
        }
    }
}

/** What the home screen shows for one PC. */
data class PcView(val id: String, val name: String, val computer: String, val power: Power, val status: String, val linked: Boolean, val signedIn: Boolean, val username: String)
