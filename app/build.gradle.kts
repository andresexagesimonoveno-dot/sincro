plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Únicos dos valores de identidad: renombrar aquí.
val sincroLabel = "Sincro"
val sincroApplicationId = "com.sincro.launcher"

android {
    namespace = "com.sincro.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = sincroApplicationId
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
        manifestPlaceholders["appLabel"] = sincroLabel
        manifestPlaceholders["settingsAction"] = "$sincroApplicationId.action.OPEN_SETTINGS"
        buildConfigField("String", "APP_LABEL", "\"$sincroLabel\"")
        buildConfigField("String", "APP_ID", "\"$sincroApplicationId\"")
        val functionsBase = (project.findProperty("NEXO_FUNCTIONS_BASE") as String?)
            ?: "https://gmctdalicudzlztimvun.supabase.co/functions/v1"
        val campaignSecret = (project.findProperty("NEXO_CAMPAIGN_SECRET") as String?)
            ?: "CAMBIAR-ESTE-SECRETO-por-uno-largo-y-aleatorio"
        buildConfigField("String", "FUNCTIONS_BASE", "\"$functionsBase\"")
        buildConfigField("String", "CAMPAIGN_SECRET", "\"$campaignSecret\"")
    }

    buildTypes {
        release {
            // R8 quita código sin usar: APK más pequeño y arranque más rápido.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Firma de desarrollo: válida para uso personal, no para publicar.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}

// FCM remains optional for local builds: the HTTP polling fallback works without this file.
if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}
