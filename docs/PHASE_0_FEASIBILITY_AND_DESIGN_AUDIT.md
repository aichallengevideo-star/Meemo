# MEEMO — Phase 0: Feasibility & Design Audit Report

**Date:** 2026-12-29  
**Source of truth:** `MEEMO_PRD_v1.0.docx` (Draft v1.0) + 2 uploaded HUD reference images  
**Motion prototype status:** `MEEMO_animated_interface.html` was not provided; animations below are designed fresh from the PRD and both reference images.  
**Project root:** `/data/user/0/ai.antigem/files/home/meemo`  
**Target device (verified):** `TECNO LJ8`, Android `16` (`API 36`), `aarch64`, ~7.3 GiB RAM (~2.7 GiB free), ~32 GiB available disk.

---

## 1. Executive Feasibility Verdict

| Area | Status | Summary |
|---|---|---|
| Native Kotlin + Jetpack Compose HUD | **Feasible** | Compose `Canvas` + `RenderEffect`/layered radial gradients handle concentric rings, ticks, glows, and adaptive motion smoothly on 8 GB RAM. |
| Portrait phone adaptation of widescreen HUD | **Feasible** | Reflow Image 1's side panels into compact top/bottom micro-gauges and collapsible side wings around Image 2's central radial orb. |
| First-run name setup & local memory | **Feasible** | Jetpack DataStore (settings/preferred name) + Room (approved memories & chat history). |
| Voice input / output (STT & TTS) | **Feasible with fallback** | Android `SpeechRecognizer` + `TextToSpeech` work out of the box; offline packs and voice timbre depend on installed device engines. Expose voice selector, rate, and pitch controls. |
| Floating sphere overlay (`SYSTEM_ALERT_WINDOW`) | **Feasible with restrictions** | Supported only after explicit user grant in Android Settings. Must include clear tap-to-restore + close/end action. Notification fallback required if denied. |
| Wake word ("Hey Meemo") | **Feasible (opt-in foreground only)** | **No guaranteed 24/7 always-on listening** on Android 16 after force-stop or OEM battery kills. Implement via Apache-2.0 local engine (Sherpa-ONNX or openWakeWord-ONNX) inside an explicit user-started `microphone` foreground service. |
| Hybrid AI (free-first cloud + optional local) | **Feasible** | Provider-agnostic HTTPS adapter (never bake secrets into APK). Optional small quantized local model only as user-initiated download after profiling. |
| On-device APK build in Termux (`aarch64`) | **Feasible with caveats** | Native Termux `openjdk-21` + `aapt2` (16.0.0.4-4) override Gradle's x86_64 `aapt2`. RAM (2.7 GiB available) requires tuned Gradle heap and avoiding heavy background daemons. |

---

## 2. Android 16 (API 36) Platform & Permission Audit

Android 16 enforces strict rules carried forward from Android 14/15:

1. **Microphone Foreground Service (`FOREGROUND_SERVICE_MICROPHONE`)**:
   - Must declare `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, and `POST_NOTIFICATIONS` in `AndroidManifest.xml`.
   - `RECORD_AUDIO` runtime permission **must** be granted before calling `startForeground(...)`, otherwise Android throws `SecurityException`.
   - Must be launched from an eligible user-visible state (e.g., Activity tap, notification action, or **actively visible** overlay window). Starting from a hidden background state throws `ForegroundServiceStartNotAllowedException`.
   - Background jobs spawned from a foreground service are subject to standard Android 16 `JobScheduler`/`WorkManager` quotas.
2. **Overlay (`SYSTEM_ALERT_WINDOW`)**:
   - Must never attempt to bypass the system settings consent screen.
   - Android 15/16 revoked broad background-start exemptions for overlay holders: **a foreground service can only start via `SYSTEM_ALERT_WINDOW` if the overlay window is visibly attached and rendered on screen.**
   - Always render an obvious close/end control on the floating sphere and provide a persistent notification fallback when overlay permission is denied.
3. **Accessibility Service**:
   - **Deferred / not included in v1.0** (per PRD §8). Do not declare `AccessibilityService` in the initial manifest.
4. **OEM Battery Management (TECNO HiOS / Android 16)**:
   - Aggressive background process killing may stop foreground listeners after screen-off or idle periods. Show an optional, transparent explanation linking to battery optimization settings only if the user opts into wake-word mode — never claim guaranteed 24/7 uptime.
5. **Defensive Lifecycle Design**:
   - Wrap `startForeground` in `try/catch` for `ForegroundServiceStartNotAllowedException` and `SecurityException`, surfacing clean UI fallback states.
   - Release `SpeechRecognizer`, `AudioRecord`, and `TextToSpeech` resources immediately on Pause, End Session, or `onDestroy`.

---

## 3. Visual & Motion Design Audit (Fresh Spec)

### 3.1 Reference Synthesis
- **From Reference Image 1 (Blue Sci-Fi Desktop HUD):**
  - Deep navy/black backdrop (`#02060E`) with ultra-subtle micro-grid and top tick ruler.
  - Double-ring circular status gauges, thin hairline separators, angled bracket framing, crisp cyan/electric-blue readout tone.
  - **Excluded intentionally:** Movie title ("IRON MAN"), car photograph, illegible Cyrillic labels, and fake hardware telemetry numbers presented as real.
