package com.bansuriflow.core

import kotlinx.serialization.Serializable
import kotlin.math.pow

@Serializable
enum class HoleState { OPEN, HALF, CLOSED }

@Serializable
enum class Breath(val label: String) { NORMAL("souffle normal"), STRONG("souffle fort") }

/**
 * Un doigté : l'état de chaque trou (trou 1 = le plus proche de l'embouchure)
 * et la note qu'il produit.
 * [centsOffset] permet d'ajuster la justesse réelle de VOTRE flûte pour ce doigté
 * (ex. +12 si la note sort un peu haute). Rempli à la main ou par l'étalonnage.
 */
@Serializable
data class Fingering(
    val holes: List<HoleState>,
    val swara: Swara,
    val octave: Int,
    val breath: Breath = Breath.NORMAL,
    val centsOffset: Int = 0,
) {
    /** Écart en demi-tons depuis Sa médium. */
    val semitonesFromSa: Int get() = swara.semitone + 12 * octave
}

/**
 * Tout ce qui décrit votre flûte. Entièrement modifiable dans l'écran "Ma flûte".
 *
 * [saMidi] : note MIDI du Sa médium (la "tonalité" de la bansuri). Une bansuri "en Mi" médium = Mi4 = 64.
 * [saCents] : réglage fin de la tonalité, en cents (100 cents = 1 demi-ton).
 * [a4Hz] : diapason de référence (440 Hz en général).
 */
@Serializable
data class FluteConfig(
    val name: String = "Ma bansuri",
    val holeCount: Int = 7,
    val saMidi: Int = 64,
    val saCents: Int = 0,
    val a4Hz: Double = 440.0,
    val fingerings: List<Fingering> = DefaultFingerings.forHoles(7),
) {
    /** Fréquence du Sa médium en Hz. */
    val saHz: Double get() = a4Hz * 2.0.pow((saMidi - 69 + saCents / 100.0) / 12.0)

    /** Fréquence attendue pour un doigté, en tenant compte de son réglage fin. */
    fun expectedHz(f: Fingering): Double =
        saHz * 2.0.pow((f.semitonesFromSa * 100 + f.centsOffset) / 1200.0)

    /**
     * Doigté de cette note, ou à défaut celui de la note la plus proche sur la flûte
     * (au demi-ton le plus proche, souffle normal de préférence). Null seulement si aucun doigté n'existe.
     */
    fun nearestFingering(swara: Swara, octave: Int): Fingering? = fingeringFor(swara, octave) ?: run {
        val target = swara.semitone + 12 * octave
        // Même note à une autre octave d'abord (c'est le même doigté, souffle différent)
        fingerings.filter { it.swara == swara }.minByOrNull { kotlin.math.abs(it.octave - octave) * 10 + (if (it.breath == Breath.STRONG) 1 else 0) }
            ?.let { return@run it }
        fingerings.minByOrNull { kotlin.math.abs(it.semitonesFromSa - target) * 10 + (if (it.breath == Breath.STRONG) 1 else 0) }
    }

    fun fingeringFor(swara: Swara, octave: Int): Fingering? =
        fingerings.firstOrNull { it.swara == swara && it.octave == octave }

    /** Change le nombre de trous en adaptant les doigtés existants (ajoute/retire des trous en bas). */
    fun withHoleCount(n: Int): FluteConfig {
        require(n in 1..12)
        val fixed = fingerings.map { f ->
            val h = if (f.holes.size >= n) f.holes.take(n) else f.holes + List(n - f.holes.size) { HoleState.CLOSED }
            f.copy(holes = h)
        }
        return copy(holeCount = n, fingerings = fixed)
    }
}

/**
 * Doigtés de départ, les plus courants sur une bansuri.
 * Ce sont des valeurs de départ : chaque flûte est différente, tout se modifie dans l'app.
 * Avec 6 trous, Sa = 3 trous du haut bouchés. Le 7e trou (petit doigt) permet de descendre au Ma grave.
 */
object DefaultFingerings {
    private fun parse(s: String): List<HoleState> = s.map {
        when (it) {
            'X' -> HoleState.CLOSED
            'H' -> HoleState.HALF
            else -> HoleState.OPEN
        }
    }

    // Motifs pour 7 trous (X = bouché, H = à moitié, O = ouvert)
    private val base7 = listOf(
        Triple("XXXXXXX", Swara.MA, Octave.MANDRA),
        Triple("XXXXXXO", Swara.PA, Octave.MANDRA),
        Triple("XXXXHOO", Swara.DHA_KOMAL, Octave.MANDRA),
        Triple("XXXXXOO", Swara.DHA, Octave.MANDRA),
        Triple("XXXHOOO", Swara.NI_KOMAL, Octave.MANDRA),
        Triple("XXXXOOO", Swara.NI, Octave.MANDRA),
        Triple("XXXOOOO", Swara.SA, Octave.MADHYA),
        Triple("XXHOOOO", Swara.RE_KOMAL, Octave.MADHYA),
        Triple("XXOOOOO", Swara.RE, Octave.MADHYA),
        Triple("XHOOOOO", Swara.GA_KOMAL, Octave.MADHYA),
        Triple("XOOOOOO", Swara.GA, Octave.MADHYA),
        Triple("HOOOOOO", Swara.MA, Octave.MADHYA),
        Triple("OOOOOOO", Swara.MA_TIVRA, Octave.MADHYA),
    )

    // Notes obtenues en soufflant plus fort (octave au-dessus des doigtés graves)
    private val strong7 = listOf(
        Triple("XXXXXXO", Swara.PA, Octave.MADHYA),
        Triple("XXXXXOO", Swara.DHA, Octave.MADHYA),
        Triple("XXXHOOO", Swara.NI_KOMAL, Octave.MADHYA),
        Triple("XXXXOOO", Swara.NI, Octave.MADHYA),
        Triple("XXXOOOO", Swara.SA, Octave.TAR),
        Triple("XXOOOOO", Swara.RE, Octave.TAR),
        Triple("XOOOOOO", Swara.GA, Octave.TAR),
        Triple("HOOOOOO", Swara.MA, Octave.TAR),
    )

    fun forHoles(n: Int): List<Fingering> {
        val all = base7.map { (p, s, o) -> Fingering(parse(p), s, o, Breath.NORMAL) } +
            strong7.map { (p, s, o) -> Fingering(parse(p), s, o, Breath.STRONG) }
        // Pour moins de 7 trous, on retire les trous du bas : le Ma grave (petit doigt) disparaît.
        return all
            .filterNot { n < 7 && it.swara == Swara.MA && it.octave == Octave.MANDRA }
            .map { f ->
                val h = if (n >= f.holes.size) f.holes + List(n - f.holes.size) { HoleState.OPEN } else f.holes.take(n)
                f.copy(holes = h)
            }
    }
}
