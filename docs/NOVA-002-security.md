# NOVA-002 — Security and AI integration

Changes preserve the existing AI Studio application and Room schema.

- Keystore AES/GCM storage no longer saves or returns reversible fallback values. Existing authenticated ciphertext remains readable. Legacy fallback values migrate on first read; if secure migration fails they are discarded, so a user may need to re-enter an optional key. Clearing a key removes both preference fields. No real credentials are included in tests.
- Debug App Check is debug-only. AI Studio's first-launch token handoff is retained in debug builds for compatibility; it uses Firebase's internal preferences and does not overwrite an existing token. Keep debug APKs/tokens private. The release variant retains the existing reCAPTCHA configuration and never imports the debug provider. Gemini calls are blocked if local App Check initialization has not succeeded. This is not proof of server-side enforcement or successful attestation.
- Optional OpenAI credentials are entered through Settings only, not injected into APKs via the Secrets Gradle Plugin. Provider errors avoid copying raw response bodies and exception details into chat history. 
- Automatic cloud backup and device transfer are disabled/excluded for app data, including local conversations and preferences. Existing chats are not deleted; explicit Markdown export is unchanged. Users should export anything needed before uninstall/device replacement.
- CI retains debug APK, JVM/Robolectric tests and debug lint, and compiles the release Kotlin variant separately without requiring signing credentials.

## Validation
Automated tests cover encryption roundtrip, independent IVs, tampering, missing keys, legacy migration, removal, App Check readiness, and safe OpenAI HTTP errors.

Physical-device checks remain necessary: Android Keystore behavior, AI Studio debug-token enrollment, release reCAPTCHA attestation, Firebase Console enforcement and a real Gemini request; optional OpenAI request requires a user's own key. Room is still protected by Android's app sandbox, not independently encrypted. Previously exported data/backups aren't retroactively removed. No Firebase console settings or billing are changed.
