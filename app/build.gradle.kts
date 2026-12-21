plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val ciVersionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 2
val signingStorePath = providers.environmentVariable("LUMATV_KEYSTORE_PATH").orNull
val signingStorePassword = providers.environmentVariable("LUMATV_STORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("LUMATV_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("LUMATV_KEY_PASSWORD").orNull
val hasPermanentSigning = listOf(signingStorePath, signingStorePassword, signingKeyAlias, signingKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "cl.lumatv.app"
    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    defaultConfig {
        applicationId = "cl.lumatv.app"
        minSdk = 23
        targetSdk = 35
        versionCode = ciVersionCode.coerceAtLeast(2)
        versionName = "0.1.${ciVersionCode}"
    }

    if (hasPermanentSigning) {
        signingConfigs {
            create("permanent") {
                storeFile = file(signingStorePath!!)
                storeType = "PKCS12"
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (hasPermanentSigning) signingConfig = signingConfigs.getByName("permanent")
        }
        release {
            if (hasPermanentSigning) signingConfig = signingConfigs.getByName("permanent")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    applicationVariants.all {
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName = "LumaTV.apk"
        }
    }

    buildFeatures { compose = true }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("androidx.media3:media3-decoder:1.11.1")
    implementation("io.github.linusbjorklund.glimt:media3-ffmpeg-decoder:1.11.1-1@aar")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