- **From Reference Image 2 (Cyan + Orange Radial Core):**
  - Pure black focal field (`#000000`) framing a high-contrast concentric orb.
  - Dual-accent palette: **electric cyan/blue** (`#00E5FF` / `#0099FF`) balanced with **warm luminous amber-orange** (`#FF7A1A` / `#FFB067`) flares and tick combs.
  - Layered technical geometry: hairline guide circles, dashed arcs, radial tick marks, subtle central crosshair/iris, delicate outer callout spokes.

### 3.2 Portrait Layout Adaptation (9:16 Responsive Compose Layout)

```text
+-----------------------------------+
| [01..20 TICK RULER]  MEEMO  21:15 |  <- Top Status Strip (real clock + state pill)
+-----------------------------------+
| [CPU/NET]  [STATE]    [VOICE/MEM] |  <- Compact telemetry chips (real app states only!)
|                                   |
|          ╭─────────────╮          |
|        ╱   ◎ ORB ◎       ╲        |  <- Primary Central Radial Core
|       │   concentric      │       |     (Image 2 cyan + orange rings,
|        ╲   rings/ticks   ╱        |      subtle angled brackets from Image 1)
|          ╰─────────────╯          |
|                                   |
|    "Good morning, <Name>."        |  <- Greeting / live caption / transcript slot
|                                   |
|  [  Listen  ] [ Voice ] [  Chat ] |  <- Primary bottom action bar
|  [ Minimize ]       [End Session] |  <- Secondary session controls
+-----------------------------------+
```

- Compact width / narrow screens automatically hide decorative outer spokes and keep the central orb, status badge, greeting/transcript, and touch-safe (≥48 dp) controls legible.
- Decorative HUD markings are clearly separated from real interactive controls and labeled truthfully (e.g., `SESSION`, `AUDIO`, `AI MODE`, `OFFLINE` — never fake GPU/RAM telemetry).

### 3.3 Color Palette & Design Tokens
- `BgVoid`: `#02050A` (primary deep space background)
- `BgSurface`: `#071324` (semi-transparent panel fill, 75–85% alpha)
- `CyanCore`: `#00E5FF` (primary glow, active rings, primary buttons)
- `CyanDeep`: `#0077CC` (secondary rings, outer depth)
- `IceWhite`: `#DFF8FF` (core highlight, primary text)
- `AmberAccent`: `#FF7A1A` (secondary flare, speaking/thinking accent, warning/offline state)
- `AmberSoft`: `#FFB067` (warm outer highlight, empathetic pulse)
- `MutedSlate`: `#5E7B96` (hairline ticks, secondary labels)
- `DangerCoral`: `#FF4D5A` (End Session / mic error)

### 3.4 Fresh Motion Specification (Replacing Missing HTML Prototype)

