package ir.morvarid.desk.data.repo

data class SyncSummary(
    val areas: Int = 0,
    val listings: Int = 0,
    val customers: Int = 0,
    val error: String? = null
) {
    val ok: Boolean get() = error == null
    val rows: Int get() = areas + listings + customers
}

/** Persisted sync bookkeeping, kept in SharedPreferences to stay off DataStore's typed surface. */
class SyncStore(private val context: android.content.Context) {
    private val prefs = context.getSharedPreferences("morvarid_sync", android.content.Context.MODE_PRIVATE)

    fun lastSyncAt(): Long = prefs.getLong("last_sync_at", 0L)

    fun markSynced(at: Long) {
        prefs.edit().putLong("last_sync_at", at).apply()
    }

    fun recordFailure(message: String) {
        prefs.edit().putString("last_error", message).apply()
    }

    fun lastError(): String? = prefs.getString("last_error", null)
}
