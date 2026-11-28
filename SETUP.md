# Setting up a fresh clone

The repository holds all the code, but no secrets, signing keys or Firebase project. This guide lists what you have to
add yourself to get a working app from a clone, in the order you need it.

| What                                    | Needed for                                  | Where it goes                                  |
|-----------------------------------------|---------------------------------------------|------------------------------------------------|
| JDK 25, Android SDK                     | any Gradle build                            | your machine, `local.properties`               |
| `google-services.json`                  | any Android build (even without Firebase)   | `androidApp/google-services.json`              |
| Your own Firebase project               | sign-in and sync                            | Firebase console, `.firebaserc` (untracked)    |
| `GoogleService-Info.plist`              | sync on iOS                                 | `iosApp/iosApp/GoogleService-Info.plist`       |
| Apple team id and bundle id             | running on an iPhone                        | `iosApp/Configuration/Config.local.xcconfig`   |
| Node.js 24, Firebase CLI                | rules tests, emulators, seed and sweep      | your machine                                   |
| `service-account.json`                  | only the manual production sweep            | `functions/service-account.json`               |
| `GOOGLE_SERVICES_JSON` secret           | only CI with your real Firebase project     | GitHub repository secrets                      |

All files in this table are gitignored. Never commit them.

The app's pollen and forecast data come from public APIs (ohuseire.ee and Open-Meteo) that need no key.

## 1. Tools

