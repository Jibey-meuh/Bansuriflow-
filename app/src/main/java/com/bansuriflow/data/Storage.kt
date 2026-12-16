package com.bansuriflow.data

import android.content.Context
import com.bansuriflow.core.FluteConfig
import com.bansuriflow.core.SampleScores
import com.bansuriflow.core.Score
import kotlinx.serialization.json.Json

/** Sauvegarde locale (sur le téléphone) de la flûte, des partitions et des réglages, au format JSON. */
class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("bansuriflow", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    private inline fun <reified T> load(key: String, default: () -> T): T =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default()

    private inline fun <reified T> save(key: String, value: T) =
        prefs.edit().putString(key, json.encodeToString(value)).apply()

    fun loadFlute(): FluteConfig = load("flute") { FluteConfig() }
    fun saveFlute(c: FluteConfig) = save("flute", c)

    fun loadScores(): List<Score> = load("scores") { SampleScores.all }

    fun loadProgress(): com.bansuriflow.core.ProgressData = load("progress") { com.bansuriflow.core.ProgressData() }
    fun saveProgress(p: com.bansuriflow.core.ProgressData) = save("progress", p)

    /** Airs faciles trouvés en ligne (écrits avec Sa = Do). */
    fun loadExtraTunes(): List<Score> = load("extraTunes") { emptyList<Score>() }
    fun saveExtraTunes(l: List<Score>) = save("extraTunes", l)
    fun saveScores(s: List<Score>) = save("scores", s)

    fun loadSettings(): AppSettings = load("settings") { AppSettings() }.let { s ->
        // Anciennes versions : une couleur changée à la main reste la vôtre
        if (s.customLanes.isNotEmpty()) s
        else s.copy(customLanes = s.laneColors.indices.filter { s.laneColors[it] != AppSettings.DEFAULT_COLORS.getOrNull(it) }.toSet())
    }
    fun saveSettings(s: AppSettings) = save("settings", s)

    /** Export / import de la configuration de la flûte (pour la partager ou la sauvegarder). */
    fun exportFlute(c: FluteConfig): String = Json { prettyPrint = true; encodeDefaults = true }.encodeToString(c)
    fun importFlute(text: String): FluteConfig = json.decodeFromString(text)
}
