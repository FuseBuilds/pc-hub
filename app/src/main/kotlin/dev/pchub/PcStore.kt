package dev.pchub

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray

/** Keeps the list of PCs on the phone. It holds no passwords. Those are in [SignIns]. */
class PcStore(context: Context) {
    private val file = context.getSharedPreferences("pcs", Context.MODE_PRIVATE)

    fun load(): List<SavedPc> {
        val saved = JSONArray(file.getString("list", "[]"))
        return List(saved.length()) { SavedPc.fromJson(saved.getJSONObject(it)) }
    }

    fun save(pcs: List<SavedPc>) = file.edit { putString("list", JSONArray(pcs.map(SavedPc::toJson)).toString()) }
}
