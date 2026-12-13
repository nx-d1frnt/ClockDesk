<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp" alt="ClockDesk Logo" width="120" />

# ClockDesk

**Give your old Android device a second life as a stylish, ambient desk clock & smart display.**

[![Version](https://img.shields.io/badge/version-2.0.0--rc3-blue.svg?style=flat-square)](https://github.com/nx-d1frnt/ClockDesk/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B%20(API%2023%2B)-3DDC84.svg?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-35-green.svg?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF.svg?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg?style=flat-square)](LICENSE)
[![Telegram](https://img.shields.io/badge/Telegram-Channel-2CA5E0.svg?style=flat-square&logo=telegram&logoColor=white)](https://t.me/clockdesk_app)

<br />

<img src="screenshots/Clockdesk_Screenshot-landscape.png" alt="ClockDesk Screenshot" width="850" />

</div>

---

## 📖 Overview

**ClockDesk** transforms any idle Android tablet or smartphone into a modern, glanceable bedside or workstation companion. Designed with both aesthetics and utility in mind, ClockDesk pairs rich personalization with built-in OLED burn-in prevention and energy-conscious rendering to ensure safe, long-term continuous display use.

Whether used as a standalone desk clock, an Android Screensaver (Daydream), or your default device launcher, ClockDesk keeps you connected to your environment, schedule, media, and workstation across a swipeable multi-desk workspace with zero clutter.

---

## ✨ Key Features

### 🗂️ Multi-Desk Workspace
- **Swipeable Desk Pages & Overview Switcher:** Navigate between dedicated full-screen desks with live previews and quick-jump overview:
  - **Widgets Desk:** Customizable clock and modular widget canvas.
  - **Media Desk:** Full-screen "Now Playing" view with synced lyrics and playback controls.
  - **Soundscape Desk:** Procedural ambient soundscapes with preset selectors, sleep timers, and bedside screen dimming.
  - **Alarms & Timer Desks:** Built-in desk alarms with custom sounds, volume fade-in, and sunrise screen brightness ramps, alongside a countdown timer desk.
  - **Agenda Desk:** Daily schedule and interactive month calendar synced with your device calendars.
  - **Weather, Notifications, Devices, Apps & Web Kiosk Desks:** Dedicated views for detailed forecasts, notification management, paired devices, app launching, and pinned web dashboards.

### 🕒 Personalized Clock & Typography
- **Multiple Clock Styles:** Categorized digital styles, minimal typography, and customizable layouts with slide, fade, and flip digit animations.
- **Custom Font Engine:** Load your favorite `.ttf` / `.otf` fonts and fine-tune variable font weights and animatable axes (including in lyrics layouts).
- **Material 3 Expressive & Shaders:** Expressive widget shapes, smooth entrance animations, and ambient OpenGL ES shader effects.
- **Dynamic Palette Theming:** Extracts dominant and vibrant colors from backgrounds, with **Match Album Art** color scoping and neutral monochrome palettes.

### 🖼️ Dynamic & Interactive Backgrounds
- **Day / Night Cycle:** Live astronomical calculations adapting background gradients and moods based on your exact local sunrise and sunset.
- **Weather-Reactive Atmosphere:** Backgrounds and widget surfaces that respond visually to real-time local weather conditions (rain, snow, clouds, clear skies).
- **Custom Wallpapers & Background Plugins:** Import personal photos with built-in aspect-ratio cropping, configurable blur strength, and dimming controls, or extend backgrounds via external plugins (`com.nxd1frnt.clockdesk2.ACTION_QUERY_BACKGROUND_PLUGINS`).

### 🧩 Modular Widgets & Smart Chips
- **Categorized Widget Gallery & Layout Editor:** Add, remove, and arrange Time, Date, Weather, Media, **Synchronized Lyrics**, and Smart Chips widgets with drag-to-position, proportional resizing, magnetic snap guides, live stack reordering, and free-mode widget attachment / auto-docking with configurable sides, alignment, and gaps.
- **Glanceable Smart Chips:** Customizable chips that display critical information without clutter:
  - ⛅ **Weather Chip:** Live conditions, temperature, and detailed forecast dialogs.
  - ⚠️ **Weather & Battery Alerts:** Severe weather notifications and high-temperature / battery-state warnings.
  - ⏰ **Alarm Chip:** Next scheduled alarm time and countdown.
  - 🔔 **Notification Chip:** Quick count badge and one-tap access to your notifications.
  - 🔄 **Update Chip:** Direct notification and changelog preview when new updates are available.
  - 📱 **Device Connect Companion Chips:** Displays paired device battery status and connection notifications.
  - 🛠️ **Crash Recovery Chip:** Quick access to past crash reports when recovery has occurred.
- **Expandable Stacks:** Smart chip overflow handling with collapsible stack animations and badge counters.
- **Extensible Plugin Architecture:** Third-party applications can supply custom chips via standard Android intents (`com.nxd1frnt.clockdesk2.ACTION_QUERY_SMART_CHIPS`).

### 🎵 "Now Playing" Music & Synced Lyrics
- **System Media Session:** Automatically detects and displays playback status, track metadata, and album artwork from active media apps (Spotify, Apple Music, YouTube Music, etc.) with playback controls.
- **Synchronized Lyrics:** Multi-provider lyrics fetching with customizable styles, available both as a desktop widget and in the full-screen Media Desk.
- **Last.fm Support:** Native integration to display your live scrobbling activity directly on screen.
- **Flexible Widget Layouts:** Switch between compact, expanded, and minimal media layouts with media source icon badges.
- **Modular Music Sources:** Reorder and toggle media providers using the unified plugin system.

### Device Connect (KDE Connect Integration) `[Experimental]`
- **Seamless Local Pairing:** Connect ClockDesk with your PC, laptop, or other devices using the trusted, open KDE Connect protocol over local Wi-Fi with TLS/RSA encryption.
- **Workstation Media Sync (MPRIS):** View and control music or video playing on your computer directly from your desk clock, complete with album art streaming.
- **Cross-Device Notifications & Call Overlay:** Mirror PC notifications straight to ClockDesk with interactive swipe-to-dismiss, plus incoming call overlays.
- **Companion Telemetry:** Keep an eye on your laptop or phone battery level right from your bedside or desk.

### 🔔 Ambient & Floating Notifications
- **Floating Banner Notifications:** Configurable heads-up desk banners with customizable screen positions, scaling, typography, and Monet dynamic styling.
- **Interactive Live Preview:** Test your notification layout, animations, and typography directly from the settings screen.
- **Notification Shade Sheet:** Access an ambient bottom sheet displaying active notifications with smooth dismiss gestures.

### 🛡️ OLED & Screen Longevity
- **Burn-In Protection:** Subtle, periodic pixel shifting to prevent static image retention during continuous 24/7 desk use, with configurable shift distance.
- **Smart Pixels (AMOLED Saver):** Selectively turns off a Bayer matrix grid of OLED sub-pixels to drastically cut power draw and heat generation, complete with live intensity preview.
- **Power State Optimization:** Automatically adapts update frequencies and rendering overhead when running on battery or in low-power modes.

### 🖥️ Launcher, Screensaver & Reliability
- **Home / Kiosk & Screensaver Modes:** Can be set as the default Android Launcher (`HOME` intent) or used as an Android Screensaver (`DreamService`) to turn older devices into dedicated smart displays.
- **Swipeable Edit Dock & Layout Reset:** Freely adjust widget placement, attachment, and sizing from a collapsible edit dock, with full layout reset support.
- **Settings Backup & Restore:** Export and import your customized configuration to JSON with ease.
- **Crash Recovery:** Built-in crash screen with auto-restart countdown, rapid crash-loop protection, QR code crash report export, and Smart Chip history.

---

## 🛠️ Tech Stack & Architecture

- **Language:** Kotlin (100%)
- **UI & Architecture:** Material Components 3 (with Expressive shapes), custom M3 Settings DSL, AndroidX ViewPager2, ConstraintLayout, and custom OpenGL ES (GLSL) Shaders.
- **Networking & Connectivity:**
  - Volley HTTP library with caching for Open-Meteo weather, geocoding, and sunrise/sunset services.
  - Native Device Connect engine with UDP socket discovery and TLS communication backed by [BouncyCastle](https://www.bouncycastle.org/).
- **Image Processing & Graphics:** [Glide](https://github.com/bumptech/glide) (KSP), [AndroidX Palette](https://developer.android.com/develop/ui/views/graphics/palette-colors), [ColorPickerView](https://github.com/skydoves/ColorPickerView), and [ZXing Core](https://github.com/zxing/zxing) (QR crash report export).
- **Storage & State:** AndroidX Preferences with JSON backup/restore engine.
- **Testing:** JUnit & Robolectric unit test suite (`./gradlew testDebugUnitTest`).

---

## 🌐 Supported Languages

ClockDesk is available in:
- 🇬🇧 English
- 🇺🇦 Ukrainian (Українська)
- 🇷🇺 Russian (Русский)

---

## 🚀 Getting Started

### Prerequisites
- **Minimum Android Version:** Android 6.0 Marshmallow (`API 23`) or higher.
- **Recommended Setup:** Keep your device plugged into a dock or charger with landscape orientation enabled.

### Permissions
For the best experience, ClockDesk utilizes:
- **Location (`ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`):** Required for automated sunrise/sunset calculation and local weather forecasts.
- **Calendar (`READ_CALENDAR`):** Optional, required for the Agenda desk to display your upcoming events and monthly calendar.
- **Alarms & Notifications (`SCHEDULE_EXACT_ALARM`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`):** Optional, required for the built-in Alarms desk, exact alarm scheduling, and full-screen alarm alerts.
- **Notification Listener Access:** Required if you want the "Now Playing" widget and Media Desk to read media sessions from your device.
- **Local Network & Wi-Fi State (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`):** Required for weather updates and Device Connect local device discovery/sync.
- **Request Install Packages (`REQUEST_INSTALL_PACKAGES`):** Optional, enables seamless in-app updates directly from GitHub releases without manual file opening.

### Installation & Updates

#### 1. Download via GitHub Releases
1. Download the latest APK matching your device architecture (or Universal) from the **[Releases](https://github.com/nx-d1frnt/ClockDesk/releases)** page.
2. Allow installation from unknown sources if prompted.
3. Open **ClockDesk**, grant permissions, and follow the interactive tutorial!

#### 2. Built-In In-App Updater
ClockDesk features an automated update engine:
- Automatic ABI detection matching your exact CPU architecture (ARM64, ARMv7, x86_64, or Universal).
- Switch between **Stable** and **Nightly** release channels directly in *Settings → Updates*.
- One-tap download with direct APK installation.

### Building from Source
Ensure you have the Android SDK and JDK 11+ (or JDK 17) installed:

```bash
# Clone the repository
git clone https://github.com/nx-d1frnt/ClockDesk.git
cd ClockDesk

# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest

# Output APK location:
# app/build/outputs/apk/debug/
```

---

## 🔌 Developing Plugins

ClockDesk 2.0 features an open plugin contract allowing external apps to provide custom widgets, music sources, and backgrounds:

- **Smart Chips Action:** `com.nxd1frnt.clockdesk2.ACTION_QUERY_SMART_CHIPS`
- **Music Plugins Action:** `com.nxd1frnt.clockdesk2.music.PLUGIN`
- **Background Plugins Action:** `com.nxd1frnt.clockdesk2.ACTION_QUERY_BACKGROUND_PLUGINS`

Implement the plugin intent filters and contracts in your Android app to seamlessly display custom telemetry, IoT metrics, or media feeds on the ClockDesk display.

---

## 🤝 Contributing

Contributions, bug reports, and feature requests are welcome!

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

---

## 📄 License

Distributed under the **MIT License**. See [`LICENSE`](LICENSE) for details.

---

<div align="center">
  <sub>Created with ❤️ by <a href="https://github.com/nx-d1frnt">nx-d1frnt</a></sub>
</div>
