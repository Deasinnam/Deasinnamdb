package com.duetroom.app

import android.content.Context
import android.content.SharedPreferences

/** Server URL, token and notification bookkeeping, private to this app. */
object Prefs {
    private fun sp(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("duetroom", Context.MODE_PRIVATE)

    fun api(ctx: Context): DuetApi? {
        val p = sp(ctx)
        val url = p.getString("base_url", null) ?: return null
        val token = p.getString("token", null) ?: return null
        return DuetApi(url, token)
    }

    fun me(ctx: Context): Participant? =
        sp(ctx).getString("me", null)?.let { runCatching { AppJson.decodeFromString<Participant>(it) }.getOrNull() }

    fun save(ctx: Context, baseUrl: String, token: String, me: Participant) {
        sp(ctx).edit()
            .putString("base_url", baseUrl.trim().trimEnd('/'))
            .putString("token", token.trim())
            .putString("me", AppJson.encodeToString(Participant.serializer(), me))
            .apply()
    }

    fun saveMe(ctx: Context, me: Participant) {
        sp(ctx).edit().putString("me", AppJson.encodeToString(Participant.serializer(), me)).apply()
    }

    fun clear(ctx: Context) {
        // Keep the server URL so signing back in only needs a token.
        sp(ctx).edit().remove("token").remove("me").apply()
    }

    /** Message count already seen for a room; -1 when never recorded. */
    fun seenCount(ctx: Context, roomId: String): Int = sp(ctx).getInt("seen_$roomId", -1)

    fun setSeen(ctx: Context, roomId: String, count: Int) {
        sp(ctx).edit().putInt("seen_$roomId", count).apply()
    }

    fun lastBaseUrl(ctx: Context): String = sp(ctx).getString("base_url", "") ?: ""
}
