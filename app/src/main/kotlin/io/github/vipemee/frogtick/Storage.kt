package io.github.vipemee.frogtick

import android.content.Context

/** Every tunable value (same rule as HopMap: a setting, not a constant). */
enum class Setting(val label: Int, val def: Int, val min: Int, val max: Int) {
    SYNC_SCREEN_S(R.string.set_sync_screen, 15, 3, 3600),
    SYNC_BACKGROUND_MIN(R.string.set_sync_background, 30, 15, 1440),
    HTTP_TIMEOUT_S(R.string.set_timeout, 20, 5, 300),
    SUGGESTIONS(R.string.set_suggestions, 5, 0, 30),
    EXPORT_ITERATIONS(R.string.set_iterations, 600_000, 100_000, 10_000_000),
    PASSPHRASE_MIN(R.string.set_passphrase_min, 8, 4, 64),
    LOGIN_POLL_S(R.string.set_login_poll, 2, 1, 60),
    LOGIN_ATTEMPTS(R.string.set_login_attempts, 90, 5, 1000),
    IMPORT_MAX_KB(R.string.set_import_max, 512, 16, 8192),
    UNDO_S(R.string.set_undo, 6, 2, 60),
    LOG_MAX_KB(R.string.set_log_max, 512, 32, 4096);

    fun get(context: Context): Int = prefs(context).getInt(name, def).coerceIn(min, max)

    fun set(context: Context, value: Int) = prefs(context).edit().putInt(name, value.coerceIn(min, max)).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
}
