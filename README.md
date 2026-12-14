# UniMedia

An Android home screen widget for the player you’re listening to. Start a song or a podcast in another app and the controls follow its active media session.

[Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2Ftemidaradev%2FUniMedia) · [Download the latest APK](https://github.com/temidaradev/UniMedia/releases/latest)

<p>
  <img src="docs/square.png" width="265" alt="UniMedia square widget with sunset artwork">
  <img src="docs/wide.png" width="265" alt="Wide widget using blue album colors">
</p>

## Install

Requires Android 12 or newer. Open the Obtainium link on Android, or paste `https://github.com/temidaradev/UniMedia` into **Add app** in Obtainium. Each stable release has a single universal APK.

1. Open UniMedia. Try the preview controls to cycle through the sample covers.
2. Choose **Open notification access** and review the Android permission screen.
3. Return to UniMedia and tap **Add to home screen**. You can also add it from your launcher’s widget picker.
4. Start playback. Resize the widget on your home screen to switch between compact and wide layouts. The size buttons inside UniMedia only change the preview.

## How it works

- Android supplies the title, artist, embedded cover and transport actions. The player must publish a media session. Missing artwork uses a built-in illustration, and unavailable controls are dimmed.
- A playing session takes priority over buffering and paused sessions. If playback stops completely, the widget returns to its idle state.
- Choose album colors or your system accent. Tap the widget surface to open the player when it provides a launch action.

Android gates cross-app media controls behind notification access. UniMedia registers a notification listener for media session discovery, opts out of notification categories and does not process notification text. It has no internet permission. Playback metadata stays in memory. Your color preference is stored locally.

## Development

Use JDK 21 and Android SDK 37.2. Set `ANDROID_HOME` or provide `sdk.dir` in `local.properties`.

```sh
./gradlew assembleDebug testDebugUnitTest lintRelease
```

Debug builds use `dev.temidara.unimedia.debug` and can coexist with the release. For device tests use a dedicated emulator with the debug app installed and notification access enabled. Run `./gradlew connectedDebugAndroidTest` with only that emulator attached. The two-session test skips when access is missing.

For a maintainer release, bump both version fields in `app/build.gradle.kts`, run `./gradlew assembleRelease` and then `./scripts/sign-release.sh`. The signing directory is outside the repository. Publish only the signed APK on the matching GitHub release.

Release application ID is `dev.temidara.unimedia`. Signing certificate SHA-256 is `b6ed291372f40c682a1db03e37037c769ce93e068cab9f6dbbf34e6a39c3164f`.
