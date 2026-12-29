plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Únicos dos valores de identidad: renombrar aquí.
val sincroLabel = "Sincro"
val sincroApplicationId = "com.sincro.launcher"

android {
    namespace = sincroApplicationId
    compileSdk = 34
    defaultConfig {
        applicationId = sincroApplicationId
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["appLabel"] = sincroLabel
        buildConfigField("String", "APP_LABEL", "\"$sincroLabel\"")
        buildConfigField("String", "APP_ID", "\"$sincroApplicationId\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    kotlinOptions { jvmTarget = "17" }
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
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
