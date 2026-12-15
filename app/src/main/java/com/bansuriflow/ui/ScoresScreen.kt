package com.bansuriflow.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bansuriflow.core.NoteNames
import com.bansuriflow.core.NoteNaming
import com.bansuriflow.core.SargamParser
import com.bansuriflow.core.Swara
import com.bansuriflow.core.Score

/** Liste des partitions : jouer, modifier, créer. */
@Composable
fun ScoresScreen(vm: AppViewModel, onPlay: (Int) -> Unit) {
    val scores by vm.scores.collectAsStateWithLifecycle()
    val flute by vm.flute.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Int?>(null) }   // -1 = nouvelle partition

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Partitions", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp))
            Button(onClick = { editing = -1 }) { Text("+ Nouvelle partition") }
        }
        itemsIndexed(scores) { i, s ->
            Card(Modifier.fillMaxWidth().clickable { onPlay(i) }) {
                Column(Modifier.padding(12.dp)) {
                    Text(s.title, style = MaterialTheme.typography.titleMedium)
                    runCatching { s.notes }.getOrNull()?.let { notes ->
                        Text(NoteNames.preview(notes, flute.saMidi, settings.naming), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${s.bpm} BPM · ${runCatching { s.notes.size }.getOrDefault(0)} notes", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlay(i) }) { Text("Jouer") }
                        OutlinedButton(onClick = { editing = i }) { Text("Modifier") }
                    }
                }
            }
        }
    }

    editing?.let { idx ->
        ScoreEditor(
            saMidi = flute.saMidi,
            naming = settings.naming,
            initial = scores.getOrNull(idx) ?: Score("Nouvelle partition", 70, "S R G m P"),
            onSave = { s ->
                vm.updateScores(if (idx < 0) scores + s else scores.toMutableList().also { it[idx] = s })
                editing = null
            },
            onDelete = if (idx >= 0) ({ vm.updateScores(scores.filterIndexed { j, _ -> j != idx }); editing = null }) else null,
            onClose = { editing = null },
        )
    }
}

@Composable
private fun ScoreEditor(saMidi: Int, naming: NoteNaming, initial: Score, onSave: (Score) -> Unit, onDelete: (() -> Unit)?, onClose: () -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var bpm by remember { mutableStateOf(initial.bpm.toString()) }
    var text by remember { mutableStateOf(initial.text) }
    val parsed = runCatching { SargamParser.parse(text) }
    val error = parsed.exceptionOrNull()?.message

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Partition") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titre") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(bpm, { bpm = it.filter(Char::isDigit) }, label = { Text("Tempo (BPM)") })
                OutlinedTextField(text, { text = it }, label = { Text("Notes") }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
                parsed.getOrNull()?.let { Text("Aperçu : " + NoteNames.preview(it, saMidi, naming, max = 40), style = MaterialTheme.typography.bodyMedium) }
                Text(error ?: "✓ Partition valide", color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Text(
                    "Aide : S R G m P D N = " + listOf(Swara.SA, Swara.RE, Swara.GA, Swara.MA, Swara.PA, Swara.DHA, Swara.NI)
                        .joinToString(" ") { NoteNames.pitchName(it, saMidi, naming) } +
                        " · minuscule r g d n = un demi-ton plus bas (komal) · M = un demi-ton plus haut (tivra) · " +
                        "S' = aigu · .P = grave · « - » prolonge d'un temps · S:0.5 = demi-temps · _ = silence · | = barre",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = {
                onSave(Score(title.ifBlank { "Sans titre" }, bpm.toIntOrNull()?.coerceIn(20, 300) ?: 70, text))
            }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Supprimer") } }
                TextButton(onClick = onClose) { Text("Annuler") }
            }
        },
    )
}
