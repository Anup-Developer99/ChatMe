plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}
android {
    namespace = "com.anup.chatme"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.anup.chatme"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "FIREBASE_API_KEY", "\"" + providers.environmentVariable("FIREBASE_API_KEY").orElse("").get() + "\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"" + providers.environmentVariable("FIREBASE_APP_ID").orElse("").get() + "\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"" + providers.environmentVariable("FIREBASE_PROJECT_ID").orElse("").get() + "\"")
        buildConfigField("String", "FIREBASE_MESSAGING_SENDER_ID", "\"" + providers.environmentVariable("FIREBASE_MESSAGING_SENDER_ID").orElse("").get() + "\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
