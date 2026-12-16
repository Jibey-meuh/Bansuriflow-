package com.bansuriflow.core

import kotlin.math.roundToInt

/**
 * Enregistrement « trou par trou » : on part de tous les trous bouchés,
 * puis on ouvre un trou de plus à chaque étape, du bas (pied de la flûte) vers l'embouchure.
 */
object HoleByHole {
    /** Les doigtés à parcourir : n+1 étapes pour une flûte à n trous. */
    fun steps(holeCount: Int): List<List<HoleState>> =
        (0..holeCount).map { open -> List(holeCount) { i -> if (i < holeCount - open) HoleState.CLOSED else HoleState.OPEN } }

    /** Note la plus proche d'une fréquence mesurée, avec l'écart en cents (= ajustement). */
    fun measure(flute: FluteConfig, hz: Double, holes: List<HoleState>, breath: Breath = Breath.NORMAL): Fingering {
        val semis = NoteMatcher.centsBetween(hz, flute.saHz) / 100.0
        val n = semis.roundToInt()
        return Fingering(
            holes = holes,
            swara = Swara.fromSemitone(n),
            octave = Math.floorDiv(n, 12),
            breath = breath,
            centsOffset = ((semis - n) * 100).roundToInt(),
        )
    }

    /** Met à jour le doigté qui a ces trous (et ce souffle), ou l'ajoute s'il n'existe pas encore. */
    fun applyTo(flute: FluteConfig, measured: Fingering): Pair<FluteConfig, Boolean> {
        val i = flute.fingerings.indexOfFirst { it.holes == measured.holes && it.breath == measured.breath }
        return if (i >= 0) {
            flute.copy(fingerings = flute.fingerings.toMutableList().also { it[i] = measured }) to false
        } else {
            flute.copy(fingerings = flute.fingerings + measured) to true
        }
    }
}
