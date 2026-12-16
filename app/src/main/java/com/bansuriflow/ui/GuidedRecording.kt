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
import androidx.compose.runtime.mutableStateListOf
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
import com.bansuriflow.core.Fingering
import com.bansuriflow.core.HoleByHole
import com.bansuriflow.core.HoleState
import com.bansuriflow.core.Octave
import com.bansuriflow.core.NoteMatcher
import com.bansuriflow.core.NoteNames
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class GuidePhase { WAIT, RECORD, SAVED }

/** Une note doit rester stable (à ± cette valeur, en cents) pour être reconnue. */
private const val STABLE_CENTS = 35.0
/** Temps pendant lequel la note doit rester stable avant que l'enregistrement démarre. */
private const val GUIDE_STEADY_MS = 700L
/** Durée de l'enregistrement de chaque trou, en secondes. */
private const val GUIDE_RECORD_SECONDS = 4

/**
 * Enregistrement « trou par trou » : tous les trous bouchés, puis on ouvre un trou de plus à chaque étape.
 * Pour chaque doigté, l'app attend une note stable, reconnaît laquelle c'est, l'enregistre 4 s (on en garde l'extrait le plus stable),
 * puis met à jour (ou ajoute) ce doigté dans « Ma flûte » avec la note et la justesse mesurées.
 */
