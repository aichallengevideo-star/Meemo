# MEEMO — Native Android AI Companion

MEEMO is a native Kotlin + Jetpack Compose Android AI companion built phase by phase from `MEEMO_PRD_v1.0.docx`.

## Current Status
- **Phase 0:** Feasibility & Design Audit — Complete ([report](docs/PHASE_0_FEASIBILITY_AND_DESIGN_AUDIT.md))
- **Phase 1:** Native UI Foundation — Source & GitHub Actions CI ready (animated cyan/amber radial HUD orb, top status strip, real local state gauges, first-run preferred-name onboarding backed by DataStore, Quick Settings sheet with Reduced Motion & state previewer, adaptive launcher icon). Pending first CI / Android Studio build & device test.
- **Phases 2–8:** Pending ([tracker](docs/PROGRESS.md))

## Build the APK via GitHub Actions (Recommended on mobile data)
1. Push this `/meemo` directory to a new GitHub repository (`main` branch).
2. Open the **Actions** tab → **Android Build & Test** (runs automatically on push, or trigger manually via **Run workflow**).
3. Wait ~2–4 minutes for `testDebugUnitTest assembleDebug` to complete.
4. Download the **`meemo-debug-apk`** artifact, extract `app-debug.apk`, and install it on your phone.

## Build Locally (Android Studio or Termux on fast Wi-Fi)
- Toolchain: AGP `8.13.2`, Gradle `8.14.3`, Kotlin `2.3.0`, Compose BOM `2026.06.01`, JDK `21`, `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`.
- For Termux `aarch64` builds once on fast Wi-Fi:
  1. `pkg install -y openjdk-21 aapt2 apksigner d8 android-tools`
  2. `./scripts/setup-termux-sdk.sh`
  3. Put `android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2`, `org.gradle.jvmargs=-Xmx1536m -XX:+UseG1GC -Dfile.encoding=UTF-8`, and `org.gradle.workers.max=2` in `~/.gradle/gradle.properties` (kept outside the repo so CI/Android Studio stay clean).
  4. Run `gradle testDebugUnitTest assembleDebug` (or `./gradlew` once generated).

## Privacy
Phase 1 requests **zero** dangerous permissions. Your preferred name is stored locally on device using Jetpack DataStore and can be updated or cleared anytime in **Setup**.
