package com.bansuriflow.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bansuriflow.audio.PitchListener
import com.bansuriflow.core.FluteConfig
import com.bansuriflow.core.MatchedNote
import com.bansuriflow.core.NoteMatcher
import com.bansuriflow.core.Score
import com.bansuriflow.data.AppSettings
import com.bansuriflow.data.Storage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Ce que le micro entend en ce moment. */
data class LiveState(
    val listening: Boolean = false,
    val hz: Double? = null,
    val rms: Double = 0.0,
    val match: MatchedNote? = null,
    val error: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val storage = Storage(app)

    private val _flute = MutableStateFlow(storage.loadFlute())
    val flute: StateFlow<FluteConfig> = _flute.asStateFlow()

    private val _scores = MutableStateFlow(storage.loadScores())
    val scores: StateFlow<List<Score>> = _scores.asStateFlow()

    private val _settings = MutableStateFlow(storage.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _live = MutableStateFlow(LiveState())
    val live: StateFlow<LiveState> = _live.asStateFlow()

    private var listenJob: Job? = null
    private var smoothedHz: Double? = null

    fun updateFlute(c: FluteConfig) { _flute.value = c; storage.saveFlute(c) }
    fun updateSettings(s: AppSettings) { _settings.value = s; storage.saveSettings(s) }
    fun updateScores(s: List<Score>) { _scores.value = s; storage.saveScores(s) }

    fun exportFlute(): String = storage.exportFlute(_flute.value)
    fun importFlute(text: String): Boolean =
        runCatching { updateFlute(storage.importFlute(text)) }.isSuccess

    fun startListening() {
        if (listenJob?.isActive == true) return
        listenJob = viewModelScope.launch {
            _live.value = LiveState(listening = true)
            try {
                PitchListener.readings { _settings.value.minRms }.collect { r ->
                    // Léger lissage pour un affichage stable, remis à zéro si la note change franchement
                    val hz = r.hz?.let { new ->
                        val prev = smoothedHz
                        if (prev == null || kotlin.math.abs(NoteMatcher.centsBetween(new, prev)) > 60) new
                        else prev * 0.6 + new * 0.4
                    }
                    smoothedHz = hz
                    val match = hz?.let { NoteMatcher.match(it, _flute.value, _settings.value.toleranceCents) }
                    _live.value = LiveState(true, hz, r.rms, match)
                }
            } catch (e: Exception) {
                _live.value = LiveState(false, error = e.message ?: "Micro indisponible")
            }
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        smoothedHz = null
        _live.value = LiveState()
    }

    override fun onCleared() { stopListening() }
}
