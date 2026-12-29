# ChatMe Android
Native Android application built with Kotlin and Jetpack Compose.

GitHub Actions builds a debug APK on every push to main and on manual dispatch. The artifact is named ChatMe-APK and contains ChatMe.apk.

Required repository Actions secrets:
- FIREBASE_API_KEY
- FIREBASE_APP_ID
- FIREBASE_PROJECT_ID
- FIREBASE_MESSAGING_SENDER_ID

This is the initial native Android scaffold. Firebase SDK initialization and CI packaging are present; access-code verification, unique username registration, friend requests, direct messaging and community messaging still need to be ported and tested.
