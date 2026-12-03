package org.openband.companion.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.openband.companion.core.database.DataVault
import org.openband.companion.core.privacy.NetworkMode
import org.openband.companion.core.privacy.NetworkModeRepository

enum class ExportKind { JSON, CSV_ZIP }

/** Outcome of an export or delete; the screen maps it to a string resource. */
enum class DataMessage { EXPORT_OK, EXPORT_FAILED, DELETE_OK, DELETE_FAILED }

class SettingsViewModel(
    private val modeRepository: NetworkModeRepository,
    private val vault: () -> DataVault,
    /** False in the `offline` flavor: the mode is fixed and not shown as a choice. */
    val networkSelectable: Boolean,
) : ViewModel() {

    val networkMode: StateFlow<NetworkMode> = modeRepository.mode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NetworkMode.OFFLINE)

    private val _message = MutableStateFlow<DataMessage?>(null)
    val message: StateFlow<DataMessage?> = _message

    fun setMode(mode: NetworkMode) {
        if (!networkSelectable) return
        viewModelScope.launch { modeRepository.setMode(mode) }
    }

    fun export(kind: ExportKind, open: () -> OutputStream?) {
        viewModelScope.launch {
            _message.value = try {
                val out = open() ?: error("cannot open file")
                out.use { if (kind == ExportKind.JSON) vault().exportJson(it) else vault().exportCsvZip(it) }
                DataMessage.EXPORT_OK
            } catch (e: Exception) {
                DataMessage.EXPORT_FAILED
            }
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            _message.value = try {
                vault().wipeAll()
                DataMessage.DELETE_OK
            } catch (e: Exception) {
                DataMessage.DELETE_FAILED
            }
        }
    }

    fun clearMessage() { _message.value = null }

    companion object {
        fun factory(repo: NetworkModeRepository, vault: () -> DataVault, networkSelectable: Boolean) =
            viewModelFactory { initializer { SettingsViewModel(repo, vault, networkSelectable) } }
    }
}
