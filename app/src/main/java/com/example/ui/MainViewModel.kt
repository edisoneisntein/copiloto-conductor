package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.compat.HonorCompatibilityManager
import com.example.compat.HonorDiagnosticReport
import com.example.data.OfferRepository
import com.example.data.RulesRepository
import com.example.model.CaptureSource
import com.example.model.EventLog
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.model.OfferData
import com.example.model.ProfitabilityRules
import com.example.model.ReaderRuntimeState
import com.example.model.ReaderSettings
import com.example.parser.OfferParser
import com.example.profitability.MultiPlatformComparison
import com.example.profitability.OfferComparisonEngine
import com.example.profitability.ProfitabilityCalculator
import com.example.profitability.ProfitabilityEvaluation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination {
    CONTROL,
    RULES,
    TEST_MODE,
    LOGS_HISTORY,
    HONOR_GUIDE
}

data class TestModeState(
    val inputText: String = "",
    val parsedResult: OfferData? = null,
    val parsedEvaluation: ProfitabilityEvaluation? = null,
    val comparisonPreview: MultiPlatformComparison? = null,
    val lastSavedMessage: String? = null
)

data class MainUiState(
    val runtime: ReaderRuntimeState = ReaderRuntimeState(),
    val latestOffer: OfferData? = null,
    val latestEvaluation: ProfitabilityEvaluation? = null,
    val recentComparison: MultiPlatformComparison? = null,
    val offerHistory: List<OfferData> = emptyList(),
    val offerEvaluations: Map<Long, ProfitabilityEvaluation> = emptyMap(),
    val eventLogs: List<EventLog> = emptyList(),
    val settings: ReaderSettings = ReaderSettings(),
    val testMode: TestModeState = TestModeState(),
    val selectedLogFilter: LogLevel? = null,
    val rulesErrorMessage: String? = null,
    val honorDiagnostic: HonorDiagnosticReport? = null
)

