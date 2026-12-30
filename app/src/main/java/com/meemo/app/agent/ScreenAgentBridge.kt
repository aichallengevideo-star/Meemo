package com.meemo.app.agent

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

data class ScreenAgentStatus(
    val isServiceEnabled: Boolean = false,
    val showingNumbers: Boolean = false,
    val cursorVisible: Boolean = false,
    val lastElementsCount: Int = 0,
    val activePackage: String = "",
    val lastActionMessage: String = ""
)

/**
 * Safe in-process bridge between MEEMO UI/ViewModel and [MeemoAccessibilityService].
 */
object ScreenAgentBridge {

    @Volatile
    private var serviceRef: WeakReference<MeemoAccessibilityService>? = null

    private val _status = MutableStateFlow(ScreenAgentStatus())
    val status: StateFlow<ScreenAgentStatus> = _status.asStateFlow()

    fun attach(service: MeemoAccessibilityService) {
        serviceRef = WeakReference(service)
        _status.update { it.copy(isServiceEnabled = true, lastActionMessage = "Skydive Cursor ready!") }
    }

    fun detach(service: MeemoAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
        _status.update {
            it.copy(
                isServiceEnabled = false,
                showingNumbers = false,
                cursorVisible = false,
                lastElementsCount = 0
            )
        }
    }

    fun getService(): MeemoAccessibilityService? = serviceRef?.get()

    fun updateStatus(transform: (ScreenAgentStatus) -> ScreenAgentStatus) {
        _status.update(transform)
    }

    fun isAccessibilitySettingEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabledServices.contains("${context.packageName}/", ignoreCase = true) ||
            serviceRef?.get() != null
    }
}
