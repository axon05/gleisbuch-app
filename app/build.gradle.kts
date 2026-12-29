import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    // Sammelt die Lizenzen aller Bibliotheken ein: ./gradlew :app:exportLibraryDefinitions, dann tools/licenses.py.
    alias(libs.plugins.aboutlibraries)
}

// Schlüssel zum Signieren der Veröffentlichung. Die Datei liegt nur auf dem Rechner, nie in Git.
val keystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "io.github.axon05.gleisbuch.app"
    // 37.1: Die Compose-Bibliotheken wollen das Nebenrelease. Bei der Bahn hieße das Zwischenhalt.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // Kleine Test-APK zum Verschicken: ./gradlew :app:assembleDebug -Pabi=arm64-v8a (nur diese Architektur).
        (project.findProperty("abi") as String?)?.let { ndk { abiFilters += it } }
        // Nach dem ersten Upload in Google Play nie mehr ändern.
        applicationId = "app.gleisbuch"
        minSdk = 29
        targetSdk = 37
        versionCode = providers.gradleProperty("gleisbuchVersionCode").get().toInt()
        versionName = providers.gradleProperty("gleisbuchVersionName").get()
        // Jede Gleisbuch-App meldet sich mit dieser Träwelling-Anwendung an. Öffentliche Kennung, kein Geheimnis.
        buildConfigField("String", "TRAEWELLING_CLIENT_ID", "\"499\"")
        buildConfigField("String", "PROJECT_URL", "\"${providers.gradleProperty("gleisbuchProjectUrl").get()}\"")
        buildConfigField("String", "WEBSITE_URL", "\"${providers.gradleProperty("gleisbuchWebsiteUrl").get()}\"")
        buildConfigField("String", "CONTACT_MAIL", "\"${providers.gradleProperty("gleisbuchContactMail").get()}\"")
        // Testwerkzeuge per adb (Demo, Design, Simulation). Nur Debug und die Messfassung, nie in der Veröffentlichung.
        buildConfigField("boolean", "TOOLS", "false")
        buildConfigField("boolean", "TRIAL", "false")
        manifestPlaceholders["loginScheme"] = "gleisbuch"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystore.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "TOOLS", "true")
            // -Pbeside installiert die Debug-App neben der aus Google Play, mit eigenen Daten.
            if (project.hasProperty("beside")) applicationIdSuffix = ".debug"
            // -Ptrial: "Gleisbuch Test" für echte Fahrten. Der Autopilot läuft mit, bucht aber nie etwas bei Träwelling.
            if (project.hasProperty("trial")) {
                applicationIdSuffix = ".test"
                buildConfigField("boolean", "TRIAL", "true")
                // Den Rücksprung der richtigen App nicht wegschnappen.
                manifestPlaceholders["loginScheme"] = "gleisbuch-test"
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // Wie release (R8, verkleinert), aber mit dem Debug-Schlüssel signiert.
        // Zum Prüfen auf dem Handy, ob R8 nichts Wichtiges wegoptimiert hat. Installiert sich neben der Debug-App.
        create("minified") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            // -PinPlace ersetzt die Debug-App auf dem Handy, mit Anmeldung und Daten: für ehrliche Messungen.
            applicationIdSuffix = if (project.hasProperty("inPlace")) null else ".minified"
            matchingFallbacks += "release"
        }
        // ./gradlew :app:assembleMeasure -Pmeasure: so schnell wie release, aber mit den Testwerkzeugen. Zum Messen von Rucklern.
        if (project.hasProperty("measure")) create("measure") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".measure"
            isProfileable = true
            buildConfigField("boolean", "TOOLS", "true")
            matchingFallbacks += "release"
        }
    }

    if (project.hasProperty("trial")) sourceSets.getByName("debug") {
        res.directories += "src/trial/res"
        kotlin.directories += "src/trial/kotlin"
    }
    if (project.hasProperty("trial")) sourceSets.getByName("testDebug").kotlin.directories += "src/trial/test/kotlin"
    if (project.hasProperty("measure")) sourceSets.getByName("measure") {
        kotlin.directories += "src/debug/kotlin"
        manifest.srcFile("src/debug/AndroidManifest.xml")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        // Texte für Toasts und Hinweise werden erst beim Ereignis gelesen, dann stimmt die Sprache.
        disable += "LocalContextGetResourceValueCall"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    // Verkehrsmittel-Symbole (Bus, Tram, U-Bahn, Fähre …). R8 wirft alle ungenutzten wieder raus.
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.browser)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt bringt eine ältere Metadaten-Bibliothek mit, die Kotlin 2.5 nicht lesen kann. Wir reichen die passende nach.
    ksp(libs.kotlin.metadata.jvm)
    annotationProcessor(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    // Hintergrundarbeit der Widgets.
    implementation(libs.androidx.work.runtime)
    // Compose-UI-Tests auf dem Gerät: ./gradlew :app:connectedDebugAndroidTest
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // Widget für den Startbildschirm, geschrieben wie Compose.
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.ktor.client.okhttp)
    // Coil lädt Bilder; über Ktor.
    implementation(libs.coil.compose)
    // Milchglas: Unschärfe dessen, was hinter der Navigationspille liegt.
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.coil.network.ktor3)
    // Update-Hinweis aus Google Play. Die einzige Bibliothek hier, die nicht quelloffen ist.
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    // Android-Unit-Tests laufen mit JUnit 4; kotlin-test-junit verbindet kotlin.test damit.
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.ktor.client.mock)
}

/**
 * Der Trainer für das Fahrtmodell (app/src/test/.../trainer/Trainer.kt): läuft endlos, bis man ihn anhält, und schreibt
 * bessere Modelle nach app/src/main/assets/autopilot-model.json. Braucht tools/autopilot-trainer/world.py.
 * Mit -Prounds=N nur N Runden.
 */
tasks.register<JavaExec>("autopilotTrainer") {
    group = "autopilot"
    description = "Trains the ride model on simulated rides and exports better models"
    val unitTest = tasks.named<Test>("testDebugUnitTest")
    dependsOn("compileDebugUnitTestKotlin", "compileDebugUnitTestJavaWithJavac")
    classpath = files(unitTest.map { it.classpath })
    mainClass = "io.github.axon05.gleisbuch.app.autopilot.trainer.TrainerKt"
    args(rootDir.absolutePath, (findProperty("rounds") ?: "").toString())
    javaLauncher = unitTest.flatMap { it.javaLauncher }
}

// Das Manifest der Testversion kommt zu dem der Debug-App dazu.
if (project.hasProperty("trial")) androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) {
    it.sources.manifests.addStaticManifestFile("src/trial/AndroidManifest.xml")
}
