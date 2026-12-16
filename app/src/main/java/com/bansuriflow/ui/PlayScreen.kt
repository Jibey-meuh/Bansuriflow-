package com.bansuriflow.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bansuriflow.audio.AudioOut
import com.bansuriflow.core.Breath
import com.bansuriflow.core.BufferVoice
import com.bansuriflow.core.FluteVoice
import com.bansuriflow.core.Grade
import com.bansuriflow.core.HoleState
import com.bansuriflow.core.NoteNames
import com.bansuriflow.core.PerformanceScorer
import com.bansuriflow.core.PlayEngine
import com.bansuriflow.core.SampleVoice
import com.bansuriflow.core.Score
import com.bansuriflow.core.Sounds
import com.bansuriflow.core.Swara
import com.bansuriflow.core.timed
import com.bansuriflow.data.Accompaniment

/** Petit texte qui s'envole au-dessus du repère : « Parfait ! +120 », « Combo ×5 »… */
private class Popup(val text: String, val color: Color, val bornNanos: Long)

private const val PLAYHEAD = 0.28f   // position du repère rouge (28 % de la largeur)

/**
 * Écran de jeu, dans le style de la page « Accompagnement à la flûte » :
 * flûte dessinée, note en cours, barre de temps, carte « Ensuite », puis la partition
 * qui défile de droite à gauche sous un repère rouge.
 * Pendant le défilement, le micro écoute : chaque note reçoit des points (justesse + rythme),
 * brille d'autant plus qu'elle est bien jouée, et les réussites d'affilée font des combos.
 */
