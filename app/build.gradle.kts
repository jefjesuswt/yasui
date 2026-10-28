plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.yasui"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.yasui"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
    // Firma release: clave y contraseña en ~/.gradle/gradle.properties
    // (YASUI_KEYSTORE, YASUI_KEYSTORE_PASSWORD), nunca en el repo.
    val ks = providers.gradleProperty("YASUI_KEYSTORE").orNull
    signingConfigs {
        if (ks != null) create("release") {
            storeFile = file(ks)
            storePassword = providers.gradleProperty("YASUI_KEYSTORE_PASSWORD").get()
            keyAlias = "yasui"
            keyPassword = storePassword
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (ks != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.material:material-icons-extended")
    // Igual que Nimbo: M3 1.5 beta sobre el BOM.
    implementation("androidx.compose.material3:material3:1.5.0-beta01")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Navegación con rutas tipadas (@Serializable).
    implementation("androidx.navigation:navigation-compose:2.10.2")
    // DI: Hilt con KSP; hiltViewModel() por destino del NavHost.
    implementation("com.google.dagger:hilt-android:2.60.1")
    ksp("com.google.dagger:hilt-compiler:2.60.1")
    implementation("androidx.hilt:hilt-lifecycle-viewmodel-compose:1.4.0")
    // Preferencias tipadas (los secretos irán en otro DataStore cifrado con Tink).
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    // Secretos: DataStore cifrado con Tink; keyset protegido por Android Keystore.
    implementation("androidx.datastore:datastore-tink:1.3.0")
    implementation("com.google.crypto.tink:tink-android:1.24.0")
    // Imágenes de los anuncios; usa el mismo OkHttp (ver YasuiApplication).
    // ponytail: 3.4.x es la última sobre kotlin-stdlib 2.3 (3.5+ pide Kotlin 2.4).
    implementation("io.coil-kt.coil3:coil-compose:3.4.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.4.0")
    // Red: eBay y OpenCode (tool calling y respuestas tipadas).
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    // Búsquedas en marcha en segundo plano (ADR 0005).
    implementation("androidx.work:work-runtime:2.12.0")
    // Widget de ofertas en la pantalla de inicio.
    implementation("androidx.glance:glance-appwidget:1.2.0")
    // 1.9.x es la línea que acompaña a Kotlin 2.2.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test:2.2.21")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
}
