package com.bansuriflow.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import com.bansuriflow.audio.AudioOut
import com.bansuriflow.core.BufferVoice
import com.bansuriflow.core.FluteVoice
import com.bansuriflow.core.SampleVoice
import com.bansuriflow.core.Sounds
import com.bansuriflow.data.Accompaniment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bansuriflow.core.NoteNames
import com.bansuriflow.core.PlayEngine
import com.bansuriflow.core.Score
import com.bansuriflow.core.Swara
import com.bansuriflow.core.timed

/**
 * Partition défilante façon "jeu de rythme" :
 * 7 colonnes colorées (Sa … Ni), les notes descendent vers la ligne de jeu en bas.
 * Quand une note touche la ligne, jouez-la : elle s'illumine si le micro l'entend juste.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayScreen(vm: AppViewModel, score: Score, onBack: () -> Unit) {
    val flute by vm.flute.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val heard by rememberUpdatedState(live.match?.fingering?.let { it.swara to it.octave })

    val engine = remember(score) { PlayEngine(score.notes.timed(), score.bpm) }
    var playing by remember { mutableStateOf(false) }
    var waitMode by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1.0) }
    var frame by remember { mutableIntStateOf(0) }   // force le redessin à chaque image
    val textMeasurer = rememberTextMeasurer()
    val curSettings by rememberUpdatedState(settings)
    val curFlute by rememberUpdatedState(flute)
    var pickLane by remember { mutableStateOf<Int?>(null) }
    val sr = AudioOut.SAMPLE_RATE
    val clickAccent = remember { Sounds.woodClick(sr, true) }
    val clickNormal = remember { Sounds.woodClick(sr, false) }

    /** Joue le métronome et l'accompagnement pour ce qui se passe entre deux images. */
    fun playEvents(from: Double, to: Double) {
        val st = curSettings
        if (st.metronomeOn) {
            for (b in engine.beatsCrossed(from, to)) {
                val accent = b >= 0 && b % st.beatsPerBar == 0
                vm.audio.mixer.add(BufferVoice(if (accent) clickAccent else clickNormal, st.metronomeVolume))
            }
        }
        if (st.accompaniment != Accompaniment.NONE) {
            for (i in engine.notesStarting(from, to)) {
                val n = engine.notes[i].note
                val sw = n.swara ?: continue
                val seconds = n.beats * 60.0 / (engine.bpm * engine.speedFactor)
                val fl = curFlute
                val fing = fl.fingeringFor(sw, n.octave)
                val hz = fing?.let { fl.expectedHz(it) } ?: (fl.saHz * Math.pow(2.0, (sw.semitone + 12 * n.octave) / 12.0))
                val sample = if (st.accompaniment == Accompaniment.SAMPLES && fing != null) vm.samples.load(vm.samples.key(fing)) else null
                vm.audio.mixer.add(
                    if (sample != null) SampleVoice(sample, seconds * 0.95, sr, st.accompanimentVolume)
                    else FluteVoice(hz, seconds * 0.92, sr, st.accompanimentVolume * 0.8f),
                )
            }
        }
    }

    DisposableEffect(Unit) {
        vm.startListening()
        vm.audio.start()
        onDispose { vm.stopListening(); vm.audio.stop() }
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (playing && !engine.finished) {
            withFrameNanos { now ->
                val before = engine.beat
                engine.update((now - last) / 1e9, heard)
                playEvents(before, engine.beat)
                last = now
                frame++
            }
        }
        playing = false
        vm.audio.mixer.clear()
    }
    engine.waitMode = waitMode
    engine.speedFactor = speed

    Column(Modifier.fillMaxSize().background(Color(0xFF101418))) {
        frame // lu ici pour que l'écran se redessine à chaque image
        // Barre du haut
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Retour", color = Color.White) }
            Text(score.title, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${engine.scorePercent()} %", color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { if (engine.finished) engine.reset(); playing = !playing }) {
                Text(if (playing) "Pause" else if (engine.finished) "Rejouer" else "Jouer")
            }
            OutlinedButton(onClick = { engine.reset(); frame++ }) { Text("⟲", color = Color.White) }
            FilterChip(selected = waitMode, onClick = { waitMode = !waitMode }, label = { Text("Mode attente") })
            OutlinedButton(onClick = { speed = if (speed >= 1.0) 0.5 else speed + 0.25 }) {
                Text("×$speed", color = Color.White)
            }
        }
        // Options de son
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("♩ = ${(engine.bpm * speed).toInt()}", color = Color.White)
            FilterChip(
                selected = settings.metronomeOn,
                onClick = { vm.updateSettings(settings.copy(metronomeOn = !settings.metronomeOn)) },
                label = { Text("Métronome") },
            )
            OutlinedButton(onClick = {
                val all = Accompaniment.entries
                vm.updateSettings(settings.copy(accompaniment = all[(settings.accompaniment.ordinal + 1) % all.size]))
            }) { Text("♪ " + settings.accompaniment.label, color = Color.White) }
            OutlinedButton(onClick = {
                val opts = listOf(2, 3, 4, 6)
                vm.updateSettings(settings.copy(beatsPerBar = opts[(opts.indexOf(settings.beatsPerBar) + 1) % opts.size]))
            }) { Text("${settings.beatsPerBar} temps / mesure", color = Color.White) }
        }
        if (settings.accompaniment != Accompaniment.NONE) {
            Text(
                "Conseil : avec des écouteurs, l'app n'entend que votre flûte." +
                    if (settings.accompaniment == Accompaniment.SAMPLES) " Notes sans enregistrement : son de flûte." else "",
                color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }

        // Zone de jeu
        Canvas(
            Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                // Toucher le nom d'une colonne (sous la ligne) ouvre le nuancier de cette note
                detectTapGestures { o ->
                    if (o.y > size.height * 0.85f) pickLane = (o.x / (size.width / Swara.LANE_COUNT.toFloat())).toInt().coerceIn(0, Swara.LANE_COUNT - 1)
                }
            },
        ) {
            val lanes = Swara.LANE_COUNT
            val laneW = size.width / lanes
            val hitY = size.height * 0.85f
            val ppb = settings.pixelsPerBeat.dp.toPx()
            val beat = engine.beat
            val heardNow = heard

            // Colonnes
            for (l in 0 until lanes) {
                val c = Color(settings.laneColors[l].toInt())
                val lit = heardNow != null && heardNow.first.lane == l
                drawRect(c.copy(alpha = if (lit) 0.28f else 0.08f), Offset(l * laneW, 0f), Size(laneW, size.height))
                drawLine(Color.White.copy(alpha = 0.08f), Offset(l * laneW, 0f), Offset(l * laneW, size.height))
            }
            // Lignes de temps (fines) et de mesure (plus marquées) : elles défilent avec les notes
            val firstBeat = kotlin.math.ceil(beat).toInt()
            val lastBeat = kotlin.math.floor(beat + hitY / ppb).toInt()
            for (b in firstBeat..lastBeat) {
                val y = hitY - ((b - beat) * ppb).toFloat()
                val bar = b >= 0 && b % settings.beatsPerBar == 0
                drawLine(Color.White.copy(alpha = if (bar) 0.35f else 0.10f), Offset(0f, y), Offset(size.width, y), if (bar) 3f else 1.5f)
            }
            // Ligne de jeu
            drawLine(Color.White, Offset(0f, hitY), Offset(size.width, hitY), 4f)

            // Notes
            engine.notes.forEachIndexed { i, tn ->
                val s = tn.note.swara ?: return@forEachIndexed
                val bottom = hitY - ((tn.startBeat - beat) * ppb).toFloat()
                val top = bottom - (tn.note.beats * ppb).toFloat() + 4f
                if (bottom < 0 || top > size.height) return@forEachIndexed
                val color = noteColor(s, tn.note.octave, settings)
                val hit = engine.isHit(i)
                val x = s.lane * laneW + 6f
                val w = laneW - 12f
                drawRoundRect(
                    color.copy(alpha = if (tn.endBeat < beat && !hit) 0.35f else 1f),
                    Offset(x, top), Size(w, bottom - top), CornerRadius(14f),
                )
                if (s.isAltered) {
                    // Note komal / tivra : contour blanc en pointillé visuel (double bord)
                    drawRoundRect(Color.White, Offset(x + 4, top + 4), Size(w - 8, bottom - top - 8), CornerRadius(10f), style = Stroke(3f))
                }
                if (hit) drawRoundRect(Color.White, Offset(x, top), Size(w, bottom - top), CornerRadius(14f), style = Stroke(6f))
                if (engine.isWaitingOn(i)) drawCircle(Color.White, 10f, Offset(x + w / 2, bottom - 14f))
                val label = NoteNames.display(s, tn.note.octave, flute.saMidi, settings.naming)
                val layout = textMeasurer.measure(label, TextStyle(color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                if (bottom - top > layout.size.height) {
                    drawText(layout, topLeft = Offset(x + (w - layout.size.width) / 2, bottom - layout.size.height - 6f))
                }
            }
            // Noms des colonnes sous la ligne de jeu
            val laneNames = listOf(Swara.SA, Swara.RE, Swara.GA, Swara.MA, Swara.PA, Swara.DHA, Swara.NI)
            laneNames.forEach { s ->
                val name = NoteNames.pitchName(s, flute.saMidi, settings.naming)
                val layout = textMeasurer.measure(name, TextStyle(color = Color.White, fontSize = 12.sp))
                drawText(layout, topLeft = Offset(s.lane * laneW + (laneW - layout.size.width) / 2, hitY + 10f))
            }
        }

        // Doigté de la note à jouer
        if (settings.showFingeringsInPlay) {
            val idx = engine.currentIndex().takeIf { it >= 0 } ?: engine.notes.indexOfFirst { it.startBeat >= engine.beat }
            val target = engine.notes.getOrNull(idx)?.note
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (target?.swara != null) {
                    val f = flute.fingeringFor(target.swara, target.octave)
                    val col = noteColor(target.swara, target.octave, settings)
                    Text(NoteNames.display(target.swara, target.octave, flute.saMidi, settings.naming), color = col,
                        fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (f != null) {
                        FingeringDiagram(f.holes, color = Color.White)
                        if (f.breath.name == "STRONG") Text("fort", color = Color.White)
                    } else Text("pas de doigté configuré", color = Color.White)
                }
            }
        }
    }
    pickLane?.let { lane ->
        val sw = listOf(Swara.SA, Swara.RE, Swara.GA, Swara.MA, Swara.PA, Swara.DHA, Swara.NI)[lane]
        ColorPickerDialog(
            title = "Couleur de " + NoteNames.pitchName(sw, flute.saMidi, settings.naming),
            initial = settings.laneColors[lane],
            onPick = { c -> vm.updateSettings(settings.copy(laneColors = settings.laneColors.toMutableList().also { it[lane] = c })) },
            onClose = { pickLane = null },
        )
    }
}
