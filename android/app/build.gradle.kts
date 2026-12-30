plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
}

android {
    // Play splits language resources by device locale; the in-app language picker needs all of them.
    bundle { language { enableSplit = false } }
    namespace = "com.goldaiquant.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.goldaiquant.app"
        minSdk = 26
        targetSdk = 36   // 2026-12-22: Play requires API 36
        // Grows with every CI build, so each new APK installs as an update over the previous one.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
        versionName = "0.3.0"
        buildConfigField("boolean", "FROM_PLAY", (project.findProperty("upload") == "true").toString())
        resourceConfigurations += listOf("en", "ar", "fr", "es", "pt-rBR")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // One fixed signing key for every build (CI runners would otherwise each generate a new debug key, and
    // Android refuses to update an app signed with a different key). Debug/test key only — not for the Play Store.
    signingConfigs {
        // 2026-12-20 (owner, Google Play): the private upload key, only when the CI secrets are there (-Pupload=true);
        // the sideload APK keeps the debug key so it still updates over the installed app
        create("upload") {
            val ks = System.getenv("ANDROID_KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
        getByName("debug") {
            storeFile = file("ci-debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so the CI artifact is installable; use your own keystore for distribution.
            signingConfig = if (project.findProperty("upload") == "true") signingConfigs.getByName("upload")
                            else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // Reason codes without a translation intentionally fall back to the English default (see tools/gen_strings.py).
    lint { disable += "MissingTranslation" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    sourceSets["androidTest"].assets.srcDir("src/test/resources")
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")  // 2026-12-08: settings / news icons
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-crashlytics")  // 2026-12-07: anonymous crash reports (switch in Settings)
    // 2026-12-20 (owner): Google sign-in, Google Play subscriptions
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.android.billingclient:billing-ktx:8.0.0")
    implementation("com.google.android.play:app-update-ktx:2.1.0")
    implementation("com.google.android.gms:play-services-ads:24.8.0")   // 2026-12-25: rewarded ad (owner «نعم»); 25.x needs a newer Kotlin
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    implementation("com.google.android.play:integrity:1.4.0")   // 2026-12-24: Play Integrity with the account check   // 2026-12-24: forced update (owner «نعم»)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.work:work-testing:2.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // real org.json on the JVM (android.jar only has stubs)
}
