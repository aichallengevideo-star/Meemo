# MEEMO — Native Android AI Companion

MEEMO is a native Kotlin + Jetpack Compose Android AI companion built phase by phase from `MEEMO_PRD_v1.0.docx`.

## Current Status
- **Phase 0:** Feasibility & Design Audit — Complete ([report](docs/PHASE_0_FEASIBILITY_AND_DESIGN_AUDIT.md))
- **Phase 1:** Native UI Foundation — Verified installed & running on `TECNO LJ8` (Android 16)
- **Phase 2:** Sci-Fi System Telemetry + Voice (STT/TTS) & Chat — Ready to push & build (`v0.2.0-phase2`)
  - **Left Vertical Sci-Fi Diagnostics Rail** (100% real Android APIs): RAM ring + rolling sparkline, ROM segmented bar, CPU/Processor waveform bars + core count/MHz, Battery % + temp + charging indicator, Network & Uptime.
  - **Voice Input (`SpeechRecognizer`)**: In-context `RECORD_AUDIO` rationale, partial/final transcripts, real RMS audio level coupled to orb animations.
  - **Voice Output (`TextToSpeech`)**: Installed voice selector, speech rate & pitch sliders, Test Voice button, instant Mute/Stop interruption.
  - **Live Chat Sheet (`ChatSheet`)**: Text + voice conversation synced with `LocalAssistantEngine` (real RAM/ROM/CPU/Battery/Time/Date answers + honest Phase 3 notice for open-ended AI).
- **Phases 3–8:** Pending ([tracker](docs/PROGRESS.md))

## Build the APK via GitHub Actions
Repo: `https://github.com/aichallengevideo-star/Meemo.git`
```bash
cd ~/meemo
git add .
git commit -m "Phase 2: Live sci-fi telemetry rail, voice STT/TTS, and chat"
git push origin main
```
Check build & download APK:
```bash
gh run watch --repo aichallengevideo-star/Meemo
gh run download --repo aichallengevideo-star/Meemo -n meemo-debug-apk -D ~/meemo-apk
```

## Privacy
Phase 2 only requests `RECORD_AUDIO` in context when you tap **Listen** (never hidden or background recording). Text chat and all hardware diagnostics work even if microphone permission is denied.
