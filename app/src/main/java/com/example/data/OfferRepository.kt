package com.example.data

import com.example.data.local.EventLogDao
import com.example.data.local.EventLogEntity
import com.example.data.local.OfferDao
import com.example.data.local.OfferEntity
import com.example.data.preferences.SettingsDataStore
import com.example.model.EventLog
import com.example.model.LogComponent
import com.example.model.LogLevel
import com.example.model.OfferData
import com.example.model.ReaderRuntimeState
import com.example.model.ReaderSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Repositorio central 100% local respaldado por Room SQLite y DataStore.
 * Coordina ofertas detectadas, registro de eventos/errores y estado en tiempo real del lector.
 */
class OfferRepository(
    private val offerDao: OfferDao,
    private val eventLogDao: EventLogDao,
    private val settingsDataStore: SettingsDataStore
) {
    val latestOffer: Flow<OfferData?> = offerDao.observeLatestOffer().map { it?.toDomain() }

    val allOffers: Flow<List<OfferData>> = offerDao.observeAllOffers().map { list ->
        list.map { it.toDomain() }
    }

    val recentLogs: Flow<List<EventLog>> = eventLogDao.observeRecentLogs(200).map { list ->
        list.map { it.toDomain() }
    }

    val settings: Flow<ReaderSettings> = settingsDataStore.settingsFlow

    private val _runtimeState = MutableStateFlow(ReaderRuntimeState())
    val runtimeState: StateFlow<ReaderRuntimeState> = _runtimeState.asStateFlow()

    fun updateRuntimeState(transform: (ReaderRuntimeState) -> ReaderRuntimeState) {
        _runtimeState.update(transform)
    }

    suspend fun saveOffer(offer: OfferData): Long {
        val id = offerDao.insertOffer(OfferEntity.fromDomain(offer))
        _runtimeState.update { it.copy(lastReadTimestampMillis = offer.timestampMillis) }
        return id
    }

    suspend fun deleteOffer(id: Long) {
        offerDao.deleteOfferById(id)
    }

    suspend fun clearAllOffers() {
        offerDao.clearAllOffers()
    }

    suspend fun logEvent(
        level: LogLevel,
        component: LogComponent,
        message: String,
        details: String? = null
    ) {
        val entry = EventLog(
            timestampMillis = System.currentTimeMillis(),
            level = level,
            component = component,
            message = message,
            details = details
        )
        eventLogDao.insertLog(EventLogEntity.fromDomain(entry))
        eventLogDao.pruneOldLogs(500)
        if (level == LogLevel.ERROR) {
            _runtimeState.update { it.copy(lastErrorMessage = message) }
        }
    }

    suspend fun clearAllLogs() {
        eventLogDao.clearAllLogs()
        _runtimeState.update { it.copy(lastErrorMessage = null) }
    }

    suspend fun setDebounceMillis(millis: Long) = settingsDataStore.setDebounceMillis(millis)
    suspend fun setAutoOcrFallbackEnabled(enabled: Boolean) = settingsDataStore.setAutoOcrFallbackEnabled(enabled)
    suspend fun setOverlayEnabled(enabled: Boolean) = settingsDataStore.setOverlayEnabled(enabled)
    suspend fun setIncludeRawDumpInLogs(enabled: Boolean) = settingsDataStore.setIncludeRawDumpInLogs(enabled)
    suspend fun updateProfitabilityRules(rules: com.example.model.ProfitabilityRules) =
        settingsDataStore.updateProfitabilityRules(rules)
    suspend fun resetProfitabilityRules() = settingsDataStore.resetProfitabilityRules()
}
