# NOVA

Native Kotlin / Jetpack Compose personal assistant, originally developed in Google AI Studio.

## Build prerequisites

- Android Studio with JDK 21 (required for Robolectric API 36 tests).
- Android SDK Platform 36.1 and Android SDK command-line tools.
- Gradle 9.3.1 (pinned to match AGP 9.1.1). The exported project does not yet include a Gradle wrapper.

Open the repository root in Android Studio and select the local Gradle 9.3.1 distribution. The default Android debug signing key works when the optional AI Studio debug.keystore is absent. Do not commit keystores.

From a terminal with Gradle and the Android SDK configured:

```sh
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

For an authorized Android device or emulator:

```sh
gradle :app:connectedDebugAndroidTest
```

## Gemini and App Check

Gemini is called through Firebase AI Logic, not a raw Gemini API key. For device inference outside AI Studio, configure your authorized Firebase project for application ID `com.aistudio.nova.yzkxmp`, provide the project-specific `app/google-services.json` locally if required, and register the debug signing identity/App Check token through Firebase. Release attestation must be verified separately. Never publish debug tokens, private API keys, service-account credentials, or signing keys. The optional OpenAI provider accepts a manually configured key.

The CI build does not require live Firebase credentials; passing CI is not proof of live Gemini or App Check functionality.

AI Studio project: https://ai.studio/apps/0a703c57-d300-4c32-abc1-77727680dab0

## Development

NOVA-001 establishes the synced AI Studio source and a reproducible build/test baseline. Preserve the existing Compose UI and Room data model. Use feature branches and require a successful build and test run before merging. Test voice, chat persistence, sharing and App Check on a physical device before release.
