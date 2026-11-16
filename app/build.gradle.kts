import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

// Segredos locais (nunca commitados — local.properties já é ignorado pelo git).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) load(FileInputStream(file))
}

android {
    namespace = "com.dancaai.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dancaai.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        // Runner dos testes instrumentados (app/src/androidTest). Sem ele o
        // `connectedDebugAndroidTest` não encontra teste nenhum.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // URL do Google Apps Script que recebe as capturas de pontos corporais
        // (ver README/CLAUDE.md). Vazio = envio automático desativado, sem quebrar o build.
        buildConfigField(
            "String", "SHEETS_WEBHOOK_URL",
            "\"${localProperties.getProperty("SHEETS_WEBHOOK_URL", "")}\"",
        )
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    // Runtime TFLite para o classificador de passos treinado em
    // training/movement_classifier/. O MediaPipe acima embute o próprio runtime,
    // mas não expõe API para rodar um modelo nosso — daí a dependência separada.
    // Se o build acusar .so duplicado (libtensorflowlite_jni.so), a saída é um
    // `packaging { jniLibs { pickFirsts += ... } }` no bloco android, não remover
    // esta linha.
    implementation("org.tensorflow:tensorflow-lite:2.16.1")

    val cameraxVersion = "1.3.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // Persistência: Room para o histórico de sessões, DataStore para perfil/preferências.
    val roomVersion = "2.8.4"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("androidx.datastore:datastore-preferences:1.2.1")

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // Jetpack Compose
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.navigation:navigation-compose:2.8.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}