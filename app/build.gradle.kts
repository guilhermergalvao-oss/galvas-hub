import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Chave de assinatura: no notebook vem do keystore.properties; no GitHub vem dos "secrets".
// A MESMA chave em todo lugar = o celular aceita as atualizações automáticas.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun keyValue(prop: String, env: String): String? = keyProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.galvas.hub"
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
        applicationId = "com.galvas.hub"
        minSdk = 26
        targetSdk = 35
        // No GitHub, cada montagem ganha um número maior (é isso que faz o celular ver "versão nova")
        val build = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionCode = build
        versionName = "1.$build"
    }

    buildTypes {
        val galvas = signingConfigs.getByName("galvas")
        val hasKey = galvas.storeFile != null
        release {
            // "enxugador": corta o código e os ícones que o app não usa (deixa o app bem menor e mais rápido)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasKey) signingConfig = galvas
        }
        debug {
            // instalar pelo Android Studio com a mesma chave das atualizações
            if (hasKey) signingConfig = galvas
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.7.0") // carregar fotos da galeria
    // Quadro/colagem: recorte automático do fundo (roda no celular, pelo Google Play Services)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
