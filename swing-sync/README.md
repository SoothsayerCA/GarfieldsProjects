# Swing Sync (Android)

Record your golf swing from two Android phones at once, then watch both angles side by side, lined up at impact.

## Install

1. On each phone, open this repository's **Releases** page and tap the newest `SwingSync-N.apk`.
2. Open the downloaded file. If Android asks, allow your browser to **install unknown apps**.
3. Newer builds install over older ones; your saved swings are kept.

## Use

1. **Main phone** (the one you'll watch on): open Swing Sync → **Main camera (face-on)**. Put it in front of you at chest height.
2. **Second phone**: open Swing Sync → **Second camera (down-the-line)**. Put it behind you, looking down the target line at hand height.
3. On the main phone, tap **Connect to …**, then tap **Pair** on both phones after checking the codes match.
4. Wait for "Clocks synced", tap **Record**, swing, tap **Stop**.
5. The second phone sends its clip over automatically. Tap **Watch this swing**.
6. In the player, tap **Auto-sync by impact sound** to fine-tune, then use ¼× / ⅛×, frame steps, Loop swing and Draw lines.

Bluetooth, Wi-Fi and Location need to be on for the phones to find each other. No internet is needed.

## How it works

- Pairing and file transfer: Google Nearby Connections (Bluetooth to find, direct Wi-Fi to transfer).
- Sync: the main phone measures the clock difference with ping/pong messages and tells both phones to start at the same moment. The player then lines the clips up from their recorded start times; the impact sound can refine it.
- Recording: CameraX at 1080p, 60 fps where the phone supports it, else 30 fps.
- Playback: `app/src/main/assets/player.html`, shown in a WebView.

## Build

GitHub Actions builds it on every push to `swing-sync/` (`.github/workflows/swing-sync.yml`) and publishes the APK as a Release. If a build fails, the log is saved to the `ci-logs` branch.

The signing key (`app/swingsync-shared.keystore`) is committed on purpose so every build can update the last one. It's fine for a personal app; don't reuse it for a store release.
