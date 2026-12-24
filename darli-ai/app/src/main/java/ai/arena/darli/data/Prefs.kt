package ai.arena.darli.data

import android.content.Context
import ai.arena.darli.api.ProviderCfg

/**
 * SharedPreferences-backed provider configuration.
 * Keys are stored PER provider so switching keeps both keys/models.
 */
object Prefs {

    /** id to (display label, default base URL) */
    val PRESETS: Map<String, Pair<String, String>> = linkedMapOf(
        "fm" to ("FreeModel" to "https://freemodel.in/v1"),
        "am" to ("AnyModel" to "https://anymodel.in/v1")
    )

    private fun sp(c: Context) = c.getSharedPreferences("darli", Context.MODE_PRIVATE)
    private fun put(c: Context, k: String, v: String) {
        sp(c).edit().putString(k, v).apply()
    }

    private fun get(c: Context, k: String, def: String = "") =
        sp(c).getString(k, def) ?: def

    fun active(c: Context): String = get(c, "active", "fm")
    fun setActive(c: Context, id: String) = put(c, "active", id)

    fun urlOf(c: Context, id: String): String =
        get(c, "url_$id", PRESETS[id]?.second ?: "")

    fun setUrlOf(c: Context, id: String, v: String) = put(c, "url_$id", v)

    fun keyOf(c: Context, id: String): String = get(c, "key_$id")
    fun setKeyOf(c: Context, id: String, v: String) = put(c, "key_$id", v)

    fun modelOf(c: Context, id: String): String = get(c, "model_$id")
    fun setModelOf(c: Context, id: String, v: String) = put(c, "model_$id", v)

    fun baseUrl(c: Context): String = urlOf(c, active(c))
    fun setBaseUrl(c: Context, v: String) = setUrlOf(c, active(c), v)

    fun model(c: Context): String = modelOf(c, active(c))
    fun setModel(c: Context, v: String) = setModelOf(c, active(c), v)

    fun label(c: Context): String = PRESETS[active(c)]?.first ?: active(c)

    fun cfg(c: Context): ProviderCfg =
        ProviderCfg(active(c), label(c), baseUrl(c), keyOf(c, active(c)))
}
