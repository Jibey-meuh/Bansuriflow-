package com.bansuriflow.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bansuriflow.core.HoleState
import com.bansuriflow.core.Octave
import com.bansuriflow.core.Swara
import com.bansuriflow.data.AppSettings

/** Couleur d'une note : couleur de sa colonne, plus claire à l'aigu, plus sombre au grave. */
fun noteColor(swara: Swara, octave: Int, settings: AppSettings): Color {
    val base = Color(settings.laneColors.getOrElse(swara.lane) { 0xFFFFFFFF }.toInt())
    return when {
        octave >= Octave.TAR -> lerp(base, Color.White, 0.35f)
        octave <= Octave.MANDRA -> lerp(base, Color.Black, 0.35f)
        else -> base
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t,
    1f,
)

/**
 * Schéma de doigté : l'embouchure à gauche, puis les trous de gauche à droite.
 * Rond plein = bouché, demi-rond = à moitié, rond vide = ouvert.
 * Si [onHoleClick] est fourni, toucher un trou change son état.
 */
@Composable
fun FingeringDiagram(
    holes: List<HoleState>,
    modifier: Modifier = Modifier,
    holeSize: Dp = 22.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onHoleClick: ((Int) -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // Embouchure
        Box(
            Modifier.size(holeSize * 0.6f).background(color.copy(alpha = 0.25f), CircleShape),
        )
        Spacer(Modifier.width(holeSize * 0.4f))
        holes.forEachIndexed { i, state ->
            val m = Modifier.size(holeSize).let { if (onHoleClick != null) it.clickable { onHoleClick(i) } else it }
            Canvas(m) {
                val r = size.minDimension / 2 - 2f
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(color, r, c, style = Stroke(3f))
                when (state) {
                    HoleState.CLOSED -> drawCircle(color, r, c)
                    HoleState.HALF -> drawArc(color, 90f, 180f, true, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
                    HoleState.OPEN -> {}
                }
            }
        }
    }
}

@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = onMinus, Modifier.padding(horizontal = 4.dp)) { Text("−") }
        Text(value, Modifier.width(72.dp), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton(onClick = onPlus, Modifier.padding(horizontal = 4.dp)) { Text("+") }
    }
}

fun HoleState.next() = when (this) {
    HoleState.OPEN -> HoleState.CLOSED
    HoleState.CLOSED -> HoleState.HALF
    HoleState.HALF -> HoleState.OPEN
}
