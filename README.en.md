# MicBridge

[Українська](README.md) · **English**

Turn your Android phone into a mic for your Windows 10/11 PC. Works over Wi‑Fi or USB, with a clean interface, noise suppression and low latency.

> Idea and requirements — [GoosEK5](https://github.com/GoosEK5). Code, design and docs were made with help from **Claude** (an AI assistant by Anthropic). MicBridge is not an Anthropic product and isn't officially affiliated with it.

## Download

Grab the ready-made files from **[Releases](https://github.com/GoosEK5/MicroBridge/releases/latest)**:
- `MicBridge.apk` — for the phone (Android 10 or newer);
- `MicBridge.exe` — for the PC (Windows 10/11, nothing else to install).

After that, both apps update themselves.

```
android/   the phone app (Kotlin, Jetpack Compose)
windows/   the PC app (C#, .NET 8, WPF, NAudio)
i18n/      strings.json — every text in English, Spanish and Chinese, shared by both apps
tools/     fake_phone.py — test the PC app without a phone; i18n.py — translation check
.github/   automatic APK and EXE builds on GitHub
```

## What it does

**Phone**
- finds your PC on the network by itself — no IP typing needed (but you can);
- a “MicBridge” Quick Settings tile: one tap turns the mic on without opening the app;
- Wi‑Fi or USB (via ADB, lowest latency);
- keeps working with the screen off; controls in the notification (mute / stop);
- mic modes: “Voice”, “Standard”, “Raw”, “Camcorder”;
- the phone's own noise suppression and auto boost;
- level meter, ping to the PC;
- pairs with the PC through a QR code (or a 16-character code); the sound is encrypted;
- black screen while streaming to save battery — double-tap to exit;
- shared mute: Ctrl+Alt+M on the PC mutes the phone too, and the other way round;
- during a call (regular or Telegram) the mic pauses by itself and comes back afterwards;
- vibrates if the PC drops mid-stream;
- three tabs like a modern messenger: Mic, Computers, Settings; a side menu on tablets;
- 11 themes (Dark, Light, Christmas, Summer, Indigo, Glass, Seven, Amber, Olive, Sapphire, Blocky); change the theme on the PC at the same time if you like;
- light animations in three groups: smooth in the main themes, festive in the seasonal ones, true to their era in the old ones; they turn off together with the system's animations;
- four languages: Українська, English, Español, 中文 — taken from the system, changeable in Settings → Look, on both devices at once;
- over Wi‑Fi the sound is compressed with Opus — almost six times less traffic, steadier on weak Wi‑Fi;
- built-in help with answers to common questions;
- updates itself: shows what's new and installs the new version in one tap.

**PC**
- feeds the sound into a virtual mic (VB-Cable) that Discord, Zoom, OBS, Telegram and games can see;
- smart RNNoise noise suppression (a neural network removes keyboard, fan and street noise);
- boost, hum filter, noise gate, limiter (no crackle on loud sounds);
- the phone's battery level, with a warning when it runs low;
- a notification with sound if the phone suddenly drops, and when a call starts on it;
- only paired phones can connect (QR code), the sound is encrypted (AES-GCM);
- adjustable buffer (latency ↔ stability), loss statistics;
- rebuilds sound lost on Wi‑Fi from the copy riding in the next packet (no extra latency);
- “Hear yourself” in headphones;
- the **Ctrl+Alt+M** hotkey mutes and unmutes even when the window is minimized;
- installs VB-Cable, sets up the firewall and downloads ADB by itself — no manual steps;
- tray icon, start with Windows, automatic USB connection;
- uninstalls in one click together with everything it installed or downloaded (VB-Cable, ADB, firewall rules, settings);
- a side menu (Home, Phones, Sound, Connection, Look, App, Help); on first launch — a QR code and a “Is the computer ready?” check;
- the same 11 themes and four languages as the phone, with a “Change it on the phone too?” question;
- updates itself: the new version downloads in the background and installs in one click or when you quit.

## Versions and updates

Big updates are named after Ukrainian treats: «Пампушка» 1.0, «Вареник» 2.0, **«Сирник» 3.0**… The names stay in Ukrainian in every language. Small fixes only change the numbers.

To release a new version:
1. Change the number (and, for a big update, the name) in `version.properties`.
2. Add a `## <number> — «<name>»` section at the top of `CHANGELOG.md` — the apps show this text in the update card.
3. Push to GitHub. The build creates a Release with the APK and EXE, and phones and PCs offer the update within a few hours.

The apps check for updates every 6 hours and on start (“Check for updates” is at the bottom). The downloaded file is verified with a SHA-256 checksum, and Android also checks that the APK is signed with the same key. The repository must be **public**, otherwise the apps can't download updates.

## Build it yourself

### On GitHub (nothing to install)

Every push starts a build in the **Actions** tab. After ~10 minutes the results (**Artifacts**) contain `MicBridge-android` (APK) and `MicBridge-windows` (EXE), and for a new version — a release on the Releases page.

### On your PC

**Android:** install [Android Studio](https://developer.android.com/studio), open the `android` folder, wait for the Gradle sync and choose **Build → Build APK(s)** (in newer versions **Generate APKs**). Or with the phone plugged in over USB, just hit ▶ Run.

**Windows:** install the [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0) and run in the project folder:

```
dotnet publish windows/MicBridge/MicBridge.csproj -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:EnableCompressionInSingleFile=true -p:Version=3.0.0 -o out
```

The result is `out\MicBridge.exe`. Or open `windows/MicBridge/MicBridge.csproj` in Visual Studio 2022.

## First setup (≈ 2 minutes)

1. **Run MicBridge.exe.** If something's missing, a yellow “A few more clicks and you're set” block appears at the top with buttons:
   - **Install** — the app downloads and installs VB-Cable (the virtual mic) by itself. Confirm the Windows prompt. Sometimes Windows asks for a restart.
   - **Allow** — lets the phone connect to the PC (Windows Firewall).
2. **Install the APK on the phone and scan the QR code** from the PC app (or type the code under it). Just once.
3. **Tap the big mic** on the phone. It finds the paired PC on the Wi‑Fi by itself.
4. **Done.** In the PC app hit “Make the phone the default Windows mic” — and Discord, Zoom and Telegram hear the phone with no setup at all. Or pick the **“CABLE Output”** mic in the app you need.

### Why VB-Cable

Windows doesn't let regular apps create microphones — that needs a driver signed by Microsoft. VB-Cable is a free signed driver by VB-Audio; AndroidMic and similar apps work the same way. MicBridge installs it for you in one click.

### USB (optional, for the lowest latency)

Wi‑Fi works fine without it. For USB:
1. On the phone: Settings → About phone → tap “Build number” 7 times → in “Developer options” turn on **USB debugging**.
2. In the PC app hit **“Download ADB automatically”** (once).
3. Plug in the cable and allow it on the phone. Pick **USB** mode on the phone.

## Tips

- **Latency:** over USB set the buffer to 20–30 ms, over Wi‑Fi to 40–60 ms. If the sound breaks up, raise the buffer.
- **Even lower latency:** the VB-Cable panel (`VBCABLE_ControlPanel.exe`) lets you shrink the cable's own buffer.
- **Noise:** on the phone use “Voice” mode + noise suppression, on the PC — “Remove hum” and “Noise gate”.
- **Testing without a phone:** `python tools/fake_phone.py` sends a test signal to the PC.
- **Big and small screens:** on tablets and in landscape the phone shows two columns; the PC window also goes two-column when you stretch it.

## How it works

The phone records 48 kHz mono, cuts it into 10 ms pieces and sends them to the PC: over Wi‑Fi as UDP packets, over USB through TCP and `adb reverse`. Since 3.0, Wi‑Fi audio is compressed with Opus (about 81 bytes per frame instead of 960); each packet also carries the previous frame, so a single lost packet is rebuilt exactly. The PC smooths out network jitter (a jitter buffer), processes the sound and plays it into “CABLE Input”. VB-Cable turns that into the “CABLE Output” mic other apps can see.

Protocol (port 47820): every packet starts with `0xA7` and a type. Pairing: the QR code holds an 80-bit key; the phone and the PC exchange random numbers and prove they know the key with HMAC-SHA256. After that every packet goes inside `SECURE` under AES-128-GCM with a separate key per connection: audio `[A7][05][seq][flags][PCM s16le]`; with loss recovery `[A7][11][seq][flags][length][previous frame μ-law 24 kHz][PCM s16le]`; since 3.0 over Wi‑Fi — Opus `[A7][12][seq][flags][length][previous Opus frame][this Opus frame]`, about 177 kbit/s instead of 1 Mbit/s (USB stays uncompressed); flags: 1 — muted, 2 — call on the phone; plus ping with battery level, pong and mute. The PC says what it understands in its pong, so 3.0 and 2.x apps still work together. Details in `SecureLink.kt` and `Security.cs`.

## Signing

- Since 3.0.2 the APK is signed with MicBridge's private key. It lives only in the repository secrets (`MICBRIDGE_KEYSTORE`, `MICBRIDGE_KEYSTORE_PASSWORD`) and in the author's backup.
- Up to 3.0.1 the APK was signed with the shared key `android/app/micbridge-dev.jks`, which is public in the repository. The switch uses key rotation (APK Signature Scheme v3): an installed MicBridge updates as usual, no reinstall. After that update, an APK signed only with the old key no longer installs over MicBridge.
- The shared key stays for builds on your own PC and on work branches. Such an APK installs fresh, but not over MicBridge from Releases.
- Before every release, CI installs the previous release on an Android emulator, updates it with the new build and checks that an APK with the old key is refused.

## Limits and plans

- Ideas for later: iPhone, Bluetooth, an own virtual mic without VB-Cable.
- The translations were made from Ukrainian; if something sounds off, open an issue. All texts are in `i18n/strings.json` (shared by phone and PC); `python3 tools/i18n.py check` makes sure nothing is missing.

## Authors and licences

- MicBridge is free software under the [GNU GPL 3.0](LICENSE). You may use, change and share it, but changed versions must stay open under GPL-3.0 too. It comes with no warranty. Copyright © 2026 GoosEK5.
- Idea, requirements and testing — GoosEK5.
- Code, interface and docs — made with help from Claude (Anthropic).
- Third-party components (Concentus/Opus, NAudio, QRCoder, RNNoise, ZXing, the Ubuntu font) — see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## Themes and copyright

The “Amber”, “Olive”, “Sapphire” and “Blocky” themes are only inspired by old games and launchers: MicBridge contains no one else's logos, fonts, pictures or sounds. The landscape for “Blocky” was drawn for MicBridge. “Glass” only resembles Apple's modern style and “Seven” resembles Windows 7 — without their fonts, icons or wallpapers.

## Uninstalling

- **PC:** App → “Uninstall MicBridge…”, or Windows Settings → Apps → MicBridge. You choose whether to remove VB-Cable (keep it if other apps use it), ADB, the downloaded MicBridge and the settings. The firewall permission, autostart, temporary files and MicBridge.exe itself are always removed. Windows asks for admin approval once.
- **Phone:** Settings → “Uninstall MicBridge” (or like any other app). If you turned on “USB debugging” just for MicBridge, better turn it off.
