package io.github.chencu404.dongfang.data

import android.content.Context
import io.github.chencu404.dongfang.model.Periods
import io.github.chencu404.dongfang.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val settingsJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal class SettingsRepository(private val load: () -> String?, private val save: (String) -> Unit) {
    constructor(context: Context) : this(
        { context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("json", null) },
        { context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("json", it).apply() }
    )

    private val mutable = MutableStateFlow(read())
    val state = mutable.asStateFlow()

    init { Periods.custom = state.value.times }

    private fun read() = load()?.let { runCatching { settingsJson.decodeFromString<Settings>(it) }.getOrNull() }
        ?: Settings()

    @Synchronized
    fun edit(change: (Settings) -> Settings) {
        val next = change(mutable.value)
        save(settingsJson.encodeToString(next))
        // Course times are derived from the active plan, so it must be in place before anything redraws.
        Periods.custom = next.times
        mutable.value = next
    }
}
