# Moaning Frog

**Download:** [latest APK](https://github.com/slightgrey/Moaning-Frog/releases/latest) · Android 8.0 or newer

A voice-controlled Android game. Your tadpole swims through a pond, and **your voice is the controller**:

- **Short sound ("ah!")**: a swim kick. Louder sounds kick harder.
- **Held sound ("aaaah…")**: the tadpole sinks more slowly.
- **Silence**: it sinks.

Swim through the gaps between reeds, roots, rocks and weeds. Every 10 obstacles you reach a new level, and the pond scrolls faster. Whoever passes the most obstacles wins. Each player plays on their own phone, and the group shares a live online leaderboard.

<p align="center">
  <img src="screenshots/menu.png" width="24%" alt="Menu: Make some UNGOL to swim, the skin picker, and Play, Groups and Leaderboard buttons">
  <img src="screenshots/tutorial.png" width="24%" alt="Tutorial: Say ah! A short sound is a swim kick">
  <img src="screenshots/playing.png" width="24%" alt="Playing: the tadpole swims between tree roots, a rock and kelp">
  <img src="screenshots/game-over.png" width="24%" alt="Game over card: 8 obstacles, level 1, best 12">
</p>
<p align="center">
  <img src="screenshots/groups.png" width="24%" alt="Groups: the groups you made and joined with Public and Private badges, plus join and start a group">
  <img src="screenshots/group.png" width="24%" alt="A group's page: code, Share, Leave, Play on this group, and top players with their world ranks">
  <img src="screenshots/leaderboard.png" width="24%" alt="Leaderboard: This week and Global boards with tadpole skins">
  <img src="screenshots/settings.png" width="24%" alt="Settings: nickname, voice sensitivity, Moan only and sound toggles">
</p>
<p align="center">
  <img src="screenshots/credits.png" width="24%" alt="Credits: the story behind the game, developer links and Check for updates">
</p>

Made for fun at parties and with friends: a short tutorial, tadpole skins to unlock, named groups (private if you like), and group, weekly and global leaderboards. **Moan only** (on by default) lets only moans and hums kick; talking, single words and laughing around the phone mostly don't. It learns how high you talk during voice calibration.

## Share with the group

1. Send the APK from the [latest release](https://github.com/slightgrey/Moaning-Frog/releases/latest) (`MoaningFrog-<version>.apk`) in your group chat, or share the link.
2. Each friend opens it on their phone and allows **Install unknown apps** for the app they opened it from (Chrome, Messenger, Files…) when Android asks.
3. In the game: pick a nickname, then **Join a group** with your group's code (Settings → Group → Share code).

**Updates:** the game checks this repo's releases (at most every 12 hours, and from **Credits → Check for updates**). When there's a new version, the menu shows **Update**; one tap downloads it, checks it against GitHub's SHA-256 and installs it. Scores and settings are kept.

### Publishing a release (maintainer)

1. Raise `versionCode` and `versionName` in [app/build.gradle.kts](app/build.gradle.kts).
2. `.\gradlew.bat assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.
3. Copy the APK to `MoaningFrog-<versionName>.apk` (the file name is what players see), then create a GitHub release tagged `v<versionName>` with it:
   `gh release create v1.1 MoaningFrog-1.1.apk --title "Moaning Frog 1.1" --notes "…"`

Releases are signed with a private key that is not in this repo (`~/.keystores/moaning-frog.properties` → `moaning-frog.jks`; or `-PmoaningFrogSigning=path` / `MOANING_FROG_SIGNING`). **Back up the key**: phones only accept updates signed with the same key. Without the key, `assembleRelease` signs with the local debug key, which is fine for your own phone. Debug builds use the release key when it's there, so a debug build and a release can replace each other without uninstalling.

## Build and run

You need Android Studio, or only its bundled JDK.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat testDebugUnitTest      # game, difficulty, voice and group-code tests
.\gradlew.bat installDebug           # build and install on a connected phone or emulator
```

A real phone works best, because the game depends on the microphone. On the emulator, open **Extended controls → Microphone** and turn on *"Virtual microphone uses host audio input"*.

**Screenshots without touching the phone** (debug builds only; Xiaomi phones block `adb shell input`, but `am start` works): open a screen directly, and let an autopilot play the game until a score, then sink to the game-over card. Taps also kick in debug builds, for emulators without a real microphone.

```powershell
adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Leaderboard   # Menu, Settings, Tutorial, Credits…
adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Game --ei autopilot 8
adb exec-out screencap -p > shot.png
```

Without Firebase set up, the game still works fully offline: you get local best scores and tap mode, and the leaderboard screen says the online leaderboard isn't set up yet.

## Turn on the group leaderboard (Firebase, one-time setup)

1. In the [Firebase console](https://console.firebase.google.com/), create a project, then **add an Android app** with the package name `com.moaningfrog`.
2. Download `google-services.json` and put it at `app/google-services.json`. The file is git-ignored. The build picks it up automatically.
3. Go to **Build → Authentication → Sign-in method** and enable **Anonymous**.
4. Go to **Build → Firestore Database** and create a database in **production mode**.
5. Deploy the security rules from the `firebase/` folder:
   ```powershell
   cd firebase
   npx firebase-tools login
   npx firebase-tools deploy --only firestore:rules,firestore:indexes --project <your-project-id>
   ```
   You can also paste the contents of `firebase/firestore.rules` into **Firestore → Rules** in the console.
6. Rebuild, then install the new build on every phone in the group.

The free Spark plan is more than enough for a group.

### How groups work

- On first launch, each player picks a **nickname**. They can then **create a group**, which gets a 6-character code such as `RBBT42` to share, or **join** one with a code. A player can be in several groups; they're all on the **Groups** screen (home screen button).
- **Play** on the home screen counts for the world boards: **This week** and **Global** (the Leaderboard screen).
- **Play on this group** on a group's page counts for that group only: its **Top players** and **This week** boards. A group's **Players** tab lists everyone in it; in a public group it also shows where each player stands worldwide.
- The group code is the key: anyone who has it can join. Codes never appear on the world boards, and nobody can list the groups.
- A **private group** (a switch when creating it; its creator can change it later on the group's page) is for its members only: nobody without the code can see its players or scores.
- **Leave group** (top of a group's page) takes your scores off its boards.
- Your personal best and skin unlocks count every run, wherever you play. A score is uploaded only when it beats your best on that board. When a phone is offline, the score is saved and syncs later.

### Test the security rules

The tests use the local Firestore emulator and never touch a real project. Java must be on `PATH`.

```powershell
cd firebase\rules-test
npm install
$env:PATH = "C:\Program Files\Android\Android Studio\jbr\bin;$env:PATH"
npm test
```

## Project layout

| Path | What it is |
|---|---|
| `app/src/main/java/com/moaningfrog/game/` | The pure game simulation (`GameEngine`, `DifficultyCurve`) and the renderer, which draws everything in code |
| `app/src/main/java/com/moaningfrog/audio/` | The mic level meter, voice → kick logic (`VoiceController`) and synthesized sound effects |
| `app/src/main/java/com/moaningfrog/data/` | Local settings and profile (DataStore), plus Firebase groups and leaderboard |
| `app/src/main/java/com/moaningfrog/ui/` | Compose screens: onboarding, menu, calibration, game, leaderboard and settings |
| `firebase/` | Firestore rules, indexes and the rules tests |

## Tuning

- Physics and sizes are in `game/GameConfig.kt`. The speed-up per level is in `game/Difficulty.kt`.
- Voice behavior is in `audio/VoiceController.kt`: the threshold, hysteresis, refractory period and the threshold boost while the game's own sounds play.
- In **debug builds**, Settings has a *"start at level N"* slider for testing the fast levels. Debug runs are never uploaded.
