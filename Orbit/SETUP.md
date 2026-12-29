# Set up Orbit

**Deploy the website and pairing server together once. Install the APK on your phone.** You can download the APK from your own deployed website. The Android app learns the server address from the QR code, so changing hosts does not require a new APK.

## 1. Publish the web app when you are ready

The project includes a Dockerfile. These steps use [Render Web Services](https://render.com/docs/web-services) as one hosting option. You can also use a host that supports HTTPS, WebSockets and a long-running Node process.

1. Unzip the project on your Mac. Create a private Git repository containing the **contents of Orbit**. Keep Dockerfile, package.json, package-lock.json, mac-web, server and install at the repository root. Include the signed file at `install/Orbit.apk`. Keep the separate work directory and signing files off the server.
2. In Render, choose **New → Web Service**, connect that repository and select **Docker**. If the repository contains the Orbit folder itself, set the service root directory to `Orbit`. The included [Dockerfile](https://render.com/docs/docker) defines the build and start commands.
3. Use one instance. Set the health check path to `/healthz`. Anyone with the URL can open the site and download the APK. Pairing still requires approval on the phone.
4. Review your hosting plan and select **Deploy**. After the build finishes, open the HTTPS address the host supplies.
5. Confirm that the site displays a QR code. Opening `/healthz` at the same address should show `ok`.

**Alternative Node host.** Use Node 22 or newer, build with `npm ci --omit=dev`, start with `npm start`, and set `HOST=0.0.0.0`. The service respects the provider’s PORT. Route HTTPS and secure WebSockets on `/pair` to the same instance. A static-only site cannot run the pairing service. If a proxy changes the Host header, set `PUBLIC_ORIGIN` to the exact public origin including https, without a trailing slash.

## 2. Install or update the phone app

For version 1.1, install the new APK over the original app and refresh the Mac tab. Both sides must be updated for automatic sync.

1. On your Android phone, open the same trusted HTTPS address. Tap **Get Android app** to download `Orbit.apk`. Another option is to copy the original APK to your phone’s Downloads folder using an existing file-transfer method.
2. Open **Files → Downloads → Orbit.apk** and follow the Android installer. This is a self-signed personal build outside Google Play. Only install the copy you trust, keep Play Protect enabled and respect any device or family restrictions. If Android requests permission for the download source, review the [Android installation guidance](https://support.google.com/android/answer/9457058) before continuing. Turn off any temporary installation permission afterward.
3. Open Orbit. You can decline notification access and still transfer files. The QR scanner and camera stream use the camera permission. Screen sharing asks separately each time.

The APK targets Android 16 and supports Android 9 or newer. Its SHA-256 is recorded in [install/SHA256SUMS](install/SHA256SUMS). To check the copy on your Mac, run `shasum -a 256 -c SHA256SUMS` inside the install folder.

## 3. Connect and test

1. Start with both devices on the same Wi-Fi with internet access. Open the deployed website in Chrome on your Mac.
2. On Android, tap **Scan QR code** in Orbit. Scan the code on the Mac. Check the web address and the four matching characters, then tap **Connect**.
3. Open **Clipboard → Enable text sync**, grant Chrome clipboard access, then approve on your phone. Copy a short phrase, return to Orbit on each device and paste on the other device. Sync ends on disconnect. Pause before copying secrets. Send a small file, save it on Android, then send it back. Click **Save** in the Mac tab.
4. To mirror alerts, enable **Share notifications** on Android and approve access. Open **Notifications** on your Mac to search current alerts or enable optional Mac banners. Try screen sharing from the phone. Stop it from the Mac. Disconnect when finished.

## 4. Pair across different networks

The initial website and pairing connection require internet access. The devices can then communicate directly on many networks. Some cellular, school, office or guest networks block a direct link.

For reliability across those networks, use a [TURN relay](https://webrtc.org/getting-started/turn-server) compatible with shared-secret, time-limited credentials. Set `TURN_URL` to a single TURN URI supplied by your provider and `TURN_SECRET` to the matching shared secret in the hosting dashboard. Keep the secret out of the web code and APK. Configure relay access controls and usage limits before enabling paid relay traffic. If the provider supplies static usernames and passwords only, this configuration will need a different provider or a server change.

After changing server settings, redeploy and pair again. On separate networks, try a small file first. The Mac dashboard shows **Direct link** or **Via relay** when browser connection statistics are available.

## If something fails

- **No QR code** — Open the deployed HTTPS address, verify `/healthz`, and check WebSocket forwarding for `/pair`. Opening index.html as a local file cannot create invitations.
- **Code unavailable** — Refresh the QR code and use it once. Avoid switching tabs while pairing. Match the phone’s displayed website address with the Mac’s address.
- **Connecting, then timeout** — Test on the same private Wi-Fi with internet access. If that works, check the relay settings for other networks.
- **Camera or screen stops** — Keep Orbit open for camera sharing. Unlock your phone and grant a new Android sharing session for screen viewing. Some protected apps block capture.
- **Install blocked or notification controls unavailable** — Follow Android’s device policy. The other features work without notification access.
