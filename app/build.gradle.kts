import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
fun setting(name: String): String =
    providers.environmentVariable(name).orNull?.trim()?.takeIf { it.isNotBlank() }
        ?: local.getProperty(name, "").trim()

val projectUrl = setting("SUPABASE_URL").trimEnd('/')
val publishableKey = setting("SUPABASE_PUBLISHABLE_KEY")
require(projectUrl.isEmpty() || Regex("https://[a-z0-9-]+[.]supabase[.]co").matches(projectUrl)) {
    "SUPABASE_URL debe ser la URL HTTPS del proyecto en Supabase."
}
require(publishableKey.isEmpty() || Regex("sb_publishable_[A-Za-z0-9_-]+").matches(publishableKey)) {
    "SUPABASE_PUBLISHABLE_KEY solo admite claves públicas sb_publishable_."
}

android {
    namespace = "com.projectpillbox.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.projectpillbox.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SUPABASE_URL", "\"" + projectUrl + "\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"" + publishableKey + "\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.viewmodel.compose)
    implementation(libs.androidx.navigation)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)

    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.json)
    implementation(platform(libs.supabase.bom))
    implementation(libs.bundles.supabase)
    implementation(platform(libs.ktor.bom))
    implementation(libs.ktor.okhttp)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)
    implementation(libs.bundles.camera)
    implementation(libs.androidx.exif)
    implementation(libs.mlkit.text)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    debugImplementation(libs.compose.test.manifest)
}
