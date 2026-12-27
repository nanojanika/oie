# Õie – family health diary with Estonian pollen data

Õie is a Kotlin Multiplatform (KMP) app for Android and iOS for families who track health symptoms, including pollen allergy: a symptom and allergy diary, measured pollen from ohuseire.ee and the CAMS forecast for Estonian cities, medication courses with reminders, an analysis of how marked days overlap with pollen levels, and CSV export. A parent can follow a linked child's diary and keep diaries for managed family members. Data stays on the device in a Room3 database (`:shared`) and syncs through Firebase (Firestore, anonymous Auth) on the free Spark plan; no Cloud Functions are deployed.

Õie was developed as part of the bachelor's thesis „Pere tervisepäeviku Õie arendus Eesti õietolmuandmetega ning vahekaardipõhise sisestusliidese ja koondvormi kasutatavuse võrdlus“ (*Developing the Family Health Diary Õie with Estonian Pollen Data and Comparing the Usability of a Tabbed Interface and a Combined Form*; TalTech, 2027).

New to the repository? [SETUP.md](SETUP.md) lists everything a fresh clone needs that is not in git: the Firebase project and its config files, the Apple team and bundle id, `local.properties` and the optional keys.

## Data sources

- **Measured pollen:** [ohuseire.ee](https://www.ohuseire.ee/pollen), the air quality and pollen monitoring service of the Estonian Environmental Research Centre (Eesti Keskkonnauuringute Keskus). Õie saves the measured values on the device and names the source in the pollen view.
- **Pollen forecast:** [Open-Meteo Air Quality API](https://open-meteo.com/en/docs/air-quality-api) ([CC BY 4.0](https://open-meteo.com/en/licence)), based on the European air quality forecast of the [Copernicus Atmosphere Monitoring Service (CAMS)](https://atmosphere.copernicus.eu/). The forecast is kept in memory only.

## Project Structure

- **`:shared`**: Kotlin Multiplatform module containing core domain logic, Room3 database, Ktor network clients, Metro compile-time dependency injection, and shared Compose UI for Android and iOS.
- **`:androidApp`**: Android application shell hosting `:shared`.
- **`iosApp/`**: Xcode iOS project hosting `:shared`.
- **`functions/`**: Node.js/TypeScript project for manual data sweep scripts and static tests for Firestore rules.
- **`scripts/`**: Verification and helper scripts.

## Branches

- **`main`**: the current app (Kotlin Multiplatform, Android and iOS). All development happens here.
- **`android-only`**: the Android-only predecessor with a single `oie/` module. It has been frozen since October 2026 at its last commit (`ddb40d3`) and receives no further changes; features added to `main` after that are not ported to it.
- **`study-variant`**: the version used in the usability study, with a switch between the group-based tabs (variant A) and a single entry form (variant B) in debug builds.

## Prerequisites

- **JDK 25**, an arm64 build on Apple silicon. The build compiles and tests on a JDK 25 toolchain (the bytecode target is Java 25) and runs detekt on JDK 25; Gradle finds it under SDKMAN or another auto-detected location (`./gradlew -q javaToolchains`). The Gradle daemon runs on JDK 25 as well (`gradle/gradle-daemon-jvm.properties`). `.sdkmanrc` names the JDK 25 (`java=25.0.5.1+2-tem`).
- **Android SDK**, with `sdk.dir` in `local.properties`.
- **Firebase Configuration**:
  - `androidApp/google-services.json` for Android.
  - `iosApp/iosApp/GoogleService-Info.plist` for iOS.
- **Node.js 24** (24.12 or newer, below 25; in `functions/`, `.nvmrc`), required for `functions/` tests and manual sweep scripts (`npm run sweep:manual`).

## Build and Test

### Gradle (Android & KMP)

```bash
# Build and test the KMP shared module and the Android app
./gradlew :shared:testAndroidHostTest
./gradlew :shared:check
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:testDebugUnitTest
./gradlew :androidApp:detekt :androidApp:lintDebug :shared:lint
```

Kotlin warnings and new lint or detekt findings fail the build; findings from before are tracked against baselines that only shrink (`androidApp/lint-baseline.xml`, `shared/lint-baseline.xml`, `config/detekt/detekt-baseline.xml`; detekt covers shared's production source sets and androidApp's main).

A full `./gradlew build` also links the iOS frameworks. On a Mac with 16 GB of memory it may run out of memory there; `caffeinate -i ./gradlew build --max-workers=1` works.

Debug builds keep Firebase off (no sign-in, no sync) unless `local.properties` opts in:
- `firestore.emulator=true` points Firestore and Auth at local Firebase emulators.
- `firebase.debug.production=true` points to the production project.
- Release builds always use production, and `release.debug.key=true` signs them with the debug key for testing on family devices.

`measured.pollen.seed=<path>` in `local.properties` (or `-Pmeasured.pollen.seed=<path>`) puts measured pollen into the build, for a device that saved none before an Ohuseire outage. The app adds the values once per start to its saved copy of Ohuseire data, only for station days and indicators that have no value yet, and a later Ohuseire answer replaces them. The file holds only `date,station,indicator,value` lines; `scripts/measured-pollen-from-export.py` writes it from the app's own CSV export and leaves out the people's columns. Keep both files outside the repo, and remove the line after the install: without it the build carries no seed.

### Firebase Functions & Rules Tests

```bash
cd functions && npm ci && npm test
```

Validation scripts for Firestore rules can also be executed directly. The static check runs on its own; the emulator
check needs the Firestore emulator, which `emulators:exec` starts (it sets `FIRESTORE_EMULATOR_HOST`), as CI runs it:
```bash
./scripts/validate-firestore-rules.sh
firebase emulators:exec --only firestore --project demo-pollen "sh scripts/verify-firestore-rules-emulator.sh"
```

## License

MIT No Attribution (MIT-0): you may use, copy, modify and share the code for any purpose without asking or naming the author. It comes with no warranty, and the author is not liable for anything that results from using it. See [LICENSE](LICENSE).

Third-party components keep their own licenses. The Roboto font in `shared/src/commonMain/composeResources/font/` is licensed under the SIL Open Font License; see [roboto_OFL.txt](shared/src/commonMain/composeResources/files/licenses/roboto_OFL.txt).
