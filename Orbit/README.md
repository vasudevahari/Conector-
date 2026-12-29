# Orbit 1.1

Orbit pairs an Android phone with a Mac browser. The Mac runs the web app. Android runs the signed companion APK. One Node service serves the website, the APK download and the WebSocket pairing endpoint.

**Start with [the deployment and installation guide](SETUP.md).** The complete project is ready to deploy. It has no public address yet.

| Folder | Contents |
| --- | --- |
| `mac-web/` | Mac web app, QR generator, artwork and dashboard |
| `server/` | Pairing service and automated tests |
| `install/` | Signed Orbit.apk for Android 9 and newer, with a SHA-256 checksum |
| `android/` | Android Java source, resources, Gradle project and tested command-line build script |

## Using the connection

- Send one or more files from your Mac. Choose the save location on Android. Each file can be up to 100 MiB.
- Use **Send file** on Android to return a file. Preview supported images, video and audio in the Mac tab. Click **Save** before disconnecting. The tab holds up to 200 MiB of received files per session.
- Open **Clipboard → Enable text sync** in Chrome and approve on Android. With both Orbit windows focused, newly copied plain text transfers automatically. If you copy elsewhere, return to Orbit on that device and bring the receiving Orbit window forward. Then paste in the destination app. Stop sync before copying secrets. Filters for sensitive text and 4–8 digit numbers are imperfect. The limit is 7,000 characters. Automatic clips are not added to the manual note history.
- Start **Share screen** or **Share camera** on Android. The Mac can view and stop the stream. There is no remote input or microphone audio. Keep Orbit visible during camera sharing.
- **Phone controls** includes battery status, a short ringtone, media buttons and an SMS draft that you review on Android. A compatible player or Messages app is required.
- **Share notifications** is optional. Android must grant access. Orbit shares up to 80 eligible current alerts and subsequent updates during the session. Use the search box to filter them. Optional Mac banners show the app name. Supported replies need approval on Android. Some devices restrict this permission for manually installed apps. Leave the feature off if access is unavailable.

## Privacy and limits

Check the site address and matching characters. Treat the QR code as private. Codes expire after 150 seconds or the first use. Disconnect either device to end the session. Pair again with a new code after disconnecting, reloading or losing the link.

The phone and browser authenticate signaling messages using a one-time secret from the code. WebRTC encrypts files, text, alerts and video. The server keeps temporary room state in memory. It receives connection metadata, including network addresses. The default STUN service is operated by Google. A configured relay may carry encrypted traffic. The hosting provider can log requests and controls the web app it serves, so only use a host you trust.

Sensitive alerts can still appear despite filtering. Turn sharing off before handling private information. Disconnecting clears the active dashboard, while saved files, copied text and previously sent replies remain. Closing the Android app, background restrictions or locking the screen may interrupt sharing.

Orbit does not supply Apple Continuity services, cellular call audio, remote touch input, background clipboard monitoring, automatic photo syncing, persistent pairing or a system-wide macOS webcam. The camera appears inside the Orbit tab.

## Verification

The table includes baseline checks from 1.0. Version 1.1 adds focused clipboard sync, media previews and a searchable notification inbox. The browser UI tests for notification events and media previews use synthetic data.

Tested on this Mac with Chrome and an Android 15 ARM64 emulator. The test used a loopback port forward for the pairing service, a QR image imported into Orbit and a direct WebRTC link.

| Check | Result |
| --- | --- |
| APK signature, app installation and update | Passed |
| Browser download compared with the signed file | Identical |
| QR rendering during 20 refreshes | All 20 decoded in the browser test |
| Android QR image pairing, battery and charging status | Passed |
| File round trip using 250,123 random bytes | Identical in both directions |
| Text sharing in both directions | Passed |
| Simulated rear camera and Android screen sharing | Video received in Chrome |
| Stop sharing, disconnect, new invitation | Passed |
| Web page and APK access without login | Passed |
| SMS draft preview | Opened and cancelled without sending |
| Server routes, room isolation, malformed requests and password-free access | Five automated tests passed |

The scanner opened on the emulator. Optical scanning on physical hardware, Safari, real notification replies, media playback, audible ringing, a hosted HTTPS service and separate networks with TURN have not been verified. This is a personal test build.

## Developer notes

Use Node.js 22 or newer. Run `npm ci`, `npm test` and `npm start` from the folder containing package.json. For local browser testing, open http://127.0.0.1:3000. A QR code generated there points at loopback. Use the HTTPS deployment for a physical phone without a USB development setup.

The site uses local assets. The bundled QR module comes from qrcode 1.5.4, the icons from Lucide and the typeface from DM Sans. See [Third-party.txt](Third-party.txt).

The included APK was produced by `android/build-apk.sh` with JDK 17 and Android SDK platform 36 and build-tools 36.0.0. Set ANDROID_HOME to the SDK path and ORBIT_SIGNING to an absolute private directory outside the project, then run `bash android/build-apk.sh`. This fetches checksum-pinned dependencies and writes a signed build into install/. The Gradle files are included for IDE use and were not the build path tested here.

The original signing files are stored in the separate local workspace directory `work/signing/` alongside the outputs directory. Keep both files private and backed up. The download archive deliberately excludes them. An empty signing directory creates a different key. Updates to an existing installation require the same key. See [Android app signing](https://developer.android.com/studio/publish/app-signing).
