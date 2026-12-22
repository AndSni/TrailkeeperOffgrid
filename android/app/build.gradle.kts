import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Release signing is driven by a keystore.properties file that is NOT in git.
// CI writes it from repository secrets; see .github/workflows/release.yml and
// docs/BLUEPRINT.md sec 2.3.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.asnidev.trailkeeperoffgrid"
    compileSdk = 36

    defaultConfig {
        // Public/Play identity — matches the com.<name>.app convention
        // SharpRight (com.sharpright.app) and XCMr (com.xcmr.app) already
        // use, dropping the "asnidev" dev-namespace prefix. Deliberately
        // NOT the same as `namespace` above (that stays the internal code
        // package - Kotlin sources are untouched by this).
        applicationId = "com.trailkeeperoffgrid.app"
        minSdk = 26
        targetSdk = 36
        // Keep a literal number here: F-Droid's update check and
        // .github/workflows/release.yml read it with a regex.
        versionCode = 21
        versionName = "0.3.13"
        // No API base URLs: Trailkeeper Offgrid has no backend. The only
        // network use is the optional map-region download and update check
        // (see docs/BLUEPRINT.md sec 5 / 7.6), which use absolute URLs.
    }

    signingConfigs {
        create("release") {
            if (keystoreProperties.isNotEmpty()) {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // No META-INF/version-control-info.textproto: it records how the
            // source was checked out, which F-Droid's build would have to
            // reproduce byte for byte.
            vcsInfo.include = false
            // Unsigned when keystore.properties is absent (F-Droid builds
            // this way). Never falls back to the debug key.
            signingConfig =
                if (keystoreProperties.isNotEmpty()) signingConfigs.getByName("release")
                else null
        }
    }

    // Store native libraries compressed. AGP 8 stores them uncompressed by
    // default, which made the MapLibre .so files about 42 MB larger.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    // AGP embeds a Play Console "dependency metadata" block into every
    // release APK/AAB by default (since 7.4) - an extra signing-block
    // payload F-Droid's scanner correctly flags as unexpected content in a
    // signed release. Not used, not wanted: this app isn't distributed
    // through Play.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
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
}

// Copy only the changelog of the current versionCode into the APK assets
// (whatsnew/changelog.txt), for the what's new dialog. A plain file copy:
// no timestamps, no absolute paths, so the build stays reproducible.
val whatsNewDir = layout.buildDirectory.dir("generated/whatsnew")
val copyWhatsNew =
    tasks.register<Copy>("copyWhatsNew") {
        from(rootProject.file("../metadata/en-US/changelogs/${android.defaultConfig.versionCode}.txt"))
        into(whatsNewDir.map { it.dir("whatsnew") })
        rename { "changelog.txt" }
    }
android.sourceSets["main"].assets.srcDir(whatsNewDir)
tasks
    .matching {
        (it.name.startsWith("merge") && it.name.endsWith("Assets")) || it.name.contains("lint", true)
    }
    .configureEach { dependsOn(copyWhatsNew) }

// Room is the source of truth here, so the schema is exported and version
// bumps must ship a tested Migration (docs/BLUEPRINT.md sec 3.4).
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.fragment:fragment-ktx:1.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Local reminders (inspection due / task overdue) — no server, no FCM.
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Room - the local database (the ONLY copy of the user's data).
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // JSON: geometry columns, photo manifests, export files.
    implementation("com.google.code.gson:gson:2.11.0")

    // Task photos: local-file image loading + Compose AsyncImage.
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // MapLibre Native - vector map, trail/task overlays, the GPS puck.
    // Offline .pmtiles tiles are the next slice (docs/BLUEPRINT.md sec 5).
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    // No Play Services location dependency: this app must work flawlessly
    // off-grid, so every GPS fix (map puck, track recording, one-shot
    // marking, Developer options) goes straight through android.location's
    // LocationManager GPS_PROVIDER - see location/RawGps.kt.

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Plain-JVM migration test (data/local/MigrationSqlTest.kt) — a real
    // SQLite engine, no Android/Robolectric, so it stays fast in CI.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
}
