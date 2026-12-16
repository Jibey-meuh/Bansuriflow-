package com.bansuriflow.data

import android.content.Context
import com.bansuriflow.core.FluteConfig
import com.bansuriflow.core.SampleScores
import com.bansuriflow.core.Score
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Un profil : chacun a sa flûte, ses partitions, ses sons et sa progression. */
@Serializable
data class Profile(val id: String, val name: String)

/** Sauvegarde locale (sur le téléphone) de la flûte, des partitions et des réglages, au format JSON. */
class Storage(context: Context) {
    private val prefs = context.getSharedPreferences("bansuriflow", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    private inline fun <reified T> load(key: String, default: () -> T): T =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default()

    private inline fun <reified T> save(key: String, value: T) =
        prefs.edit().putString(key, json.encodeToString(value)).apply()

    // ---------- Profils ----------
    fun loadProfiles(): List<Profile> = load("profiles") { listOf(Profile("default", "Moi")) }.ifEmpty { listOf(Profile("default", "Moi")) }
    fun saveProfiles(l: List<Profile>) = save("profiles", l)
    /** Profil actif : les données « par profil » sont rangées sous une clé qui lui est propre. */
    var profile: String = prefs.getString("activeProfile", null) ?: "default"
        set(v) { field = v; prefs.edit().putString("activeProfile", v).apply() }
    private fun k(key: String, id: String = profile) = if (id == "default") key else "p_${id}_$key"

    /** Efface toutes les données d'un profil. */
    fun deleteProfileData(id: String) {
        prefs.edit().apply { listOf("flute", "scores", "progress", "extraTunes").forEach { remove(k(it, id)) } }.apply()
    }
    /** Prépare un nouveau profil avec cette flûte et ces partitions. */
    fun initProfile(id: String, flute: FluteConfig, scores: List<Score>) {
        prefs.edit().putString(k("flute", id), json.encodeToString(flute)).putString(k("scores", id), json.encodeToString(scores)).apply()
    }

    fun loadFlute(): FluteConfig = load(k("flute")) { FluteConfig() }
    fun saveFlute(c: FluteConfig) = save(k("flute"), c)

    fun loadScores(): List<Score> = load(k("scores")) { SampleScores.all }

    fun loadProgress(): com.bansuriflow.core.ProgressData = load(k("progress")) { com.bansuriflow.core.ProgressData() }
    fun saveProgress(p: com.bansuriflow.core.ProgressData) = save(k("progress"), p)

    /** Airs faciles trouvés en ligne (écrits avec Sa = Do). */
    fun loadExtraTunes(): List<Score> = load(k("extraTunes")) { emptyList<Score>() }
    fun saveExtraTunes(l: List<Score>) = save(k("extraTunes"), l)
    fun saveScores(s: List<Score>) = save(k("scores"), s)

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
