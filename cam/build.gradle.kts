import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Mesma chave de assinatura do Galvas Hub (ver app/build.gradle.kts)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun keyValue(prop: String, env: String): String? = keyProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.galvas.cam"
    compileSdk = 35

    signingConfigs {
        create("galvas") {
            val store = keyValue("storeFile", "KEYSTORE_FILE")
            if (store != null) {
                storeFile = file(store)
                storePassword = keyValue("storePassword", "KEYSTORE_PASSWORD")
                keyAlias = keyValue("keyAlias", "KEY_ALIAS")
                keyPassword = keyValue("keyPassword", "KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "com.galvas.cam"
        minSdk = 29
        targetSdk = 35
        val build = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionCode = build
        versionName = "1.$build"
        resourceConfigurations += "pt"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") } // só celulares: deixa o app menor
    }

    buildTypes {
        val galvas = signingConfigs.getByName("galvas")
        val hasKey = galvas.storeFile != null
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (hasKey) galvas else signingConfigs.getByName("debug")
        }
        debug { if (hasKey) signingConfig = galvas }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // comprime as bibliotecas da pose: o APK cai pela metade
    packaging { jniLibs { useLegacyPackaging = true } }
    // Referências pessoais (fotos de outras pessoas): ficam fora do GitHub, que é público. Sem a pasta, o app só começa vazio.
    sourceSets.getByName("main").assets.srcDir("referencias")
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Câmera
    val camera = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camera")
    implementation("androidx.camera:camera-lifecycle:$camera")
    implementation("androidx.camera:camera-video:$camera")
    implementation("androidx.camera:camera-view:$camera")

    // Vídeo: tocar e aplicar o Turbo
    val media = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media")
    implementation("androidx.media3:media3-ui:$media")
    implementation("androidx.media3:media3-transformer:$media")
    implementation("androidx.media3:media3-effect:$media")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    // Recorte de pessoas para os posts (roda no celular)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // Pontos do corpo, para trocar de lugar com a referência e vestir roupas (roda no celular)
    // Recorte de reserva, que já vem no app: usado quando o do Google Play falha
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