| MEEMO State | Inner Core & Rings | Cyan vs Orange Balance | Tick / Arc Motion | Audio Coupling |
|---|---|---|---|---|
| **Boot / Reveal** (0–900 ms) | Scale `0.72 → 1.0`, opacity fade-in, rings stagger outward | Cyan ignites first, amber rim locks in last | Quick ease-out sweep (`FastOutSlowIn`) | Optional gentle chime |
| **Idle / Standby** | Gentle breathing pulse (`±2.5%`, 4.2 s sine) | ~80% cyan, ~20% soft amber rim | Outer dashed ring `40 s/rev`, inner arc `24 s/rev` opposite | None |
| **Listening** | Crisp concentric ripple pulses expanding outward | Bright cyan surge (`#00E5FF`) with subtle amber dots | Inner tick ring accelerates (`10 s/rev`) | Ring radius & inner glow react to mic RMS amplitude |
| **Thinking / Routing** | Tight segmented arcs chasing around center | 50/50 cyan/amber counter-rotating flares | Dual counter-rotation (`4 s/rev` & `6 s/rev`), dashed sweep | Subtle shimmer |
| **Speaking** | Radial equalizer ticks bloom from core perimeter | Warm amber + electric cyan blend (empathetic tone) | Steady harmonic rotation (`16 s/rev`) | Radial bars modulated by TTS/amplitude pulse |
| **Paused / Offline** | Low-contrast stillness, gentle 6 s dim breath | Desaturated slate-blue + steady amber status node | Near-static (`reducedMotion` friendly) | None |
| **Floating Overlay** | Compact 56–64 dp sphere, 2 orbiting rings + outer glow | Cyan core + amber status dot when active | Slow orbit; tap restores full app; drag snaps to edge; `×` closes | Pulses softly if actively listening |

**Power & Performance Safeguards:**
- Pause continuous Compose animations when app is not visible (`ON_STOP`).
- Provide a **Low-Power / Reduced Motion** toggle in Settings (also respects Android system animation scale).
- Pre-compute static ring geometry outside per-frame `onDraw` where possible; avoid expensive full-screen blur shaders inside rapid loops (use layered radial gradient glows instead).

---

## 4. Architecture, AI, Voice & Wake-Word Options

### 4.1 Native Module Structure (MVVM + Clean Architecture)
```text
app/src/main/java/com/meemo/app/
  ├── ui/
  │   ├── theme/          # MEEMO HUD palette, typography, shapes
  │   ├── hud/            # Home HUD, Canvas orb, side panels, status strip
  │   ├── onboarding/     # First-run greeting + preferred name flow
  │   ├── chat/           # Text composer, message list, voice controls
  │   ├── settings/       # Name, voice/pitch/rate, AI provider, wake-word, privacy
  │   └── memory/         # View, edit, delete approved memories
  ├── voice/              # SpeechRecognizer wrapper, TTS manager, audio RMS helper
  ├── wakeword/           # Interface + opt-in local engine adapter (Phase 6)
  ├── overlay/            # Foreground service + floating sphere overlay (Phase 5)
  ├── ai/                 # AiRouter, CloudAiAdapter (HTTPS), LocalAiAdapter interface
  ├── data/
  │   ├── local/          # DataStore (prefs) + Room (messages, memories)
  │   └── repository/     # MemoryRepository, SettingsRepository, ConversationRepository
  └── core/               # State models, permission helpers, diagnostics
```

