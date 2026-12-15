# MicBridge

[Українська](README.md) · **English**

<img src="docs/mascot/arthur-small.png" width="120" align="right" alt="Arthur, the MicBridge elephant">

**Hi, I'm Arthur, the MicBridge elephant.** My ears are big, so I hear everything you say into your Android phone and pass it on to your Windows PC: over Wi‑Fi or a cable, without the noise and with almost no delay. Discord, Zoom, OBS and Telegram never guess it isn't an ordinary microphone.

[![Latest release](https://img.shields.io/github/v/release/GoosEK5/MicroBridge?label=release)](https://github.com/GoosEK5/MicroBridge/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84)
![Windows 10/11](https://img.shields.io/badge/Windows-10%20%2F%2011-0078D4)
[![GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

![MicBridge on a phone and a PC](docs/images/hero-en.png)

> Idea, requirements and Arthur by [GoosEK5](https://github.com/GoosEK5). Code, design and docs made with the help of **Claude** (an AI assistant by Anthropic). The project isn't an Anthropic product and isn't officially affiliated with Anthropic.

## Download

| | File | Needs |
|---|---|---|
| Phone | **[MicBridge.apk](https://github.com/GoosEK5/MicroBridge/releases/latest/download/MicBridge.apk)** | Android 10 or newer |
| PC | **[MicBridge.exe](https://github.com/GoosEK5/MicroBridge/releases/latest/download/MicBridge.exe)** | Windows 10/11 (64-bit), nothing else |

From then on, both apps update themselves. Each version's changes are in [CHANGELOG.md](CHANGELOG.md). Major updates are named after Ukrainian treats: «Пампушка» 1.x, «Вареник» 2.x, «Сирник» 3.x, «Бублик» 4.x.

## Get started

1. **Run MicBridge.exe.** If the PC is missing anything, the app offers to set it up for you, one click each: the VB-Cable virtual mic and a firewall permission.
2. **Install MicBridge.apk on your phone** and scan the QR code the PC shows, or type the code under it. You only pair the phone and the PC once.
3. **Tap the big mic on your phone.** It finds the PC on the same Wi‑Fi network by itself.
4. **On the PC, hit “Make the phone the default Windows mic”.** Now other apps hear your phone. Or pick the “CABLE Output” mic in the app you need.

## What it does

**Sound**
- RNNoise neural noise suppression on the PC: keyboard, fan and street noise gone. Its strength can be lowered to keep the voice natural, and meanwhile the phone switches its own off, so the noise isn't removed twice.
- “Voice closer”: levelling, gentle compression and clarity, so the voice sounds steady and close.
- Gain, hum removal, noise gate and a limiter, so loud sounds don't crackle.
- Four mic modes: Voice, Standard, Raw, Camcorder.
- “Hear yourself” in headphones to check how you sound.

**Connection**
- Wi‑Fi or USB. The phone finds the PC by itself, no IP needed (but you can type one).
- A wizard with ticks sets up the cable, and the PC downloads ADB by itself. Over the cable the sound goes uncompressed.
- Over Wi‑Fi the sound is compressed with Opus at 96 kbit/s, at its best setting. A lost packet is rebuilt from the copy in the next one.
- A tunable buffer: lower latency or more stability. The PC shows how much sound got lost.
- During a call, regular or Telegram, the mic pauses itself and comes back after it (or waits, if you prefer). If the connection drops, the phone vibrates and the PC warns you.

**Convenience**
- A Quick Settings tile turns the mic on with one tap, without opening the app.
- **Ctrl+Alt+M** mutes and unmutes from the PC, even with the window minimized. Mute applies on both devices.
- Works with the screen off. A black screen mode saves battery; after 10 minutes the phone turns the screen off itself.
- The PC shows the phone's battery and warns you when it runs low.
- On the PC: tray icon, start with Windows, automatic USB connection.
- Both apps update themselves. On the PC, MicBridge uninstalls in one click along with everything it set up.
- Help with answers and screenshots of real phones (a Motorola and a POCO).

**Look and language**
- 11 themes, the same on the phone and the PC. You can switch theme and language on both devices at once.
- Українська, English, Español, 中文.
- Light animations that turn off along with the system ones or with the “Turn off animations” switch.
- The Christmas theme is a whole scene: a winter night on the main screen, and elsewhere a little house with a fireplace, a tree and Arthur.
- On tablets and a wide PC window, sections sit in two columns.

**Security**
- Only a phone you paired with the QR code can connect.
- Sound is encrypted (AES-128-GCM). Updates are checked by checksum and signature.

## Themes

![MicBridge's eleven themes](docs/images/themes-en.png)

Amber, Olive, Sapphire and Blocky are only inspired by old games and launchers: MicBridge has no one else's logos, fonts, pictures or sounds. Blocky's landscape was drawn for MicBridge. Glass only nods to Apple's modern style and Seven to Windows 7, without their fonts, icons or wallpapers.

## Questions and tips

<details>
<summary><b>Why VB-Cable?</b></summary>

Windows doesn't let ordinary apps create microphones: that takes a driver signed by Microsoft. VB-Cable is a free signed driver by VB-Audio, the same one AndroidMic and similar apps rely on. MicBridge installs it for you in one click.
</details>

<details>
<summary><b>How do I connect over USB?</b></summary>

Wi‑Fi works without any of this. USB gives the lowest latency:

1. On the phone: Settings → About phone → tap “Build number” seven times. Then turn on **USB debugging** in Developer options.
2. In the PC app, under Connection, hit **“Download ADB”**. You only need to do this once.
3. Plug in the cable, allow the prompt on the phone and pick **USB** mode on it.
</details>

<details>
<summary><b>The sound breaks up or lags</b></summary>

- Buffer on the PC: 20–30 ms is enough over USB, 40–60 ms over Wi‑Fi. If the sound breaks up, raise it.
- Even lower latency: VB-Cable's panel (`VBCABLE_ControlPanel.exe`) lets you shrink the cable's own buffer.
- On weak Wi‑Fi, USB or a 5 GHz router helps.
</details>

<details>
<summary><b>I hear noise or hum</b></summary>

On the phone pick Voice mode and turn on noise suppression. On the PC turn on Smart noise suppression, Remove hum and Noise gate.
</details>

<details>
<summary><b>How do I uninstall MicBridge?</b></summary>

- **PC:** App → “Uninstall MicBridge”, or Windows Settings → Apps → MicBridge. You choose whether to remove VB-Cable (keep it if other apps use it), ADB and the settings. The firewall rule, autostart, temp files and MicBridge.exe itself always go. Windows asks for admin permission once.
- **Phone:** Settings → “Uninstall MicBridge”, or like any other app. If you turned on USB debugging only for MicBridge, turn it off.
</details>

More answers are in the Help section of both apps. If something's missing or a translation sounds off, open an [issue](https://github.com/GoosEK5/MicroBridge/issues).

## For developers

<details>
<summary><b>Layout and building</b></summary>

```
android/   phone app (Kotlin, Jetpack Compose)
windows/   PC app (C#, .NET 10, WPF, NAudio)
i18n/      strings.json — every translation, shared by the phone and the PC
tools/     checks and helper scripts (fake_phone.py sends a test signal without a phone)
.github/   building, tests and releases on GitHub Actions
```

**On GitHub.** Every push starts a build in the **Actions** tab. In about 15 minutes `MicBridge-android` (APK) and `MicBridge-windows` (EXE) show up under **Artifacts**.

**On your own PC.**
- Android: open the `android` folder in [Android Studio](https://developer.android.com/studio) and build the APK from **Build**, or press ▶ Run with the phone on a cable.
- Windows: with the [.NET 10 SDK](https://dotnet.microsoft.com/download/dotnet/10.0), run this in the repository root (take the version number from `version.properties`):

```
dotnet publish windows/MicBridge/MicBridge.csproj -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:EnableCompressionInSingleFile=true -p:Version=3.0.2 -o out
```

An APK you build yourself is signed with the shared key from the repository, so it installs fresh but not over MicBridge from Releases (see “Signing”).
</details>

<details>
<summary><b>Releasing a new version</b></summary>

1. Change the number in `version.properties`, and the name too for a major update.
2. Add a `## <number> — «<name>»` section at the top of `CHANGELOG.md` in Ukrainian, with `### English` below it. The apps show it on the update card in the language the user picked.
3. Merge into `main`. The build creates a release with the APK and EXE by itself, and within a few hours phones and PCs offer the update.

The apps check for updates at launch and every 6 hours. The repository must stay **public**, or they can't download updates.
</details>

<details>
<summary><b>How it works</b></summary>

The phone records 48 kHz mono, cuts it into 10 ms chunks and sends them to the PC: over Wi‑Fi as UDP packets, over USB through TCP and `adb reverse`. The PC evens out the network's jitter (a jitter buffer), processes the sound and plays it into “CABLE Input”. VB-Cable turns that into the “CABLE Output” mic other apps see.

Port 47820. Every packet starts with `0xA7` and a type. Pairing: the QR code holds an 80-bit key. The phone and the PC swap random numbers and prove to each other that they know the key (HMAC-SHA256). After that every packet travels inside `SECURE` under AES-128-GCM, with a separate key for each connection.

| Audio packet | Format | When |
|---|---|---|
| `0x05` | `[A7][05][seq][flags][PCM s16le]` | USB; Wi‑Fi to a PC older than 2.2 |
| `0x11` | `[A7][11][seq][flags][length][previous frame μ-law 24 kHz][PCM s16le]` | Wi‑Fi to a 2.2–2.x PC |
| `0x12` | `[A7][12][seq][flags][length][previous Opus frame][this Opus frame]` | Wi‑Fi to a 3.0+ PC, ≈250 kbit/s (Opus at 96 kbit/s plus a copy of the previous frame) instead of ≈1 Mbit/s |

Packet flags: 1 — muted, 2 — call on the phone. In its pong the PC says what it can do: 2 — rebuild losses from the copy, 4 — Opus, 8 — it removes noise itself (the phone then switches its own suppression off). Details are in `SecureLink.kt`, `Security.cs`, `Protocol.kt` and `Protocol.cs`.
</details>

<details>
<summary><b>Translations</b></summary>

The Ukrainian text itself is the key for each translation. The translated texts live in `i18n/strings.json`. In code it's `tr("…")` (Kotlin), `Tr.T("…")` (C#) and `{local:Loc '…'}` (XAML). `python3 tools/i18n.py check` makes sure every text is translated. Before every release CI opens every screen in English, Spanish and Chinese and looks for untranslated text.
</details>

<details>
<summary><b>Signing</b></summary>

- Since 3.0.2 the APK is signed with MicBridge's private key. It lives only in the repository secrets (`MICBRIDGE_KEYSTORE`, `MICBRIDGE_KEYSTORE_PASSWORD`) and in the author's backup.
- Up to 3.0.1 the APK was signed with the shared key `android/app/micbridge-dev.jks`, which is public in the repository. The switch uses key rotation (APK Signature Scheme v3): an installed MicBridge updates as usual, no reinstall. After that, an APK signed only with the old key no longer installs over MicBridge.
- The shared key stays for builds on your own PC and on work branches.
</details>

<details>
<summary><b>Automatic checks</b></summary>

On every push CI does the following:
- photographs every phone, tablet and PC screen in all 11 themes;
- looks for untranslated text;
- clicks through the PC menu;
- checks that the PC decodes the phone's Opus exactly.

Before a release, CI also installs the previous version on an Android emulator and updates it with the new one.
</details>

## Project status

MicBridge 4.0 is the finished version. No new features are planned: both apps do everything they were meant to and keep working without updates. Should a serious bug ever turn up, the fix will arrive as a regular update.

## License and authors

- MicBridge is free software under the [GNU GPL 3.0](LICENSE). You may use, change and share it, but changed versions must stay open under GPL-3.0 too. It comes with no warranty. Copyright © 2026 GoosEK5.
- Idea, requirements and testing — GoosEK5.
- Code, interface and docs — Створено з допомогою Claude (Anthropic).
- Third-party components (Concentus/Opus, NAudio, QRCoder, RNNoise, ZXing, the Ubuntu font) are listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
