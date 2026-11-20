# Project workflow

- After each completed, verified change, commit the relevant source changes and push to this repository's configured GitHub remote. Do not leave completed work local-only without reporting the blocker.
- Preserve unrelated user changes. Never commit credentials, signing keys, private Firebase configuration, or player health/progress data; honor `.gitignore`.
- ASCEND in this repository is a native Kotlin/Jetpack Compose Android app. Run it on an Android device or emulator using the README instructions; there is no browser development server. For localhost errors, confirm the URL and owning project before changing code or stopping another project's server.
