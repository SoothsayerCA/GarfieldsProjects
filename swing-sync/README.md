# Swing Sync (Android)

Record your golf swing from two Android phones at once, then watch both angles side by side, lined up at impact.

## Install

1. On each phone, open this repository's **Releases** page and tap the newest `SwingSync-N.apk`.
2. Open the downloaded file. If Android asks, allow your browser to **install unknown apps**.
3. Newer builds install over older ones; your saved swings are kept.

## Modes

Pick a mode on the home screen before starting the cameras:

- **Swing analysis:** both phones record 60 fps video with sound. Watch both angles in sync, slow it down, loop and draw. No measuring.
- **Launch monitor:** the main phone records at 240 fps (no sound). Pick the club on the camera screen before hitting; the player opens ready to measure. Measured swings feed the per-club averages.

**Range sessions** (home screen): each outing's swings are kept together, with their own averages. Start one with "Start a new session" (optionally named), or let the app start one when you record after a break of more than 4 hours. Both phones file their clips under the same session. Swings from before sessions existed are grouped by day. The main camera has a club picker in both modes (Swing analysis also offers "No club / drill"); sessions show which clubs were hit, and a session can be filtered by club.

**Bags** (home screen): one or more bag profiles, each with its own clubs, lofts and per-club averages (one per golfer or per set). The active bag is used when recording in Launch monitor mode, and each swing remembers which bag it used. Loft is used to estimate spin: spin ≈ ball speed × (−14.39 + 1.48 × launch + 1.509 × loft), fitted to Trackman PGA and LPGA tour averages (about 9% error on clubs left out of the fit, versus 34% without loft). Attack angle is measured from the clubhead taps and shown, but it didn't improve the spin fit, so it isn't used there.

## Use

1. **Main phone** (the one you'll watch on): open Swing Sync → **Main camera (face-on)**. Put it in front of you at chest height.
2. **Second phone**: open Swing Sync → **Second camera (down-the-line)**. Put it behind you, looking down the target line at hand height.
3. On the main phone, tap **Connect to …**, then tap **Pair** on both phones after checking the codes match.
4. Wait for "Clocks synced", tap **Record**, swing, tap **Stop**. Or turn on **Voice control** and say "record" and "stop" (a beep confirms each; recording stops by itself after 30 seconds).
5. The second phone sends its clip over automatically. Tap **Watch this swing**. The player lines both clips up at impact by itself: by the impact sound where a clip has sound, and by the moment the ball leaves its spot on silent 240 fps clips.
6. In the player, tap **Auto-sync by impact sound** to fine-tune, then use ¼× / ⅛×, frame steps, Loop swing and Draw lines.
7. Tap **Measure swing**, pick the club, and follow the five taps (ball at address, ball twice in flight, clubhead twice before impact). You get club speed, ball speed, smash factor and launch angle (measured) plus carry and peak height (estimated). Results are saved with the swing and averaged by club on the home screen.

## 240 fps

On phones that offer high-speed video to apps (Pixels do), the main camera records at 240 fps by default for measuring. High-speed clips have no sound; tap the fps button on the camera screen to switch to 60 fps with sound.

Bluetooth, Wi-Fi and Location need to be on for the phones to find each other. No internet is needed.

## How it works

- Pairing and file transfer: Google Nearby Connections (Bluetooth to find, direct Wi-Fi to transfer).
- Sync: the main phone measures the clock difference with ping/pong messages and tells both phones to start at the same moment. The player then lines the clips up from their recorded start times; the impact sound can refine it.
- Recording: CameraX 1.5. Main phone: 240 fps high-speed where available, else 60/30 fps. Second phone: 60/30 fps.
- Measuring: taps on the face-on clip; the ball (1.68 in) sets the scale; frame times give speeds. Carry uses a drag/lift flight model fitted to Trackman tour averages (within ~5 yd when spin is known), with typical tour spin per club.
- Playback: `app/src/main/assets/player.html`, shown in a WebView.

## Build

GitHub Actions builds it on every push to `swing-sync/` (`.github/workflows/swing-sync.yml`) and publishes the APK as a Release. If a build fails, the log is saved to the `ci-logs` branch.

The signing key (`app/swingsync-shared.keystore`) is committed on purpose so every build can update the last one. It's fine for a personal app; don't reuse it for a store release.
