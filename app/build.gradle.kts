import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use(::load)
    }
}

fun escapeBuildConfigLiteral(raw: String): String =
    raw.replace("\\", "\\\\").replace("\"", "\\\"")

fun readLocalOrEnvBuildProperty(key: String): String {
    val fromLocalProps = localProperties.getProperty(key)?.trim().orEmpty()
    if (fromLocalProps.isNotEmpty()) return fromLocalProps
    val fromGradleProps = providers.gradleProperty(key).orNull?.trim().orEmpty()
    if (fromGradleProps.isNotEmpty()) return fromGradleProps
    return System.getenv(key)?.trim().orEmpty()
}

val stravaClientId = escapeBuildConfigLiteral(readLocalOrEnvBuildProperty("STRAVA_CLIENT_ID"))
val stravaClientSecret = escapeBuildConfigLiteral(readLocalOrEnvBuildProperty("STRAVA_CLIENT_SECRET"))
val skiPmTilesUrl = escapeBuildConfigLiteral(readLocalOrEnvBuildProperty("SKI_PMTILES_URL"))
val groupSyncUrl = escapeBuildConfigLiteral(readLocalOrEnvBuildProperty("GROUP_SYNC_URL"))
val groupSyncApiKey = escapeBuildConfigLiteral(readLocalOrEnvBuildProperty("GROUP_SYNC_API_KEY"))

val robolectricRuntimeSdk = configurations.create("robolectricRuntimeSdk") {
    isTransitive = false
}

val robolectricOfflineDepsDir = layout.buildDirectory.dir("robolectric-deps")

val prepareRobolectricOfflineDeps = tasks.register<Sync>("prepareRobolectricOfflineDeps") {
    from(robolectricRuntimeSdk)
    into(robolectricOfflineDepsDir)
}

android {
    namespace = "app.pistelab.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.pistelab.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 56
        versionName = "0.28.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "STRAVA_CLIENT_ID", "\"$stravaClientId\"")
        buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"$stravaClientSecret\"")
        buildConfigField("String", "SKI_PMTILES_URL", "\"$skiPmTilesUrl\"")
        buildConfigField("String", "GROUP_SYNC_URL", "\"$groupSyncUrl\"")
        buildConfigField("String", "GROUP_SYNC_API_KEY", "\"$groupSyncApiKey\"")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("boolean", "ENABLE_SELF_UPDATER", "true")
            buildConfigField("boolean", "ENABLE_EXTERNAL_DONATIONS", "true")
            buildConfigField("boolean", "ENABLE_PLAY_TIP_JAR", "false")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_SELF_UPDATER", "false")
            buildConfigField("boolean", "ENABLE_EXTERNAL_DONATIONS", "false")
            buildConfigField("boolean", "ENABLE_PLAY_TIP_JAR", "true")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Never embed developer OAuth client secrets into public release APKs.
            buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.useJUnitPlatform()
            it.dependsOn(prepareRobolectricOfflineDeps)
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty(
                "robolectric.dependency.dir",
                robolectricOfflineDepsDir.get().asFile.absolutePath
            )
        }
    }

    dependenciesInfo {
        // Exclude Google's proprietary encrypted DependencyInfo signing block
        // for reproducible, scanner-clean IzzyOnDroid / F-Droid APK builds.
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.play.services.location)
    implementation(libs.play.services.wearable)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp.core)
    implementation(libs.maplibre.android.sdk)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.health.connect.client)
    implementation(libs.androidx.profileinstaller)
    "playImplementation"("com.android.billingclient:billing-ktx:8.0.0")

    testImplementation(libs.junit4)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.robolectric)
    robolectricRuntimeSdk(libs.robolectric.android.all.sdk35)
    testImplementation(libs.asm.core)
    testImplementation(libs.asm.commons)
    testImplementation(libs.asm.tree)
    testImplementation(libs.asm.util)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
