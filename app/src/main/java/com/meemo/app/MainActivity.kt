package com.meemo.app

import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meemo.app.overlay.MeemoFloatingOrbService
import com.meemo.app.service.MeemoForegroundService
import com.meemo.app.ui.MeemoViewModel
import com.meemo.app.ui.hud.MeemoHudScreen
import com.meemo.app.ui.theme.MeemoTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MeemoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            MeemoTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                MeemoHudScreen(
                    uiState = uiState,
                    onSubmitName = viewModel::submitPreferredName,
                    onClearName = viewModel::clearPreferredName,
                    onClearValidationError = viewModel::clearValidationError,
                    onStartOrStopListening = viewModel::startOrStopListening,
                    onRequestMicRationale = viewModel::requestShowMicRationale,
                    onMicPermissionDenied = viewModel::onMicPermissionDenied,
                    onToggleContinuous = viewModel::toggleContinuousListening,
                    onSetContinuous = viewModel::setContinuousListening,
                    onSetMuteBeep = viewModel::setMuteMicBeep,
                    onMuteTapped = viewModel::toggleMute,
                    onStopSpeaking = viewModel::stopSpeaking,
                    onSendChatMessage = viewModel::sendChatMessage,
                    onClearChat = viewModel::clearChat,
                    onSaveAiConfig = viewModel::saveAiConfig,
                    onClearAiKey = viewModel::clearAiApiKey,
                    onSelectVoiceMood = viewModel::selectVoiceMood,
                    onSaveCloudTtsConfig = viewModel::saveCloudTtsConfig,
                    onClearCloudTtsKey = viewModel::clearCloudTtsKey,
                    onInstallHdVoices = viewModel::openInstallHdVoicePack,
                    onOpenSetupWizard = viewModel::openSetupWizard,
                    onCompleteSetupWizard = viewModel::completeSetupWizard,
                    onToggleOfflineFallback429 = viewModel::setAllowOfflineFallbackOn429,
                    onUseOfflineVoicePrimary = viewModel::useOfflineVoicePackPrimary,
                    onKeepLedaVoicePrimary = viewModel::keepLedaVoicePrimary,
                    onOpenQuickKeyDialog = { viewModel.openQuickKeyDialog() },
                    onDismissApiKeyDialog = viewModel::dismissApiKeyDialog,
                    onApplyQuickApiKey = viewModel::applyQuickApiKey,
                    onAddMemory = viewModel::addMemory,
                    onDeleteMemory = viewModel::deleteMemory,
                    onClearAllMemories = viewModel::clearAllMemories,
                    onPauseOrResumeTapped = viewModel::onPauseOrResumeTapped,
                    onMinimizeTapped = {
                        viewModel.onAppBackgrounded()
                        if (MeemoFloatingOrbService.start(this)) {
                            moveTaskToBack(true)
                        } else {
                            viewModel.onMinimizeTapped()
                        }
                    },
                    onEndSessionTapped = {
                        MeemoFloatingOrbService.stop(this)
                        MeemoForegroundService.stop(this)
                        viewModel.onEndSessionTapped()
                    },
                    onAppBackgrounded = viewModel::onAppBackgrounded,
                    onAppResumed = viewModel::onAppResumed,
                    onToggleReducedMotion = viewModel::toggleReducedMotion,
                    onSelectVoice = viewModel::selectTtsVoice,
                    onRateChanged = viewModel::setTtsRate,
                    onPitchChanged = viewModel::setTtsPitch,
                    onTestVoice = viewModel::testVoice,
                    onPreviewState = viewModel::previewState,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                    onToggleScreenNumbers = viewModel::toggleScreenNumbers,
                    onTestCursorGlide = viewModel::testCursorGlide,
                    onHideCursorOverlay = viewModel::hideCursorOverlay,
                    onUseOllamaPreset = viewModel::useOllamaLocalPreset,
                    onOllamaModelReady = viewModel::activateOllamaModel,
                    onDismissOllamaSetup = viewModel::dismissOllamaSetupDialog,
                    onDismissNotice = viewModel::dismissNotice
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MeemoFloatingOrbService.stop(this)
    }

    /**
     * Automatically spawns the floating MEEMO anime girl avatar when the user leaves the app
     * (as long as overlay permission is granted and the user didn't explicitly tap End!).
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations &&
            !viewModel.uiState.value.isSessionEnded &&
            Settings.canDrawOverlays(this)
        ) {
            MeemoFloatingOrbService.start(this)
        }
    }
}