@Composable
fun PlayScreen(vm: AppViewModel, score: Score, onBack: () -> Unit) {
    val flute by vm.flute.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val takeSeconds by vm.takeSeconds.collectAsStateWithLifecycle()
    val bc = LocalBansuri.current
    val ctx = LocalContext.current
    val heard by rememberUpdatedState(live.match?.fingering?.let { it.swara to it.octave })
    val heardCents by rememberUpdatedState(live.match?.cents)

    val engine = remember(score) { PlayEngine(score.notes.timed(), score.bpm) }
    val scorer = remember(score) { PerformanceScorer(engine.notes, settings.toleranceCents) }
    var playing by remember { mutableStateOf(false) }
    var waitMode by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1.0) }
    var recordTake by remember { mutableStateOf(true) }
    var frame by remember { mutableIntStateOf(0) }
    var nowNanos by remember { mutableStateOf(0L) }
    val popups = remember { mutableStateListOf<Popup>() }
    val noteRects = remember { ArrayList<Pair<Rect, Int>>() }
    var pickLane by remember { mutableStateOf<Int?>(null) }
    val textMeasurer = rememberTextMeasurer()
    val curSettings by rememberUpdatedState(settings)
    val curFlute by rememberUpdatedState(flute)
    val sr = AudioOut.SAMPLE_RATE
    val clickAccent = remember { Sounds.woodClick(sr, true) }
    val clickNormal = remember { Sounds.woodClick(sr, false) }

    fun playEvents(from: Double, to: Double) {
        val st = curSettings
        if (st.metronomeOn) for (b in engine.beatsCrossed(from, to)) {
            val accent = b >= 0 && b % st.beatsPerBar == 0
            vm.audio.mixer.add(BufferVoice(if (accent) clickAccent else clickNormal, st.metronomeVolume))
        }
        if (st.accompaniment != Accompaniment.NONE) for (i in engine.notesStarting(from, to)) {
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

    fun resetAll() {
        engine.reset(); scorer.reset(); popups.clear(); frame++
    }

    DisposableEffect(Unit) {
        vm.startListening()
        vm.audio.start()
        onDispose { vm.setTakeRecording(false); vm.stopListening(); vm.audio.stop() }
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        if (recordTake) vm.setTakeRecording(true)
        var last = withFrameNanos { it }
        while (playing && !engine.finished) {
            withFrameNanos { now ->
                val before = engine.beat
                engine.update((now - last) / 1e9, heard)
                val after = engine.beat
                scorer.waitMode = waitMode
                scorer.observe(before, after - before, heard, heardCents)
                playEvents(before, after)
                for (r in scorer.finalizeUpTo(after)) {
                    val c = when (r.grade) {
                        Grade.PERFECT -> Color(0xFF2E7D32); Grade.GREAT -> Color(0xFF1565C0)
                        Grade.GOOD -> Color(0xFF6A1B9A); Grade.MISS -> Color(0xFF9E9E9E)
                    }
                    popups += Popup(if (r.points > 0) "${r.grade.label} +${r.points}" else r.grade.label, c, now)
                    if (r.combo >= 3 && r.combo % 5 == 0 || r.combo == 3) popups += Popup("Combo ×${r.combo} !", bc.hot, now + 150_000_000)
                }
                popups.removeAll { now - it.bornNanos > 1_100_000_000 }
                last = now
                nowNanos = now
                frame++
            }
        }
        if (engine.finished) scorer.finalizeUpTo(Double.MAX_VALUE)
        playing = false
        vm.setTakeRecording(false)
        vm.audio.mixer.clear()
    }
    engine.waitMode = waitMode
    engine.speedFactor = speed

    // ---- état courant ----
    frame // lu ici : l'écran se redessine à chaque image
    val curIdx = engine.currentIndex()
    val shownIdx = if (curIdx >= 0) curIdx else engine.notes.indexOfFirst { it.startBeat >= engine.beat }
    val nowNote = engine.notes.getOrNull(shownIdx)
    val nextNote = engine.notes.drop(shownIdx + 1).firstOrNull { it.note.swara != null }
    val nowFing = nowNote?.note?.swara?.let { flute.fingeringFor(it, nowNote.note.octave) }

    Column(Modifier.fillMaxSize().background(bc.bg).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        // En-tête : titre, points, combo
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Retour", color = bc.ink) }
            Text(score.title, style = MaterialTheme.typography.titleMedium, color = bc.ink, modifier = Modifier.weight(1f), maxLines = 1)
            Column(horizontalAlignment = Alignment.End) {
                Text("${scorer.total} pts", fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = bc.num)
                if (scorer.combo >= 2) Text("Combo ×${scorer.combo}", color = bc.hot, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        // Flûte dessinée : trous à boucher pour la note en cours
        FluteDrawing(nowFing?.holes ?: List(flute.holeCount) { HoleState.OPEN }, Modifier.fillMaxWidth().padding(vertical = 4.dp))

        // Note en cours
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.heightIn(min = 56.dp)) {
            val sw = nowNote?.note?.swara
            if (sw != null) {
                Text(NoteNames.display(sw, nowNote.note.octave, flute.saMidi, settings.naming),
                    fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 44.sp, color = bc.ink)
                Text(
                    (if (curIdx < 0) "Première note : " else "") + (nowFing?.let { holesLabel(it.holes) + if (it.breath == Breath.STRONG) " · souffle fort" else "" }
                        ?: "pas de doigté configuré"),
                    fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = bc.ink, modifier = Modifier.padding(bottom = 8.dp),
                )
            } else if (nowNote != null) Text("Silence", fontFamily = Baloo, fontSize = 36.sp, color = bc.ink)
        }

        // Barre de temps : ce qu'il reste à tenir la note en cours
        if (nowNote != null) {
            val total = nowNote.note.beats
            val left = if (curIdx < 0) total else (nowNote.endBeat - engine.beat).coerceIn(0.0, total)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).height(16.dp).background(bc.track, RoundedCornerShape(8.dp))) {
                    Box(Modifier.fillMaxWidth((left / total).toFloat()).height(16.dp).background(bc.hot, RoundedCornerShape(8.dp)))
                }
                val secs = left * 60.0 / (engine.bpm * speed)
                Text("%.1f s".format(secs).replace('.', ','), fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = bc.ink)
            }
        }

        // Carte « Ensuite »
        NextCard(nextNote?.note, flute, settings, Modifier.padding(top = 6.dp))

        // Partition qui défile
        Box(
            Modifier.fillMaxWidth().height(210.dp).padding(vertical = 8.dp)
                .background(bc.paper, RoundedCornerShape(14.dp)),
        ) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    // Toucher une note (à l'arrêt) ouvre le nuancier de sa couleur
                    detectTapGestures { o -> if (!playing) noteRects.firstOrNull { it.first.contains(o) }?.let { pickLane = it.second } }
                },
            ) {
                frame
                drawRoll(engine, scorer, settings, flute, bc, textMeasurer, heard, nowNanos, popups, noteRects)
            }
        }

        // Commandes
        Button(
            onClick = {
                if (engine.finished) resetAll()
                if (!playing && engine.beat <= -2.0 && recordTake) vm.newTake()
                playing = !playing
            },
            colors = ButtonDefaults.buttonColors(containerColor = bc.hot, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (playing) "Pause" else if (engine.finished) "Rejouer" else if (engine.beat > -2.0) "Reprendre" else "Jouer", fontSize = 20.sp) }

        Spacer8()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Seg(listOf("Normal", "Lent", "Très lent"), listOf(1.0, 0.75, 0.5).indexOf(speed).coerceAtLeast(0),
                { speed = listOf(1.0, 0.75, 0.5)[it] }, Modifier.weight(1.6f))
            Seg(listOf("Début"), -1, { playing = false; resetAll() }, Modifier.weight(0.6f))
        }
        Spacer8()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Seg(listOf("Métronome"), if (settings.metronomeOn) 0 else -1,
                { vm.updateSettings(settings.copy(metronomeOn = !settings.metronomeOn)) }, Modifier.weight(1f))
            Seg(listOf("Mode attente"), if (waitMode) 0 else -1, { waitMode = !waitMode }, Modifier.weight(1f))
        }
        Spacer8()
        Seg(Accompaniment.entries.map { it.label }, settings.accompaniment.ordinal,
            { vm.updateSettings(settings.copy(accompaniment = Accompaniment.entries[it])) }, Modifier.fillMaxWidth())
        Spacer8()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Seg(listOf("● Enregistrer ma prise"), if (recordTake) 0 else -1, { recordTake = !recordTake }, Modifier.weight(1.4f))
            Seg(listOf("${settings.beatsPerBar} temps"), -1, {
                val opts = listOf(2, 3, 4, 6)
                vm.updateSettings(settings.copy(beatsPerBar = opts[(opts.indexOf(settings.beatsPerBar) + 1) % opts.size]))
            }, Modifier.weight(0.8f))
        }
        if (settings.accompaniment != Accompaniment.NONE) {
            Text("Conseil : avec des écouteurs, l'app n'entend que votre flûte (les points restent justes).",
                style = MaterialTheme.typography.bodySmall, color = bc.ink, modifier = Modifier.padding(top = 4.dp))
        }

        // Bilan et réécoute
        if (!playing && (engine.finished || engine.beat > -2.0)) {
            val s = scorer.summary()
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp).background(bc.cell, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(if (engine.finished) "Bilan" else "En pause", style = MaterialTheme.typography.titleLarge, color = bc.ink)
                Text("${s.total} points · meilleur combo ×${s.maxCombo}", fontWeight = FontWeight.Bold, color = bc.num, fontSize = 18.sp)
                Text("${s.played} notes réussies sur ${s.count}, dont ${s.perfect} parfaites", color = bc.ink)
                if (s.played > 0) Text("Justesse ${s.pitchAvg} % · Rythme ${s.rhythmAvg} %", color = bc.ink)
                if (takeSeconds > 0.5) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Seg(listOf("▶ Réécouter ma prise"), -1, { vm.playTake() }, Modifier.weight(1.3f))
                        Seg(listOf("■ Stop"), -1, { vm.stopPlayback() }, Modifier.weight(0.6f))
                        Seg(listOf("Partager"), -1, {
                            vm.takeWav()?.let { f ->
                                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                                val send = Intent(Intent.ACTION_SEND).setType("audio/wav").putExtra(Intent.EXTRA_STREAM, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                ctx.startActivity(Intent.createChooser(send, "Partager ma prise"))
                            }
                        }, Modifier.weight(0.9f))
                    }
                    Text("Prise : %.0f s".format(takeSeconds), style = MaterialTheme.typography.bodySmall, color = bc.ink)
                }
            }
        }
        Text(
            "Touchez une note de la partition (à l'arrêt) pour changer sa couleur.",
            style = MaterialTheme.typography.bodySmall, color = bc.ink, modifier = Modifier.padding(vertical = 12.dp),
        )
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

