package com.meemo.app.wakeword

/**
 * Phase 6 Wake-Word ("Hey Meemo") integration boundary.
 * Ready for an Apache-2.0 local engine (Sherpa-ONNX KeywordSpotter or openWakeWord ONNX).
 * Per PRD §8 & §14: Never claims guaranteed 24/7 always-on listening after force-stop/OEM kill.
 */
interface WakeWordEngine {
    val engineName: String
    val isModelLoaded: Boolean
    fun start(onWakeDetected: () -> Unit): Boolean
    fun stop()
}

class PendingSherpaOnnxWakeWordEngine : WakeWordEngine {
    override val engineName: String = "Sherpa-ONNX KWS (Model pending)"
    override val isModelLoaded: Boolean = false

    override fun start(onWakeDetected: () -> Unit): Boolean {
        // Honest stub: local .onnx keyword model is not bundled yet (keeps APK tiny!).
        return false
    }

    override fun stop() = Unit
}
