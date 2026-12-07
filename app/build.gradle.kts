import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/*
 * Release signing key, kept OUTSIDE the repo. Looked up in this order:
 *   1. -PmoaningFrogSigning=/path/to/file.properties (or the same key in ~/.gradle/gradle.properties)
 *   2. MOANING_FROG_SIGNING environment variable
 *   3. ~/.keystores/moaning-frog.properties
 * The file holds storeFile, storePassword, keyAlias and keyPassword. Updates only install when
 * they're signed with the same key, so back the key up.
 */
val releaseSigning: Properties? = run {
    val path = (findProperty("moaningFrogSigning") as String?)
        ?: System.getenv("MOANING_FROG_SIGNING")
        ?: "${System.getProperty("user.home")}/.keystores/moaning-frog.properties"
    val f = file(path)
    if (f.exists()) Properties().apply { f.inputStream().use { load(it) } } else null
}

// Firebase is optional at build time: the game works fully offline, and the
// online leaderboard switches on once app/google-services.json is present.
val hasFirebaseConfig = file("google-services.json").exists()
if (hasFirebaseConfig) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

android {
    namespace = "com.moaningfrog"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.moaningfrog"
        minSdk = 26
        targetSdk = 36
        // -P overrides are for testing updates.
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 3
        versionName = (findProperty("appVersionName") as String?) ?: "1.1"
        buildConfigField("boolean", "HAS_FIREBASE", hasFirebaseConfig.toString())
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (releaseSigning != null) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("Moaning Frog: no release key found, signing release with the debug key.")
                signingConfigs.getByName("debug")
            }
        }
        debug {
            // Same key as releases when it's available, so a debug build and a release can
            // replace each other on a phone without uninstalling (which would lose its data).
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
