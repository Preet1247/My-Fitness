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

class SettingsViewModel(
    private val modeRepository: NetworkModeRepository,
    private val vault: () -> DataVault,
    /** False in the `offline` flavor: the mode is fixed and not shown as a choice. */
    val networkSelectable: Boolean,
) : ViewModel() {

    val networkMode: StateFlow<NetworkMode> = modeRepository.mode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NetworkMode.OFFLINE)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun setMode(mode: NetworkMode) {
        if (!networkSelectable) return
        viewModelScope.launch { modeRepository.setMode(mode) }
    }

    fun export(kind: ExportKind, open: () -> OutputStream?) {
        viewModelScope.launch {
            _message.value = try {
                val out = open() ?: error("cannot open file")
                out.use { if (kind == ExportKind.JSON) vault().exportJson(it) else vault().exportCsvZip(it) }
                "Export written"
            } catch (e: Exception) {
                "Export failed: ${e.javaClass.simpleName}"
            }
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            _message.value = try {
                vault().wipeAll()
                "All data deleted"
            } catch (e: Exception) {
                "Delete failed: ${e.javaClass.simpleName}"
            }
        }
    }

    fun clearMessage() { _message.value = null }

    companion object {
        fun factory(repo: NetworkModeRepository, vault: () -> DataVault, networkSelectable: Boolean) =
            viewModelFactory { initializer { SettingsViewModel(repo, vault, networkSelectable) } }
    }
}