### 4.2 Hybrid AI Strategy (Free-First, Zero Hardcoded Secrets)
- **Strict rule:** Never embed provider API keys directly in the APK.
- **Adapter design (`AiProvider` interface):**
  - `UserConfiguredOpenAiCompatAdapter`: Supports any user-entered HTTPS OpenAI-compatible endpoint + user key stored encrypted via Android Keystore (e.g., Groq, OpenRouter free tier, Gemini OpenAI-compat endpoint, or a **self-hosted proxy** such as the user's local `freellmapi` server if desired).
  - `LocalBasicCommandAdapter` (always available offline): Handles time, date, greeting, name update, session control, and transparent offline notice.
  - `OptionalOnDeviceLlmAdapter` (Phase 3+ interface, disabled by default): Future hook for MediaPipe LLM Inference / `llama.cpp` small quantized model (e.g., 0.5B–1.5B Q4) — **only** after explicit user opt-in and RAM/storage check (device has ~2.7 GiB currently free, so large models are unsuitable).
- Free tiers impose changing rate limits; UI must disclose provider quotas and handle HTTP 429/network errors gracefully.

### 4.3 Voice Pipeline (STT & TTS)
- **STT:** Android `SpeechRecognizer` initially (supports partial + final transcripts; checks `isRecognitionAvailable`). Graceful fallback to text chat if unavailable or permission denied.
- **TTS:** Android `TextToSpeech` initially. Expose:
  - Installed voice picker (filter female/en-IN/en-US voices where tagged).
  - Speech rate (default ~`0.98`) and slight pitch tuning (default ~`1.06–1.12` for a warm, slightly synthetic feminine feel, adjustable by user).
  - Immediate `stop()` / mute button and interruption support.
- Note: Exact robotic timbre varies across devices/TTS engines; Phase 7 can explore optional DSP polish or local ONNX TTS if needed later.

### 4.4 Wake-Word ("Hey Meemo") Engine Evaluation

| Option | License | Custom "Hey Meemo" | Android/Kotlin Fit | Recommendation |
|---|---|---|---|---|
| **Sherpa-ONNX (KWS)** | Apache-2.0 (free commercial) | Configurable keyword spotting via tokens/models | Official Android/Kotlin bindings (`org.k2fsa.sherpa.onnx`), 100% offline | **Primary candidate** for Phase 6 |
| **openWakeWord** | Apache-2.0 (free commercial) | Trainable lightweight `.onnx` wake model | Community Kotlin/ONNX Runtime wrappers (`openwakeword-android-kt`), 100% offline | **Strong alternative** if custom synthetic model outperforms KWS |
| **Picovoice Porcupine** | Proprietary (free tier limits; paid for production scale) | Built via Picovoice Console (requires internet/key) | Mature Android SDK | **Not recommended** due to free-first & key/licensing constraints |

---

## 5. Termux APK Build Setup Plan (Pending User Approval)

**Nothing has been installed yet.** Because this machine is `aarch64` Android/Termux, Gradle's default Maven `aapt2` binary is `x86_64` and fails with `Exec format error`. The setup below installs native ARM64 tooling and overrides `aapt2` in `gradle.properties`.

### 5.1 Packages to Install via `pkg install` (Approval Required)

| Package | Candidate Version | Download Size | Installed Size | Why It's Needed |
|---|---|---|---|---|
| `openjdk-21` | `21.0.13.1` | ~101 MB | ~243 MB | JDK & JVM for Gradle, Kotlin, Compose compiler; also required dependency of `d8` & `apksigner` |
| `aapt2` | `16.0.0.4-4` | ~0.9 MB | ~3.5 MB | Native `aarch64` Android Asset Packaging Tool (replaces Gradle's incompatible x86_64 binary) |
| `apksigner` | `37.0.0` | ~1.0 MB | ~1.2 MB | Signs debug/release APKs directly on device (depends on `openjdk-21`) |
| `d8` | `37.0.0` | ~14 MB | ~20 MB | Android DEX bytecode compiler (depends on `openjdk-21`) |
| `android-tools` | `37.0.1` | ~2.3 MB | ~16 MB | Provides `adb` and platform utilities for verification |

**Estimated Termux `pkg` total:** ~120 MB download / ~285 MB installed (plus shared libraries like `libprotobuf`, `abseil-cpp`, `fmt`, `libc++`, `ca-certificates-java` if not already installed).  
*(Note: We do **not** need `openjdk-17` separately because `apksigner` and `d8` require `openjdk-21`, which saves ~218 MB and works cleanly with modern AGP 8.7+/9.x. We also do **not** need global `gradle` or `kotlin` packages if we use the project's Gradle Wrapper `./gradlew` pinned to a verified version — keeping versions reproducible across Termux and Android Studio!)*

### 5.2 External Android SDK Components (Approval Required After Packages)
After `pkg` packages are approved and installed:
1. Download Google Android Command-Line Tools (`commandlinetools-linux-*_latest.zip`, ~150 MB) into `$HOME/android/sdk/cmdline-tools/latest`.
2. Accept licenses and run `sdkmanager` for:
   - `"platforms;android-36"` (Android 16 target SDK)
   - `"build-tools;36.0.0"` (metadata/dx tooling; `aapt2` overridden with Termux native ARM64 binary)
   - `"platform-tools"` (optional if Termux `android-tools` already suffices)
3. Configure project `gradle.properties`:
   ```properties
   android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2
   org.gradle.jvmargs=-Xmx1536m -XX:+UseG1GC -Dfile.encoding=UTF-8
   org.gradle.workers.max=2
   ```
   *(Conservative `1536m` heap + `workers.max=2` prevents OOM kills given ~2.7 GiB currently available RAM on the 8 GB device.)*

**Total estimated disk usage (packages + SDK + Gradle cache):** ~2.2–3.5 GB (comfortably fits within 32 GB free disk).

### 5.3 Termux Build Risks & Fallback
- **Risk:** Some Gradle/AGP versions bundle Kotlin/Compose host plugins or `lint`/native tools that assume `x86_64`.
- **Mitigation:** Disable non-essential native tasks during dev builds, pin verified AGP + Kotlin 2.x + Compose BOM versions, and override `aapt2`. If any specific AGP step hits an `aarch64` host incompatibility, the exact same clean Kotlin project builds directly on GitHub Actions CI or Android Studio with zero code changes.

---

## 6. Risk Matrix & Mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| Always-on wake word killed by Android 16 / HiOS battery manager | High | Opt-in foreground mode only, clear disclosure, manual Listen button + notification fallback |
| `SYSTEM_ALERT_WINDOW` denied or blocked from starting mic FGS | Medium | Only start FGS from visible Activity/notification/visible overlay; wrap in exception guards; notification fallback |
| `OutOfMemoryError` during Gradle/Compose compilation in Termux | Medium | Cap heap at `-Xmx1536m`, `workers.max=2`, stop Gradle daemon (`--no-daemon` or low idle timeout) if RAM is tight |
| Cloud AI free-tier quotas or leaked API keys | High | Provider-agnostic HTTPS adapter, user-supplied key in Keystore (or self-hosted proxy), zero secrets in APK |
| TTS robotic female voice varies across devices | Low–Med | Voice picker + rate/pitch controls + graceful fallback |
| Heavy HUD Canvas jank or battery drain | Medium | Layered gradients instead of blur passes, pause animations on `ON_STOP`, Low-Power mode toggle |
| Large local LLM overwhelms 8 GB RAM phone | High | Never auto-download; optional interface only; require explicit storage/RAM check |

---

## 7. Phased Roadmap (PRD Alignment)

- **Phase 0 (Done — This Document):** Feasibility audit, Android 16 compliance, fresh visual/motion spec, Termux build plan, risk register.
- **Phase 1 — Native UI Foundation:** Termux toolchain setup (after approval), Kotlin/Compose project scaffold, theme, responsive full-screen animated HUD & central orb, controls, first-run preferred-name flow, Gradle debug build test.
- **Phase 2 — Voice & Text:** Chat UI, `SpeechRecognizer`, `TextToSpeech`, mute/stop/interrupt, permission UX, error handling.
- **Phase 3 — Hybrid AI Brain:** `AiProvider` interface, HTTPS OpenAI-compatible adapter, offline basic-command fallback, optional local LLM interface.
- **Phase 4 — Memory & Personalization:** Room + DataStore persistence, memory review/edit/delete screen, restart tests.
- **Phase 5 — Floating Sphere Overlay:** `SYSTEM_ALERT_WINDOW` opt-in flow, draggable breathing orb, tap-to-restore, close/end action, notification fallback.
- **Phase 6 — Wake Word & Foreground Session:** Opt-in Sherpa-ONNX / openWakeWord prototype for "Hey Meemo", foreground service + ongoing notification, battery check.
- **Phase 7 — Personality & Polish:** Empathetic persona prompts, voice tuning, accessibility pass, reduced-motion mode, refined transitions.
- **Phase 8 — QA & Release:** Unit/UI/lifecycle/permission tests, signed release APK, README, test report.

---

## 8. Decisions Needed Before Phase 1

1. **Approve Termux package installation** (`openjdk-21`, `aapt2`, `apksigner`, `d8`, `android-tools`) + Android SDK command-line tools (`platforms;android-36`, `build-tools;36.0.0`), **or** switch to external/CI APK compilation.
2. **Confirm app package name** (default proposed: `com.meemo.app`).
3. **Optional:** Confirm preferred default cloud AI endpoint approach for Phase 3 (e.g., user-entered OpenAI-compatible key/URL, Gemini free tier, or your local `freellmapi` server) — not blocking Phase 1!
