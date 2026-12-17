package com.bansuriflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bansuriflow.core.NoteNaming
import com.bansuriflow.core.Swara
import com.bansuriflow.data.AppSettings
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val flute by vm.flute.collectAsStateWithLifecycle()
    var pickLane by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    var showKey by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val laneSwaras = listOf(Swara.SA, Swara.RE, Swara.GA, Swara.MA, Swara.PA, Swara.DHA, Swara.NI)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Réglages", style = MaterialTheme.typography.headlineSmall)

        Text("Nom des notes (partout dans l'app)", style = MaterialTheme.typography.titleMedium)
        NoteNaming.entries.forEach { n ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.updateSettings(s.copy(naming = n)) }) {
                RadioButton(selected = s.naming == n, onClick = { vm.updateSettings(s.copy(naming = n)) })
                Text(n.label)
            }
        }
        Text("Seconde notation, entre parenthèses à côté", style = MaterialTheme.typography.titleMedium)
        (listOf<NoteNaming?>(null) + NoteNaming.entries.filter { it != s.naming }).forEach { n ->
            val pick = { vm.updateSettings(s.copy(secondaryNaming = n)) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { pick() }) {
                RadioButton(selected = (s.secondaryNaming?.takeIf { it != s.naming }) == n, onClick = { pick() })
                Text(n?.label ?: "Aucune")
            }
        }
        Text(
            "Exemple : " + com.bansuriflow.core.NoteNames.display(Swara.RE, 0, 60, s.naming),
            style = MaterialTheme.typography.bodySmall,
        )

        Text("Couleurs des notes (touchez une pastille pour ouvrir le nuancier)", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            laneSwaras.forEach { sw ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val current = noteColor(sw, 0, s).toArgb().toLong() and 0xFFFFFFFFL
                    Box(
                        Modifier.size(38.dp).background(Color(current.toInt()), CircleShape)
                            .border(1.dp, Color.Gray, CircleShape)
                            .clickable { pickLane = sw.lane },
                    )
                    Text(com.bansuriflow.core.NoteNames.pitchName(sw, flute.saMidi, s.naming), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TextButton(onClick = { vm.updateSettings(s.withDefaultColors()) }) { Text("Arc-en-ciel par défaut") }
        Text("Par défaut, arc-en-ciel selon la hauteur : graves en rouge et orange, aiguës vers le bleu et le violet. Une couleur choisie à la main reste la vôtre.",
            style = MaterialTheme.typography.bodySmall)

        Text("Sensibilité du micro : ${"%.3f".format(s.minRms)}", style = MaterialTheme.typography.titleMedium)
        Text("Plus à gauche = réagit aux sons faibles ; plus à droite = ignore le bruit de fond.", style = MaterialTheme.typography.bodySmall)
        Slider(value = s.minRms.toFloat(), onValueChange = { vm.updateSettings(s.copy(minRms = it.toDouble())) }, valueRange = 0.002f..0.08f)

        Text("Niveau de jeu", style = MaterialTheme.typography.titleMedium)
        Text(
            "Facile : pas besoin d'être pile dans le temps, moins de points. Moyen : équilibré. " +
                "Difficile : il faut attaquer exactement au bon moment, beaucoup plus de points.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            com.bansuriflow.core.Difficulty.entries.forEach { d ->
                val sel = s.difficulty == d
                androidx.compose.material3.OutlinedButton(
                    onClick = { vm.updateSettings(s.copy(difficulty = d)) },
                    colors = if (sel) androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else androidx.compose.material3.ButtonDefaults.outlinedButtonColors(),
                ) { Text(d.label + if (sel) " ✓" else "") }
            }
        }

        Text("Tolérance de justesse : ${s.toleranceCents} cents", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.toleranceCents.toFloat(), onValueChange = { vm.updateSettings(s.copy(toleranceCents = it.roundToInt())) }, valueRange = 10f..50f)

        Text("Espacement des notes (vitesse visuelle) : ${s.pixelsPerBeat}", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.pixelsPerBeat.toFloat(), onValueChange = { vm.updateSettings(s.copy(pixelsPerBeat = it.roundToInt())) }, valueRange = 50f..250f)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Afficher le doigté pendant le jeu", Modifier.weight(1f))
            Switch(checked = s.showFingeringsInPlay, onCheckedChange = { vm.updateSettings(s.copy(showFingeringsInPlay = it)) })
        }

        Text("IA (photos de partitions, recherche d'airs)", style = MaterialTheme.typography.titleMedium)
        val builtIn = com.bansuriflow.ai.AiClient.builtInKey.isNotBlank()
        Text(
            when {
                s.geminiApiKey.isNotBlank() -> "Votre clé ${s.aiProvider.label} est utilisée (…${s.geminiApiKey.takeLast(4)})."
                builtIn -> "L'app utilise sa clé Groq intégrée : rien à faire. Vous pouvez quand même mettre votre propre clé ci-dessous (utile si la limite gratuite partagée est atteinte)."
                else -> "Aucune IA disponible. Ajoutez une clé gratuite (Groq, Gemini ou autre) : sans carte bancaire."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        Text("Fournisseur de ma clé personnelle", style = MaterialTheme.typography.bodyMedium)
        com.bansuriflow.ai.AiProvider.entries.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.updateSettings(s.copy(aiProvider = p, aiModel = "")) }) {
                RadioButton(selected = s.aiProvider == p, onClick = { vm.updateSettings(s.copy(aiProvider = p, aiModel = "")) })
                Text(p.label)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedButton(onClick = { showKey = true }) {
                Text(if (s.geminiApiKey.isBlank()) "Ajouter ma clé" else "Changer la clé")
            }
            if (s.geminiApiKey.isNotBlank()) TextButton(onClick = { vm.updateSettings(s.copy(geminiApiKey = "")) }) { Text("Effacer ma clé") }
        }
        androidx.compose.material3.OutlinedTextField(
            value = s.aiModel, onValueChange = { vm.updateSettings(s.copy(aiModel = it)) },
            label = { Text("Modèle (facultatif)") }, singleLine = true,
            placeholder = { Text(s.aiProvider.textModel.ifBlank { "ex. nom-du-modèle" }) },
        )
        if (s.aiProvider == com.bansuriflow.ai.AiProvider.CUSTOM) androidx.compose.material3.OutlinedTextField(
            value = s.aiBaseUrl, onValueChange = { vm.updateSettings(s.copy(aiBaseUrl = it)) },
            label = { Text("Adresse du service (…/v1)") }, singleLine = true,
        )
        Text(
            when (s.aiProvider) {
                com.bansuriflow.ai.AiProvider.GROQ -> "Vide = modèles conseillés : ${s.aiProvider.textModel} (texte) et ${s.aiProvider.visionModel} (photos)."
                com.bansuriflow.ai.AiProvider.GEMINI -> "Vide = ${s.aiProvider.textModel}. En cas d'erreur « modèle introuvable », essayez « gemini-2.5-flash »."
                else -> "Indiquez le nom exact du modèle (il doit savoir lire les images pour les photos de partitions)."
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
    pickLane?.let { lane ->
        ColorPickerDialog(
            title = "Couleur de " + com.bansuriflow.core.NoteNames.pitchName(laneSwaras[lane], flute.saMidi, s.naming),
            initial = noteColor(laneSwaras[lane], 0, s).toArgb().toLong() and 0xFFFFFFFFL,
            onPick = { c -> vm.updateSettings(s.withLaneColor(lane, c)) },
            onClose = { pickLane = null },
        )
    }
    if (showKey) {
        ProviderKeyDialog(
            provider = s.aiProvider,
            current = s.geminiApiKey,
            onSave = { vm.updateSettings(s.copy(geminiApiKey = it.trim())); showKey = false },
            onClose = { showKey = false },
        )
    }
}

/** Saisie de la clé personnelle pour le fournisseur choisi (avec un lien pour la créer). */
@Composable
private fun ProviderKeyDialog(provider: com.bansuriflow.ai.AiProvider, current: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var key by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(current) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ma clé ${provider.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (provider.keyUrl.isNotBlank()) {
                    Text("Créez une clé gratuite sur le site de ${provider.label}, copiez-la, puis collez-la ici.")
                    androidx.compose.material3.OutlinedButton(onClick = { uriHandler.openUri(provider.keyUrl) }) { Text("Créer ma clé") }
                } else Text("Collez la clé de votre service (compatible OpenAI), puis indiquez son adresse et son modèle dans Réglages.")
                androidx.compose.material3.OutlinedTextField(key, { key = it }, label = { Text("Clé") }, singleLine = true)
                Text("La clé reste sur votre téléphone. Elle n'est envoyée qu'à ${provider.label}, quand vous utilisez l'IA.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = key.isNotBlank(), onClick = { onSave(key) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}
