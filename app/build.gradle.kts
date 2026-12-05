import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val railTrackApiOrigin = providers.environmentVariable("RAILTRACK_API_ORIGIN")
    .orElse(localProperties.getProperty("railtrack.apiOrigin", ""))
    .get()
    .trim()
    .trimEnd('/')

if (railTrackApiOrigin.isNotEmpty()) {
    val origin = runCatching { URI(railTrackApiOrigin) }.getOrNull()
    require(origin != null && origin.scheme == "https" && origin.host != null &&
        origin.userInfo == null && origin.rawPath.isEmpty() &&
        origin.rawQuery == null && origin.rawFragment == null
    ) {
        "RailTrack API origin must be an HTTPS origin with no credentials, path, query, or fragment."
    }
}

android {
    namespace = "com.second.railtrack"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.second.railtrack"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "RAILTRACK_API_ORIGIN", "\"$railTrackApiOrigin\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.splashscreen)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