@Composable private fun Spacer8() = Box(Modifier.height(8.dp))

private fun holesLabel(holes: List<HoleState>): String {
    val closed = holes.count { it == HoleState.CLOSED }
    val half = holes.count { it == HoleState.HALF }
    val base = if (closed == 0) "aucun trou bouché" else "$closed trou${if (closed > 1) "s" else ""} bouché${if (closed > 1) "s" else ""}"
    return if (half > 0) "$base + $half demi-trou${if (half > 1) "s" else ""}" else base
}

/** Nombre de trous bouchés (demi-trou = ½) et couleur du dernier trou bouché. */
private fun holesBadge(holes: List<HoleState>): Pair<String, Int> {
    val closed = holes.count { it == HoleState.CLOSED }
    val half = holes.any { it == HoleState.HALF }
    val last = holes.indexOfLast { it != HoleState.OPEN }
    return ((if (closed == 0 && half) "" else "$closed") + if (half) "½" else "") to last
}

@Composable
private fun NextCard(note: com.bansuriflow.core.ScoreNote?, flute: com.bansuriflow.core.FluteConfig,
                     settings: com.bansuriflow.data.AppSettings, modifier: Modifier) {
    val bc = LocalBansuri.current
    val sw = note?.swara
    val bg = if (sw != null) noteColor(sw, note.octave, settings) else bc.track
    val ink = Color(0xFF2D0F2A)
    Row(
        modifier.fillMaxWidth().heightIn(min = 62.dp).background(bg, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Ensuite", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (sw != null) ink else bc.ink, modifier = Modifier.width(64.dp))
        if (sw == null) { Text("Fin : laissez sonner", fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = bc.ink); return@Row }
        val f = flute.fingeringFor(sw, note.octave)
        Text(f?.let { holesBadge(it.holes).first } ?: "?", fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 36.sp, color = ink)
        Text(NoteNames.display(sw, note.octave, flute.saMidi, settings.naming) + if (f?.breath == Breath.STRONG) " ↑" else "",
            fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = ink, modifier = Modifier.weight(1f))
        if (f != null) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            f.holes.forEachIndexed { i, st ->
                val hc = holeColor(i)
                Box(
                    Modifier.size(11.dp).background(if (st == HoleState.CLOSED) hc else Color.Transparent, CircleShape)
                        .then(Modifier.background(Color.Transparent)),
                ) { Canvas(Modifier.fillMaxSize()) { drawCircle(hc, size.minDimension / 2 - 1.2f, style = Stroke(2.5f)) } }
            }
        }
    }
}

