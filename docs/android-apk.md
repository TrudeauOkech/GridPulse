# Get the Android app as an APK

This guide covers the **debug APK**. Use it for testing and demos.

There is no release APK yet. A release build needs a signing key, a real server address and HTTPS. See the [release process](release-process.md).

## 1. Get the APK

There are three ways. Most people should use option A.

### Option A: download a release

Open the [Releases page](https://github.com/TrudeauOkech/GridPulse/releases) and download the `.apk` file from the newest Android release. No GitHub account is needed.

Each release lists the commit it was built from and the file's SHA-256 checksum.

### Option B: download the latest CI build

Use this to try a change that isn't in a release yet. CI builds the APK on every push and keeps it for 30 days.

1. Sign in to GitHub. Artifacts can only be downloaded by signed-in users.
2. Open the [Actions tab](https://github.com/TrudeauOkech/GridPulse/actions/workflows/ci.yml?query=branch%3Amain) and click the latest green run on `main`.
3. Under **Artifacts**, click **gridpulse-debug-apk**. You get a zip file.
4. Unzip it. Inside is `app-debug.apk`.

With the GitHub CLI you can do the same in one command:

```bash
gh run download --repo TrudeauOkech/GridPulse --name gridpulse-debug-apk
```

### Option C: build it yourself

You need:

* JDK 17 or newer
* The Android SDK with platform 37. Android Studio installs this when you open `android/` the first time.

Then:

```bash
cd android
./gradlew assembleDebug
```

If Gradle can't find the SDK, set `ANDROID_HOME` first. On macOS it is usually `export ANDROID_HOME=$HOME/Library/Android/sdk`.

The APK is at `android/app/build/outputs/apk/debug/app-debug.apk`.

## 2. Install it on a phone

The app needs Android 8.0 or newer.

**With a USB cable.** Turn on USB debugging on the phone (Settings > About phone > tap Build number 7 times, then Settings > Developer options > USB debugging). Then:

```bash
adb install -r app-debug.apk
```

**Without a cable.** Copy the APK to the phone, for example by email or Google Drive, and open it. Android asks you to allow installs from that app. Allow it, then tap **Install**.

Google Play Protect may warn that the app is unknown. This is normal for an APK that isn't from the Play Store. Tap **Install anyway**.

## 3. Connect the app to a server

The debug APK talks to `http://10.0.2.2:8080` by default. That address only works on the Android emulator. On a real phone, point it at your laptop:

1. Start the backend on your laptop: `docker compose up -d`.
2. Connect the phone and the laptop to the same Wi-Fi network.
3. Find the laptop's address. On macOS: `ipconfig getifaddr en0`. On Linux: `hostname -I`. On Windows: `ipconfig`.
4. In the app, under **Server**, enter `http://<laptop address>:8080`, for example `http://192.168.1.20:8080`, and tap **Save**.
5. Tap **Open live map**. If the map opens on the phone, the connection works.

The debug APK allows plain HTTP so it can reach a laptop. A release build will only use HTTPS.

## 4. First run

1. Tap **Set my area** and allow location. The app saves only your area (about 1 km), not your exact position.
2. Allow notifications. Android shows a permanent notification while the app is watching.
3. Tap **Start watching for power cuts**.
4. Under **Keep running in the background**, tap **Allow**. Without this, some phones (Tecno, Infinix, Xiaomi) close the app at night.

To test without a real power cut, turn on **Demo mode**. Then any unplug counts as a power cut. See [demo.md](demo.md).

## Problems

| Problem | Fix |
|---|---|
| "App not installed" | An older GridPulse signed with a different key is installed. Every computer, and CI, signs debug builds with its own key. Uninstall the old app, then install again. |
| The live map doesn't open on the phone | The phone can't reach the laptop. Check that both are on the same Wi-Fi, that the address is right, and that the laptop firewall allows port 8080. Some public and office Wi-Fi networks block devices from reaching each other. |
| Events say "Server unreachable, will retry" | Same as above. Events are kept on the phone and sent when the server is reachable. |
| `SDK location not found` when building | Set `ANDROID_HOME`, or open `android/` in Android Studio once. |
