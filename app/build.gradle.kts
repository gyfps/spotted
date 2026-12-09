plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.spotted"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.spotted.seeker"
        minSdk = 26
        targetSdk = 37
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.0.0"

        // Market data built daily from the CoinGecko API by .github/workflows/data.yml.
        // The app never holds an API key.
        buildConfigField("String", "DATA_URL", "\"https://raw.githubusercontent.com/gyfps/spotted/main/data/market.json\"")
        buildConfigField("String", "RPC_URL", "\"${project.findProperty("rpcUrl") ?: "https://api.mainnet-beta.solana.com"}\"")
        // Identity the wallet shows in its approval sheet.
        buildConfigField("String", "IDENTITY_URI", "\"https://gyfps.github.io/spotted\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // A public signing key so every build installs over the last one. It is in the repo on purpose:
    // it signs a hackathon build, not a store release. Set SPOTTED_KEYSTORE to sign with your own.
    signingConfigs {
        create("release") {
            val own = System.getenv("SPOTTED_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
            storeFile = own ?: file("spotted-demo.keystore")
            storePassword = if (own != null) System.getenv("SPOTTED_KEYSTORE_PASS") else "spotted-demo"
            keyAlias = if (own != null) System.getenv("SPOTTED_KEY_ALIAS") ?: "spotted" else "spotted"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Seeker phones are arm64; the x86_64 build is for the emulator in CI.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.text)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    implementation(libs.multimult)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.glance.appwidget)
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation(libs.androidx.compose.ui.tooling)
}