/** Dessine la partition qui défile, ses notes lumineuses et les textes de points. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoll(
    engine: PlayEngine,
    scorer: PerformanceScorer,
    settings: com.bansuriflow.data.AppSettings,
    flute: com.bansuriflow.core.FluteConfig,
    bc: BansuriColors,
    tm: androidx.compose.ui.text.TextMeasurer,
    heard: Pair<Swara, Int>?,
    nowNanos: Long,
    popups: List<Popup>,
    noteRects: ArrayList<Pair<Rect, Int>>,
) {
    noteRects.clear()
    val ppb = settings.pixelsPerBeat.dp.toPx()
    val px = size.width * PLAYHEAD
    val beat = engine.beat
    fun xOf(b: Double) = px + ((b - beat) * ppb).toFloat()

    // Hauteur des notes : de la plus grave (en bas) à la plus aiguë (en haut)
    val rels = engine.notes.mapNotNull { n -> n.note.swara?.let { it.semitone + 12 * n.note.octave } }
    val lo = (rels.minOrNull() ?: 0) - 1
    val hi = (rels.maxOrNull() ?: 12) + 1
    val top = 30.dp.toPx()
    val bottom = size.height - 34.dp.toPx()
    fun yOf(rel: Int) = top + (hi - rel).toFloat() / (hi - lo).coerceAtLeast(1) * (bottom - top)
    val noteH = ((bottom - top) / (hi - lo + 1) * 2.2f).coerceIn(20.dp.toPx(), 40.dp.toPx())

    // Lignes de temps et de mesure
    val firstB = kotlin.math.ceil(beat - px / ppb).toInt()
    val lastB = kotlin.math.floor(beat + (size.width - px) / ppb).toInt()
    for (b in firstB..lastB) {
        val x = xOf(b.toDouble())
        val bar = b >= 0 && b % settings.beatsPerBar == 0
        drawLine(if (bar) bc.ink.copy(alpha = 0.4f) else bc.line.copy(alpha = 0.7f), Offset(x, 22.dp.toPx()), Offset(x, size.height - 4.dp.toPx()),
            if (bar) 1.5.dp.toPx() else 1.dp.toPx())
        if (bar) {
            val l = tm.measure("${b / settings.beatsPerBar + 1}", TextStyle(color = bc.ink.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            drawText(l, topLeft = Offset(x + 3.dp.toPx(), 4.dp.toPx()))
        }
    }

    val cur = engine.currentIndex()
    val next = engine.notes.indices.firstOrNull { it > cur && engine.notes[it].note.swara != null && engine.notes[it].startBeat >= beat }
    val pulse = (0.5 + 0.5 * kotlin.math.sin(nowNanos / 1e9 * 9.0)).toFloat()

    engine.notes.forEachIndexed { i, tn ->
        val sw = tn.note.swara ?: return@forEachIndexed
        val x0 = xOf(tn.startBeat) + 1.dp.toPx()
        val x1 = xOf(tn.endBeat) - 2.dp.toPx()
        if (x1 < 0 || x0 > size.width) return@forEachIndexed
        val rel = sw.semitone + 12 * tn.note.octave
        val cy = yOf(rel)
        val r = Rect(x0, cy - noteH / 2, x1, cy + noteH / 2)
        noteRects += r to sw.lane
        val color = noteColor(sw, tn.note.octave, settings)
        val res = scorer.result(i)
        val isCur = i == cur
        val liveOk = isCur && heard == (sw to tn.note.octave)
        val q = (res?.quality ?: if (liveOk) 0.6 + 0.4 * pulse else 0.0).toFloat()

        // Halo lumineux : plus la note est bien jouée, plus elle brille
        if (q > 0f) for (k in 3 downTo 1) {
            val g = k * 5.dp.toPx() * (0.5f + q)
            drawRoundRect(color.copy(alpha = (0.10f + 0.16f * q) / k), Offset(r.left - g, r.top - g), Size(r.width + 2 * g, r.height + 2 * g), CornerRadius(8.dp.toPx() + g))
        }
        val missed = res?.grade == Grade.MISS
        val fillA = when {
            missed -> 0.18f
            res != null -> 0.45f + 0.55f * q
            isCur -> 0.62f
            else -> 0.38f
        }
        drawRoundRect(color.copy(alpha = fillA), r.topLeft, r.size, CornerRadius(8.dp.toPx()))
        if (res != null && q >= 0.85f) drawRoundRect(Color.White.copy(alpha = 0.55f), r.topLeft, r.size, CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
        if (isCur) drawRoundRect(bc.ink, r.topLeft, r.size, CornerRadius(8.dp.toPx()), style = Stroke(3.dp.toPx()))
        else if (i == next) drawRoundRect(bc.ink, r.topLeft, r.size, CornerRadius(8.dp.toPx()),
            style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))

        // Nom de la note
        val name = NoteNames.pitchName(sw, flute.saMidi, settings.naming)
        val l = tm.measure(name, TextStyle(color = Color(0xFF2D0F2A), fontSize = 14.sp, fontFamily = Baloo, fontWeight = FontWeight.Bold))
        if (r.width > l.size.width + 6) drawText(l, topLeft = Offset(r.left + 6.dp.toPx(), cy - l.size.height / 2f))
        if (res != null && res.grade == Grade.PERFECT) {
            val st = tm.measure("★", TextStyle(color = bc.num, fontSize = 14.sp))
            drawText(st, topLeft = Offset(r.right - st.size.width - 3.dp.toPx(), r.top - st.size.height * 0.6f))
        }

        // Pastille : nombre de trous bouchés, couleur du dernier trou bouché
        val f = flute.fingeringFor(sw, tn.note.octave)
        val cx = (x0 + 12.dp.toPx()).coerceAtMost((x0 + x1) / 2)
        val by = size.height - 16.dp.toPx()
        val (txt, last) = f?.let { holesBadge(it.holes) } ?: ("?" to -1)
        val bcol = if (last >= 0) holeColor(last) else Color(0xFF9AA0A6)
        drawCircle(bcol, 11.dp.toPx(), Offset(cx, by))
        drawCircle(Color(0xFF2D0F2A).copy(alpha = 0.55f), 11.dp.toPx(), Offset(cx, by), style = Stroke(1.2f))
        val tc = if (last >= 0) HoleRainbowText[last % HoleRainbowText.size] else Color(0xFF2D0F2A)
        val bl = tm.measure(txt + if (f?.breath == Breath.STRONG) "↑" else "", TextStyle(color = tc, fontSize = 12.sp, fontFamily = Baloo, fontWeight = FontWeight.Bold))
        drawText(bl, topLeft = Offset(cx - bl.size.width / 2f, by - bl.size.height / 2f))
    }

    // Repère rouge
    drawLine(bc.hot, Offset(px, 0f), Offset(px, size.height), 3.dp.toPx())
    val tri = Path().apply {
        moveTo(px - 7.dp.toPx(), 0f); lineTo(px + 7.dp.toPx(), 0f); lineTo(px, 8.dp.toPx()); close()
    }
    drawPath(tri, bc.hot)

    // Textes de points qui s'envolent
    popups.forEachIndexed { k, p ->
        val age = ((nowNanos - p.bornNanos) / 1e9).toFloat()
        if (age < 0f) return@forEachIndexed
        val a = (1f - age / 1.1f).coerceIn(0f, 1f)
        val l = tm.measure(p.text, TextStyle(color = p.color.copy(alpha = a), fontSize = 18.sp, fontFamily = Baloo, fontWeight = FontWeight.Bold))
        val y = size.height * 0.42f - age * 50.dp.toPx() - (k % 2) * 22.dp.toPx()
        drawRoundRect(bc.paper.copy(alpha = 0.85f * a), Offset(px + 8.dp.toPx(), y - 2), Size(l.size.width + 10.dp.toPx(), l.size.height + 4f), CornerRadius(10.dp.toPx()))
        drawText(l, topLeft = Offset(px + 13.dp.toPx(), y))
    }
}