@Composable
fun GuidedRecordingDialog(vm: AppViewModel, onClose: () -> Unit) {
    val flute by vm.flute.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val bc = LocalBansuri.current

    val steps = remember(flute.holeCount) { HoleByHole.steps(flute.holeCount) }
    var step by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(GuidePhase.WAIT) }
    var message by remember { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(GUIDE_RECORD_SECONDS) }
    var steady by remember { mutableStateOf(0f) }
    var current by remember { mutableStateOf<Fingering?>(null) }
    val results = remember { mutableStateListOf<String>() }
    val measuredHz = remember { androidx.compose.runtime.mutableStateMapOf<List<HoleState>, Double>() }
    var tonicDone by remember { mutableStateOf(false) }

    val total = steps.size
    val finished = step >= total
    val holes = steps.getOrNull(step)

    fun noteLabel(f: Fingering) = NoteNames.display(f.swara, f.octave, flute.saMidi, settings.naming) +
        " (${if (f.centsOffset >= 0) "+" else ""}${f.centsOffset} cents)"

    fun stepTitle(i: Int): String {
        val open = i
        return when (open) {
            0 -> "Tous les trous bouchés"
            total - 1 -> "Tous les trous ouverts"
            else -> "Ouvrez le trou ${flute.holeCount - open + 1} (${open} trou${if (open > 1) "s" else ""} ouvert${if (open > 1) "s" else ""} en bas)"
        }
    }

    DisposableEffect(Unit) {
        vm.startListening()
        onDispose { vm.stopListening() }
    }

    // 1) On attend une note stable, on la reconnaît, puis on l'enregistre 4 s.
    LaunchedEffect(step, phase) {
        if (phase != GuidePhase.WAIT || holes == null) return@LaunchedEffect
        steady = 0f
        var since = 0L
        var ref = 0.0
        val readings = ArrayList<Double>()
        vm.live.first { st ->
            val hz = st.hz
            val now = System.currentTimeMillis()
            if (hz != null && since != 0L && abs(NoteMatcher.centsBetween(hz, ref)) <= STABLE_CENTS) {
                readings.add(hz)
            } else if (hz != null) {
                since = now; ref = hz; readings.clear(); readings.add(hz)
            } else {
                since = 0L; readings.clear()
            }
            steady = if (since == 0L) 0f else ((now - since).toFloat() / GUIDE_STEADY_MS).coerceAtMost(1f)
            since != 0L && now - since >= GUIDE_STEADY_MS
        }
        val hz = readings.sorted()[readings.size / 2]
        val measured = HoleByHole.measure(vm.flute.value, hz, holes)
        measuredHz[holes] = hz
        current = measured
        message = null
        phase = GuidePhase.RECORD
        vm.recordSample(measured, GUIDE_RECORD_SECONDS.toDouble()) { err ->
            if (err == null) {
                val (updated, added) = HoleByHole.applyTo(vm.flute.value, measured)
                vm.updateFlute(updated)
                results.add("${stepTitle(step)} → ${noteLabel(measured)} · ${if (added) "ajouté" else "mis à jour"}")
                phase = GuidePhase.SAVED
            } else {
                message = err; phase = GuidePhase.WAIT
            }
        }
    }

    // 2) Compte à rebours pendant l'enregistrement.
    LaunchedEffect(phase) {
        if (phase == GuidePhase.RECORD) {
            secondsLeft = GUIDE_RECORD_SECONDS
            while (secondsLeft > 0 && phase == GuidePhase.RECORD) { delay(1000); secondsLeft-- }
        }
    }

    // 3) Trou enregistré : on passe au suivant.
    LaunchedEffect(phase, step) {
        if (phase == GuidePhase.SAVED) { delay(1800); step++; current = null; phase = GuidePhase.WAIT }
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
                    "Enregistrer ma flûte trou par trou",
                    style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = bc.ink),
                    textAlign = TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { if (total == 0) 1f else step.coerceAtMost(total).toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                    color = bc.hot, trackColor = bc.track,
                )
                Text(
                    if (finished) "Terminé" else "Étape ${step + 1} sur $total",
                    color = bc.ink, style = TextStyle(fontFamily = Mukta, fontSize = 15.sp),
                )

                if (finished || holes == null) {
                    // La note du doigté « Sa » ne correspond pas à la tonalité réglée : on propose de corriger
                    val suggestion = if (tonicDone) null else HoleByHole.suggestTonic(flute, measuredHz)
                    if (suggestion != null) {
                        Text(
                            "D'après vos mesures, votre flûte est en " +
                                NoteNames.western(suggestion, settings.naming) + " (Sa = 3 trous bouchés), " +
                                "alors que l'app est réglée en " + NoteNames.western(flute.saMidi, settings.naming) + ".",
                            color = bc.hot, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                        )
                        Button(
                            onClick = {
                                // Nouvelle tonalité, puis on renomme les notes mesurées en conséquence
                                var fl = vm.flute.value.copy(saMidi = suggestion, saCents = 0)
                                for ((h, hz) in measuredHz) fl = HoleByHole.applyTo(fl, HoleByHole.measure(fl, hz, h)).first
                                vm.updateFlute(fl)
                                tonicDone = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = bc.hot, contentColor = Color.White),
                        ) { Text("Régler ma flûte en " + NoteNames.western(suggestion, settings.naming)) }
                    } else if (tonicDone) Text("Tonalité corrigée ✓", color = holeColor(3), fontWeight = FontWeight.Bold)
                    Text(
                        "Bravo ! Vos doigtés de « Ma flûte » ont été mis à jour avec les notes mesurées, " +
                            "et chaque son est gardé pour l'accompagnement « Mes enregistrements ».",
                        color = bc.ink, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = Mukta, fontSize = 17.sp),
                    )
                } else {
                    Text(
                        stepTitle(step),
                        color = bc.num, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    )
                    FluteDrawing(holes, Modifier.fillMaxWidth())
                    FingeringDiagram(holes, onHoleClick = null)

                    when (phase) {
                        GuidePhase.WAIT -> {
                            Text(
                                "Bouchez les trous comme sur le dessin et jouez, souffle normal. " +
                                    "Dès que la note est stable, tenez-la : l'enregistrement de 4 secondes démarre tout seul.",
                                color = bc.ink, textAlign = TextAlign.Center,
                                style = TextStyle(fontFamily = Mukta, fontSize = 15.sp),
                            )
                            LinearProgressIndicator(
                                progress = { steady }, modifier = Modifier.fillMaxWidth(),
                                color = holeColor(3), trackColor = bc.track,
                            )
                            Text(
                                live.hz?.let { hz -> "Entendu : " + noteLabel(HoleByHole.measure(flute, hz, holes)) + " · tenez-la…" }
                                    ?: "J'écoute…",
                                color = bc.num, style = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            )
                        }
                        GuidePhase.RECORD -> {
                            current?.let {
                                Text(
                                    NoteNames.display(it.swara, it.octave, flute.saMidi, settings.naming),
                                    style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 40.sp, color = bc.ink),
                                )
                            }
                            Text(
                                "● Enregistrement… tenez la note encore $secondsLeft s",
                                color = bc.hot, textAlign = TextAlign.Center,
                                style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            )
                        }
                        GuidePhase.SAVED -> Text(
                            "Enregistré ✓ " + (current?.let { noteLabel(it) } ?: ""),
                            color = holeColor(3), textAlign = TextAlign.Center,
                            style = TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        )
                    }
                    message?.let { Text(it, color = bc.hot, textAlign = TextAlign.Center) }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = phase == GuidePhase.WAIT && step > 0,
                            onClick = { step--; message = null },
                        ) { Text("‹ Précédent") }
                        OutlinedButton(
                            enabled = phase == GuidePhase.WAIT,
                            onClick = { step++; message = null },
                        ) { Text("Passer ›") }
                    }
                }

                if (results.isNotEmpty()) {
                    Text("Ma flûte, au fur et à mesure :", color = bc.ink,
                        style = TextStyle(fontFamily = Mukta, fontWeight = FontWeight.Bold, fontSize = 15.sp))
                    results.forEach { Text("✓ $it", color = bc.ink, style = TextStyle(fontFamily = Mukta, fontSize = 14.sp)) }
                }
                if (finished) {
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = bc.hot, contentColor = Color.White),
                    ) { Text("Fermer") }
                } else {
                    TextButton(enabled = phase != GuidePhase.RECORD, onClick = onClose) { Text("Arrêter", color = bc.ink) }
                }
            }
        }
    }
}