class MainViewModel(
    private val repository: OfferRepository,
    private val rulesRepository: RulesRepository,
    private val parser: OfferParser,
    private val profitabilityCalculator: ProfitabilityCalculator,
    private val comparisonEngine: OfferComparisonEngine,
    private val honorCompatibilityManager: HonorCompatibilityManager
) : ViewModel() {

    private val _testModeState = MutableStateFlow(TestModeState())
    private val _selectedLogFilter = MutableStateFlow<LogLevel?>(null)
    private val _rulesError = MutableStateFlow<String?>(null)
    private val _honorDiagnostic = MutableStateFlow(
        honorCompatibilityManager.runDiagnostic(repository.runtimeState.value.isMediaProjectionActive)
    )

    private val baseDataFlow = combine(
        repository.runtimeState,
        repository.latestOffer,
        repository.allOffers,
        repository.recentLogs,
        repository.settings
    ) { runtime, latest, history, logs, settings ->
        BaseData(runtime, latest, history, logs, settings)
    }

    private val uiAuxiliaryFlow = combine(
        _testModeState,
        _selectedLogFilter,
        _rulesError,
        _honorDiagnostic
    ) { testMode, filter, rulesErr, diag ->
        AuxData(testMode, filter, rulesErr, diag)
    }

    val uiState: StateFlow<MainUiState> = combine(
        baseDataFlow,
        uiAuxiliaryFlow
    ) { base, aux ->
        val rules = base.settings.rules
        val latestEval = base.latest?.let { profitabilityCalculator.evaluate(it, rules) }
        val historyEvals = base.history.associate { it.id to profitabilityCalculator.evaluate(it, rules) }
        val comparison = comparisonEngine.compareOffers(base.history, rules)

        val refreshedTestEval = aux.testMode.parsedResult?.let {
            profitabilityCalculator.evaluate(it, rules)
        }
        val refreshedTestComparison = aux.testMode.comparisonPreview?.let { prev ->
            val u = prev.uberSnapshot?.offer
            val i = prev.inDriveSnapshot?.offer
            if (u != null && i != null) comparisonEngine.comparePair(u, i, rules) else prev
        }

        MainUiState(
            runtime = base.runtime,
            latestOffer = base.latest,
            latestEvaluation = latestEval,
            recentComparison = comparison,
            offerHistory = base.history,
            offerEvaluations = historyEvals,
            eventLogs = base.logs,
            settings = base.settings,
            testMode = aux.testMode.copy(
                parsedEvaluation = refreshedTestEval,
                comparisonPreview = refreshedTestComparison
            ),
            selectedLogFilter = aux.filter,
            rulesErrorMessage = aux.rulesErr,
            honorDiagnostic = aux.diag
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(honorDiagnostic = _honorDiagnostic.value)
    )

    private data class BaseData(
        val runtime: ReaderRuntimeState,
        val latest: OfferData?,
        val history: List<OfferData>,
        val logs: List<EventLog>,
        val settings: ReaderSettings
    )

    private data class AuxData(
        val testMode: TestModeState,
        val filter: LogLevel?,
        val rulesErr: String?,
        val diag: HonorDiagnosticReport
    )

    fun refreshHonorDiagnostic() {
        val isProj = repository.runtimeState.value.isMediaProjectionActive
        _honorDiagnostic.value = honorCompatibilityManager.runDiagnostic(isProj)
    }

    fun updateTestInput(text: String) {
        _testModeState.update { it.copy(inputText = text, lastSavedMessage = null) }
    }

    fun runManualParser() {
        val raw = _testModeState.value.inputText
        val parsed = parser.parse(
            rawText = raw,
            source = CaptureSource.MANUAL_TEST,
            sourcePackage = null
        )
        val rules = uiState.value.settings.rules
        val evaluation = profitabilityCalculator.evaluate(parsed, rules)

        _testModeState.update {
            it.copy(
                parsedResult = parsed,
                parsedEvaluation = evaluation,
                comparisonPreview = null,
                lastSavedMessage = null
            )
        }
        viewModelScope.launch {
            repository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.PARSER,
                message = "Prueba manual [${parsed.ridePlatform.shortLabel}]: ${evaluation.verdict.labelEs} · tarifa=${parsed.currencySymbol ?: ""}${parsed.offeredFare ?: "N/D"} (${evaluation.evaluationTimeMicros} µs)",
                details = evaluation.reasons.joinToString(" | ")
            )
        }
    }

    fun runDualPlatformTestComparison(uberRaw: String, inDriveRaw: String) {
        val now = System.currentTimeMillis()
        val uberOffer = parser.parse(uberRaw, CaptureSource.MANUAL_TEST, "com.ubercab.driver", now)
        val inDriveOffer = parser.parse(inDriveRaw, CaptureSource.MANUAL_TEST, "sinet.startup.inDriver", now)
        val rules = uiState.value.settings.rules
        val comparison = comparisonEngine.comparePair(uberOffer, inDriveOffer, rules, now)

        val focusEval = comparison.winnerEvaluation ?: comparison.uberEvaluation ?: comparison.inDriveEvaluation
        _testModeState.update {
            it.copy(
                parsedResult = focusEval?.offer,
                parsedEvaluation = focusEval,
                comparisonPreview = comparison,
                lastSavedMessage = null
            )
        }
        viewModelScope.launch {
            repository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.COMPARISON,
                message = "Comparativa Prueba Uber vs inDrive: ${comparison.comparisonSummary}"
            )
        }
    }

    fun clearTestInput() {
        _testModeState.value = TestModeState()
    }

    fun saveCurrentTestOfferToHistory() {
        val offer = _testModeState.value.parsedResult ?: return
        viewModelScope.launch {
            repository.saveOffer(offer)
            comparisonEngine.recordDetectedOffer(offer)
            repository.logEvent(
                level = LogLevel.OFFER,
                component = LogComponent.PARSER,
                message = "Resultado de Modo Prueba [${offer.ridePlatform.shortLabel}] guardado en historial local.",
                details = offer.parserDiagnostics
            )
            _testModeState.update {
                it.copy(lastSavedMessage = "Guardado en historial local como prueba manual.")
            }
        }
    }

    fun saveProfitabilityRules(rules: ProfitabilityRules, onSaved: () -> Unit) {
        viewModelScope.launch {
            val result = rulesRepository.saveRules(rules)
            if (!result.isValid) {
                _rulesError.value = result.errorMessage
                return@launch
            }
            _rulesError.value = null
            repository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.PROFITABILITY,
                message = "Reglas guardadas (${rules.vehicleName}): costo $${rules.operatingCostPerKm.toInt()}/km, bruto mín $${rules.minGrossFarePerKm.toInt()}/km, neto obj $${rules.targetNetProfitPerHour.toInt()}/h, seg +${rules.safetyBufferMinutes}m."
            )
            onSaved()
        }
    }

    fun resetProfitabilityRules(onReset: () -> Unit) {
        viewModelScope.launch {
            rulesRepository.resetDefaults()
            _rulesError.value = null
            repository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.PROFITABILITY,
                message = "Configuración restablecida a parámetros base Chevrolet Tracker 2014 1.8 (COP)."
            )
            onReset()
        }
    }

    fun clearRulesError() {
        _rulesError.value = null
    }

    fun selectLogFilter(level: LogLevel?) {
        _selectedLogFilter.value = level
    }

    fun deleteOffer(id: Long) {
        viewModelScope.launch { repository.deleteOffer(id) }
    }

    fun clearAllOffers() {
        viewModelScope.launch {
            repository.clearAllOffers()
            comparisonEngine.clearRegistry()
            repository.logEvent(
                level = LogLevel.INFO,
                component = LogComponent.SYSTEM,
                message = "Historial local de ofertas eliminado por el usuario."
            )
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch { repository.clearAllLogs() }
    }

    fun logUiMessage(level: LogLevel, component: LogComponent, message: String) {
        viewModelScope.launch { repository.logEvent(level, component, message) }
    }

    fun setDebounceMillis(millis: Long) {
        viewModelScope.launch { repository.setDebounceMillis(millis) }
    }

    fun setAutoOcrFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoOcrFallbackEnabled(enabled) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setOverlayEnabled(enabled) }
    }

    fun setIncludeRawDumpInLogs(enabled: Boolean) {
        viewModelScope.launch { repository.setIncludeRawDumpInLogs(enabled) }
    }

    class Factory(
        private val repository: OfferRepository,
        private val rulesRepository: RulesRepository,
        private val parser: OfferParser,
        private val profitabilityCalculator: ProfitabilityCalculator,
        private val comparisonEngine: OfferComparisonEngine,
        private val honorCompatibilityManager: HonorCompatibilityManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                repository,
                rulesRepository,
                parser,
                profitabilityCalculator,
                comparisonEngine,
                honorCompatibilityManager
            ) as T
        }
    }
}
