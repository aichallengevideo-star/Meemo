# MEEMO — Native Android AI Companion

MEEMO is a native Kotlin + Jetpack Compose Android AI companion built phase by phase from `MEEMO_PRD_v1.0.docx`.

## Current Status
- **Phase 0:** Feasibility & Design Audit — Complete ([report](docs/PHASE_0_FEASIBILITY_AND_DESIGN_AUDIT.md))
- **Phase 1 & 2:** HUD, Live Telemetry, Voice STT/TTS & Chat — Verified on `TECNO LJ8` (Android 16)
- **Phase 3:** Modular HUD Cards, Command Console, Continuous Beep-Free Voice & Hybrid AI Brain (`v0.3.0-phase3`)
  - **5 separate chamfered sci-fi telemetry cards:** RAM (ring + sparkline), ROM (segmented bar), CPU/SoC (waveform + cores/MHz), Battery/Temp, and Net/Uptime.
  - **Polished `CommandDock`:** Dedicated Comms card (`YOU` transcript + `MEEMO` reply + AI badge + `AUTO-LISTEN` pill), hero circular Mic button flanked by icon-equipped Voice/Mute & Chat tiles, compact Pause/Minimize/End strip.
  - **Continuous Hands-Free Mode:** Auto-restarts listening after MEEMO finishes speaking or after brief silence until you tap Mic, Pause, End, or leave the app.
  - **Mic Start Beep Suppression:** Guarded temporary mute window on notification/system/music streams during recognizer startup (restored immediately on `onReadyForSpeech` / safety timer).
  - **Hybrid AI Router (`AiRouter`):** Hardware/clock queries stay instant & local; open-ended prompts route to Groq, OpenRouter, Gemini OpenAI-compat, or your own custom proxy (`freellmapi`). API keys are encrypted locally with **Android Keystore (AES-256-GCM)** — zero hardcoded secrets.
- **Phases 4–8:** Pending ([tracker](docs/PROGRESS.md))

## Build & Download APK (`aichallengevideo-star/Meemo`)
```bash
cd ~/meemo
git add .
git commit -m "Phase 3: Separate telemetry cards, command dock, beep-free auto-listen, hybrid AI brain"
git push origin main
gh run watch --repo aichallengevideo-star/Meemo
rm -rf ~/meemo-apk && gh run download --repo aichallengevideo-star/Meemo -n meemo-debug-apk -D ~/meemo-apk
```
