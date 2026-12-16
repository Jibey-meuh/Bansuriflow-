package com.bansuriflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bansuriflow.core.HoleState
import com.bansuriflow.core.NoteMatcher
import com.bansuriflow.core.NoteNames
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class GuidePhase { WAIT, RECORD, SAVED }

/** Écart maximal (en cents) entre la note entendue et la note attendue pour la reconnaître. */
private const val GUIDE_WINDOW_CENTS = 80.0
/** Temps pendant lequel la note doit être tenue juste avant que l'enregistrement démarre. */
private const val GUIDE_STEADY_MS = 600L

/**
 * Enregistrement guidé : l'app montre les doigtés un par un, attend que vous jouiez la note,
 * puis l'enregistre 10 s et retient sa justesse réelle (étalonnage) dans vos notes.
 */
@Composable
fun GuidedRecordingDialog(vm: AppViewModel, onClose: () -> Unit) {
    val flute by vm.flute.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val bc = LocalBansuri.current

    var step by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(GuidePhase.WAIT) }
    var message by remember { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(10) }
    var steady by remember { mutableStateOf(0f) }   // 0..1 : depuis combien de temps la bonne note est tenue
    var saved by remember { mutableIntStateOf(0) }

    val fingerings = flute.fingerings
    val total = fingerings.size
    val finished = step >= total
    val f = fingerings.getOrNull(step)

    DisposableEffect(Unit) {
        vm.startListening()
        onDispose { vm.stopListening() }
    }

    // 1) On attend que la bonne note soit jouée et tenue un instant.
    LaunchedEffect(step, phase) {
        if (phase != GuidePhase.WAIT || f == null) return@LaunchedEffect
        steady = 0f
        val nominal = flute.expectedHz(f.copy(centsOffset = 0))
        var since = 0L
        val cents = ArrayList<Double>()
        vm.live.first { st ->
            val hz = st.hz
            val c = hz?.let { NoteMatcher.centsBetween(it, nominal) }
            val now = System.currentTimeMillis()
            if (c != null && abs(c) <= GUIDE_WINDOW_CENTS) {
                if (since == 0L) since = now
                cents.add(c)
            } else {
                since = 0L; cents.clear()
            }
            steady = if (since == 0L) 0f else ((now - since).toFloat() / GUIDE_STEADY_MS).coerceAtMost(1f)
            since != 0L && now - since >= GUIDE_STEADY_MS
        }
        // Étalonnage : justesse réelle de votre flûte sur ce doigté (médiane des mesures).
        val median = cents.sorted()[cents.size / 2].roundToInt()
        val current = vm.flute.value
        if (median in -60..60 && step < current.fingerings.size) {
            vm.updateFlute(current.copy(fingerings = current.fingerings.toMutableList().also {
                it[step] = it[step].copy(centsOffset = median)
            }))
        }
        message = null
        phase = GuidePhase.RECORD
        val target = vm.flute.value.fingerings[step]
        vm.recordSample(target) { err ->
            if (err == null) { saved++; phase = GuidePhase.SAVED }
            else { message = err; phase = GuidePhase.WAIT }
        }
    }

    // 2) Compte à rebours pendant l'enregistrement.
    LaunchedEffect(phase) {
        if (phase == GuidePhase.RECORD) {
            secondsLeft = 10
            while (secondsLeft > 0 && phase == GuidePhase.RECORD) { delay(1000); secondsLeft-- }
        }
    }

    // 3) Note enregistrée : on passe à la suivante.
    LaunchedEffect(phase, step) {
        if (phase == GuidePhase.SAVED) { delay(1500); step++; phase = GuidePhase.WAIT }
    }

    Dialog(
        onDismissRequest = { if (phase != GuidePhase.RECORD) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Box(Modifier.fillMaxSize().background(bc.bg)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Enregistrer ma flûte, note par note",
                    style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = bc.ink),
                    textAlign = TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { if (total == 0) 1f else step.coerceAtMost(total).toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                    color = bc.hot, trackColor = bc.track,
                )
                Text(
                    if (finished) "Terminé" else "Note ${step + 1} sur $total",
                    color = bc.ink, style = TextStyle(fontFamily = Mukta, fontSize = 15.sp),
                )

                if (finished || f == null) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "Bravo ! $saved note${if (saved > 1) "s" else ""} enregistrée${if (saved > 1) "s" else ""}.\n" +
                            "Choisissez « Mes enregistrements » comme accompagnement pour jouer avec votre propre son.",
                        color = bc.ink, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = Mukta, fontSize = 17.sp),
                    )
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = bc.hot, contentColor = Color.White),
                    ) { Text("Fermer") }
                    return@Column
                }

                FluteDrawing(f.holes, Modifier.fillMaxWidth())
                Text(
                    NoteNames.display(f.swara, f.octave, flute.saMidi, settings.naming),
                    style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 44.sp, color = bc.ink),
                )
                Text(
                    "${f.holes.count { it == HoleState.CLOSED }} trou(s) bouché(s) · attendu ${flute.expectedHz(f.copy(centsOffset = 0)).roundToInt()} Hz",
                    color = bc.ink, style = TextStyle(fontFamily = Mukta, fontSize = 14.sp),
                )
                FingeringDiagram(f.holes, onHoleClick = null)

                when (phase) {
                    GuidePhase.WAIT -> {
                        Text(
                            "Bouchez les trous comme sur le dessin et jouez la note. " +
                                "Dès qu'elle est reconnue, tenez-la : l'enregistrement de 10 secondes démarre tout seul.",
                            color = bc.ink, textAlign = TextAlign.Center,
                            style = TextStyle(fontFamily = Mukta, fontSize = 15.sp),
                        )
                        LinearProgressIndicator(
                            progress = { steady }, modifier = Modifier.fillMaxWidth(),
                            color = holeColor(3), trackColor = bc.track,
                        )
                        Text(
                            live.hz?.let { hz ->
                                val c = NoteMatcher.centsBetween(hz, flute.expectedHz(f.copy(centsOffset = 0)))
                                val heard = live.match?.let { m ->
                                    NoteNames.display(m.fingering.swara, m.fingering.octave, flute.saMidi, settings.naming)
                                } ?: "${hz.roundToInt()} Hz"
                                when {
                                    abs(c) <= GUIDE_WINDOW_CENTS -> "Entendu : $heard ✓ tenez la note…"
                                    c > 0 -> "Entendu : $heard (trop haut)"
                                    else -> "Entendu : $heard (trop bas)"
                                }
                            } ?: "J'écoute…",
                            color = bc.num, style = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        )
                    }
                    GuidePhase.RECORD -> Text(
                        "● Enregistrement… tenez la note encore $secondsLeft s",
                        color = bc.hot, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    )
                    GuidePhase.SAVED -> Text(
                        "Note enregistrée ✓",
                        color = holeColor(3), style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    )
                }
                message?.let { Text(it, color = bc.hot, textAlign = TextAlign.Center) }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = phase == GuidePhase.WAIT && step > 0,
                        onClick = { step--; message = null },
                    ) { Text("‹ Précédente") }
                    OutlinedButton(
                        enabled = phase == GuidePhase.WAIT,
                        onClick = { step++; message = null },
                    ) { Text("Passer ›") }
                }
                TextButton(enabled = phase != GuidePhase.RECORD, onClick = onClose) { Text("Arrêter", color = bc.ink) }
            }
        }
    }
}
