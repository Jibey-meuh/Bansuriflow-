package com.bansuriflow.data

import com.bansuriflow.core.NoteNaming
import kotlinx.serialization.Serializable

@Serializable
enum class Accompaniment(val label: String) {
    NONE("Pas de son"),
    SYNTH("Son de flûte"),
    SAMPLES("Mes enregistrements"),
}

/** Réglages généraux de l'application (écran "Réglages"). */
@Serializable
data class AppSettings(
    val naming: NoteNaming = NoteNaming.SARGAM,
    /** Une couleur par colonne : Sa, Re, Ga, Ma, Pa, Dha, Ni (format 0xAARRGGBB). */
    val laneColors: List<Long> = DEFAULT_COLORS,
    /** Volume minimum pour qu'un son soit analysé (évite de réagir au bruit). */
    val minRms: Double = 0.01,
    /** Écart de justesse toléré pour reconnaître une note, en cents. */
    val toleranceCents: Int = 40,
    /** Hauteur d'un temps dans la partition défilante, en dp (plus grand = défile plus vite). */
    val pixelsPerBeat: Int = 110,
    val showFingeringsInPlay: Boolean = true,
    /** Métronome pendant le jeu. */
    val metronomeOn: Boolean = false,
    val metronomeVolume: Float = 0.6f,
    /** Son qui accompagne la partition : aucun, flûte synthétisée, ou vos enregistrements. */
    val accompaniment: Accompaniment = Accompaniment.NONE,
    val accompanimentVolume: Float = 0.6f,
    /** Nombre de temps par mesure (lignes de mesure + accent du métronome). */
    val beatsPerBar: Int = 4,
    /** Clé gratuite Google AI Studio, pour lire les photos de partitions. Reste sur le téléphone. */
    val geminiApiKey: String = "",
    /** Modèle Gemini utilisé (gratuit). */
    val aiModel: String = "gemini-3.5-flash",
) {
    companion object {
        val DEFAULT_COLORS = listOf(
            0xFFE53935, // Sa  rouge
            0xFFFB8C00, // Re  orange
            0xFFFDD835, // Ga  jaune
            0xFF43A047, // Ma  vert
            0xFF00ACC1, // Pa  turquoise
            0xFF1E88E5, // Dha bleu
            0xFF8E24AA, // Ni  violet
        )
        /** Couleurs proposées quand on touche une pastille pour la changer. */
        val PALETTE = DEFAULT_COLORS + listOf(0xFFD81B60, 0xFF6D4C41, 0xFF546E7A, 0xFFFFFFFF, 0xFF7CB342)
    }
}
