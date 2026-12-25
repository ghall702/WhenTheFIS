package uk.georgehall.whenthefis.core

/**
 * Server feature switches that change how data is shown everywhere (set from SessionStore at start-up and
 * from GET /config). Defaults match an older server, so the same APK works against either.
 */
object ServerFlags {
    /** 1.10.0 turns categories off: no pickers, filters, chips, colours or grouping by category. */
    @Volatile var categories: Boolean = true
    /** 1.10.0: "Both" is never offered (old data still shows, under Household). */
    @Volatile var both: Boolean = true

    fun load(store: SessionStore) { categories = store.categoriesOn; both = store.bothOn }
}

/** Reads one flag from the /config `features` JSON; [default] when absent or unreadable (an older server). */
fun featureFlag(featuresJson: String?, name: String, default: Boolean): Boolean {
    val raw = featuresJson ?: return default
    val o = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonObject }.getOrNull() ?: return default
    return (o[name] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: default
}
