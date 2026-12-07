import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.fa.baiboly"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fa.baiboly"
        minSdk = 23
        targetSdk = 36
        versionCode = 4
        versionName = "5.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // La clé API Gemini est lue depuis local.properties (jamais commitée).
        buildConfigField(
            "String",
            "GEMINI_API_KEY",
            "\"${localProperties.getProperty("GEMINI_API_KEY") ?: ""}\""
        )

        // Coordonnées affichées dans la page "Mombamomba". Elles sont
        // renseignées dans local.properties (ignoré par git) : aucune
        // adresse personnelle n'est écrite dans le code source.
        buildConfigField(
            "String",
            "CONTACT_EMAIL",
            "\"${localProperties.getProperty("CONTACT_EMAIL") ?: ""}\""
        )
        buildConfigField(
            "String",
            "DEVELOPER_NAME",
            "\"${localProperties.getProperty("DEVELOPER_NAME") ?: ""}\""
        )
        buildConfigField(
            "String",
            "WEBSITE_URL",
            "\"${localProperties.getProperty("WEBSITE_URL") ?: ""}\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.lifecycle.livedata.ktx)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    // org.json réel pour les tests JVM des gabarits (le stub Android lève
    // une exception hors appareil) — dépendance de test uniquement.
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("org.jsoup:jsoup:1.15.4")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.google.ai.client.generativeai:generativeai:0.9.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
// Nécessaire pour gérer les tâches asynchrones en Java si ce n'est pas déjà présent
    implementation("com.google.guava:guava:31.1-android")
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-tables:4.6.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")

    // Transfert WiFi local : serveur HTTP embarqué + QR code
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.4.1")
    implementation("com.journeyapps:zxing-android-embedded:3.6.0")

}