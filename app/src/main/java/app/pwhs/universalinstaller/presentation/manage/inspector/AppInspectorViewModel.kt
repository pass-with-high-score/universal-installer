package app.pwhs.universalinstaller.presentation.manage.inspector

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.provider.PrivilegedExecutor
import app.pwhs.universalinstaller.domain.provider.PrivilegedProvider
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppInspectorViewModel(
    private val application: Application,
    private val privilegedProvider: PrivilegedProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppInspectorUiState())
    val uiState: StateFlow<AppInspectorUiState> = _uiState.asStateFlow()

    private var currentPackageName: String = ""

    fun load(packageName: String) {
        currentPackageName = packageName
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val loaded = AppInspectorLoader.load(application, packageName)
            val privilegedReady = privilegedProvider.isPrivilegedAvailable()
            _uiState.value = loaded.copy(privilegedReady = privilegedReady)
        }
    }

    fun launchActivity(component: AppComponentItem) {
        viewModelScope.launch {
            if (component.exported) {
                val directOk = runCatching {
                    val intent = Intent().apply {
                        setComponent(ComponentName(component.packageName, component.className))
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    application.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (directOk) return@launch
            }

            val executor = privilegedProvider.resolveExecutor()
            if (executor == null) {
                _uiState.update {
                    it.copy(actionMessage = application.getString(R.string.inspector_launch_requires_privileged))
                }
                return@launch
            }

            val result = when (executor) {
                PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.startActivity(
                    component.packageName,
                    component.className,
                )
                PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                    val res = Shell.cmd("am start -n ${component.packageName}/${component.className}").exec()
                    if (res.isSuccess) Result.success(res.out.joinToString("\n"))
                    else Result.failure(RuntimeException(res.err.joinToString("\n").ifBlank { "am start failed" }))
                }
            }
            if (result.isFailure) {
                _uiState.update {
                    it.copy(
                        actionMessage = application.getString(
                            R.string.inspector_launch_failed,
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                }
            }
        }
    }

    fun toggleComponent(component: AppComponentItem, enable: Boolean) {
        if (component.packageName == application.packageName) {
            _uiState.update {
                it.copy(actionMessage = application.getString(R.string.inspector_toggle_self_blocked))
            }
            return
        }
        viewModelScope.launch {
            val executor = privilegedProvider.resolveExecutor()
            if (executor == null) {
                _uiState.update {
                    it.copy(actionMessage = application.getString(R.string.manage_privileged_unavailable))
                }
                return@launch
            }
            val result = when (executor) {
                PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.setComponentEnabled(
                    component.packageName,
                    component.className,
                    enable,
                )
                PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                    val cmd = if (enable) "pm enable ${component.packageName}/${component.className}"
                    else "pm disable ${component.packageName}/${component.className}"
                    val res = Shell.cmd(cmd).exec()
                    if (res.isSuccess) Result.success(res.out.joinToString("\n"))
                    else Result.failure(RuntimeException(res.err.joinToString("\n").ifBlank { "pm failed" }))
                }
            }
            if (result.isSuccess) {
                _uiState.update { state ->
                    state.copy(
                        components = state.components.map { item ->
                            if (item.className == component.className && item.type == component.type) {
                                item.copy(enabled = enable)
                            } else item
                        },
                        actionMessage = application.getString(
                            if (enable) R.string.inspector_component_enabled else R.string.inspector_component_disabled,
                            component.shortName,
                        ),
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        actionMessage = application.getString(
                            R.string.inspector_component_toggle_failed,
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }
}