- **JDK 25** (Temurin, an arm64 build on Apple silicon). The build compiles on a JDK 25 toolchain and runs
  detekt on JDK 25; the Gradle daemon runs on JDK 25 as well (`gradle/gradle-daemon-jvm.properties`).
  With [SDKMAN](https://sdkman.io), run `sdk env install` in the repository root to get the JDK 25 that
  `.sdkmanrc` names. Check that Gradle finds it with
  `./gradlew -q javaToolchains`.
- **Android Studio** or the Android command-line tools with the Android SDK for API 37.
- **Xcode 27.1 or newer** (iOS 26 deployment target), only for the iOS app. [XcodeGen](https://github.com/yonaskolb/XcodeGen)
  only if you change `iosApp/project.yml`; the generated `iosApp.xcodeproj` is committed.
- **Node.js 24** (24.12 or newer, below 25; `functions/.nvmrc`) and the
  [Firebase CLI](https://firebase.google.com/docs/cli) (`npm install -g firebase-tools`), for the Firestore rules tests,
  the emulators and the scripts in `functions/`.

## 2. `local.properties`

Create `local.properties` in the repository root (Android Studio does this for you when it opens the project):

```properties
sdk.dir=/Users/<you>/Library/Android/sdk
```

The same file holds the optional switches described in [step 5](#5-choose-where-the-debug-app-syncs).

## 3. Your own Firebase project

The app syncs through Firestore and signs every install in anonymously. It runs on the free Spark plan and deploys no
Cloud Functions.

1. In the [Firebase console](https://console.firebase.google.com), create a project. Google Analytics is not needed.
2. **Firestore:** *Build → Firestore Database → Create database*, in production mode. `firebase.json` expects the
   `(default)` database in `europe-north1`; if you pick another location, change `location` in `firebase.json` to match.
3. **Authentication:** *Build → Authentication → Get started → Sign-in method*, and enable **Anonymous**. No other
   provider is used. Leave *automatic clean-up* of anonymous accounts **off**: it deletes every anonymous account 30
   days after its creation, active or not, and every user of this app is anonymous.
4. **Point the CLI at your project:** copy `.firebaserc.example` to `.firebaserc` (it is gitignored) and put your
   project id in it, then:

   ```bash
   firebase login
   ```

   ```bash
   firebase deploy --only firestore
   ```

   This deploys `firestore.rules` and `firestore.indexes.json`. Without the rules, every read and write is refused.
   Deploy again whenever you change the rules.

## 4. App registrations and config files

### Android

In *Project settings → Your apps*, add **two** Android apps to the same Firebase project:

| Package name   | Build                                  |
|----------------|----------------------------------------|
| `ee.nano`      | release                                |
| `ee.nano.kmp`  | debug (`applicationIdSuffix = ".kmp"`) |

Download `google-services.json` after adding the second one, so that it holds both clients, and save it as
`androidApp/google-services.json`.

The Google Services plugin refuses to build without this file, even when Firebase stays off. To build without a Firebase
project at all (for example to run the unit tests), use the placeholder that CI writes when it has no secret: copy the
JSON from the *Provide google-services.json* step in [`.github/workflows/ci.yml`](.github/workflows/ci.yml) into
`androidApp/google-services.json`. The app then builds and runs offline, but cannot sync.

If you publish your own build, change `applicationId` in `androidApp/build.gradle.kts` to a package name of your own and
register that name in Firebase instead of `ee.nano`.

### iOS

1. Add an iOS app with your bundle id (see below) and download `GoogleService-Info.plist` into
   `iosApp/iosApp/GoogleService-Info.plist`. Without it the app starts with Firebase off.
2. Create the untracked `iosApp/Configuration/Config.local.xcconfig`; `Config.xcconfig` includes it last, so its
   values win:

   ```
   TEAM_ID=<your Apple developer team id>
   BUNDLE_ID=<a bundle id you own, for example com.example.oie>
   ```

   The committed `TEAM_ID=XXXXXXXXXX` is a placeholder, so signing fails until you set yours.
3. Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme. The pre-build step runs
   `./gradlew :shared:embedAndSignAppleFrameworkForXcode`, so Xcode needs the JDK from step 1 too.

Unlike Android, an iOS debug build syncs with the production project whenever the plist is there. iOS has no emulator
switch.

### Release signing (Android)

The repository has no release keystore (`*.jks` and `*.keystore` are gitignored). For testing on family devices, put
`release.debug.key=true` in `local.properties` to sign release builds with the debug key. To publish, add a
`signingConfigs` entry with your own keystore. Keep the keystore and its passwords out of the repository.

## 5. Choose where the debug app syncs

Debug builds keep Firebase **off** (no sign-in, no sync) until `local.properties` opts in to one of these:

```properties
# Local Firebase emulators (recommended for development)
firestore.emulator=true
# Optional: the host the device reaches the emulators on; the default 10.0.2.2 is the Android emulator's host machine.
# For a physical phone, use your computer's LAN address.
firestore.emulator.host=10.0.2.2

# Or: your real Firebase project
firebase.debug.production=true
```

Release builds always use the production project.

To start the emulators (Auth on port 9099, Firestore on port 8080), run this in the repository root:

```bash
firebase emulators:start --only auth,firestore --project demo-pollen
```

The emulators use the project id you pass, and the debug app uses the project id from `google-services.json`, so for the
app's data to show in the emulator UI, start the emulators with your own project id instead of `demo-pollen`.

To fill the running emulators with a sample child, a season of its records and a pairing code:

```bash
cd functions && npm ci
```

```bash
FIRESTORE_EMULATOR_HOST=localhost:8080 FIREBASE_AUTH_EMULATOR_HOST=localhost:9099 npm run seed:emulator -- --project <your project id>
```

Add `--parent <uid>` to also link that parent, and `--remove` to delete the seed again. The script refuses to run
unless both emulator variables are set, so it can never write to production.

## 6. Check that everything works

```bash
./gradlew :shared:check :androidApp:testDebugUnitTest :androidApp:assembleDebug
```

A full `./gradlew build` also links the iOS frameworks. On a Mac with 16 GB of memory it may run out of memory there;
`caffeinate -i ./gradlew build --max-workers=1` works.

```bash
cd functions && npm ci && npm test
```

```bash
./scripts/validate-firestore-rules.sh
```

```bash
firebase emulators:exec --only firestore --project demo-pollen "sh scripts/verify-firestore-rules-emulator.sh"
```

The instrumented Android tests (`./gradlew :androidApp:connectedDebugAndroidTest`) need a device or Android emulator
and the Firebase emulators running.

## 7. Optional: maintenance and CI

- **Manual production sweep** (`npm run sweep:manual` in `functions/`): deletes orphaned dependent records and abandoned
  anonymous accounts. It needs a service account key: *Project settings → Service accounts → Generate new private key*,
  saved as `functions/service-account.json`. It is a dry run unless you add `-- --apply`. Treat the key like a
  password; it has full access to your project.
- **GitHub Actions:** CI builds and tests with the placeholder `google-services.json`, so it needs no secrets. To build
  against your real project, add the whole `google-services.json` as the repository secret `GOOGLE_SERVICES_JSON`; CI
  checks that it holds clients for both `ee.nano` and `ee.nano.kmp`.
