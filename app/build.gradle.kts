plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.vipemee.frogtick"
    compileSdk = 37 // required by mls-kmp, as in HopMap

    defaultConfig {
        applicationId = "io.github.vipemee.frogtick"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "0.1.0-beta7"
        resourceConfigurations += listOf("en", "fr")
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        // Dedicated release key from ~/.gradle/gradle.properties or CI secrets, never committed.
        // Without it a release build is signed with the local debug key: test builds only.
        create("release") {
            fun secret(name: String): String? = (project.findProperty(name) as String?) ?: System.getenv(name)
            val store = secret("FROGTICK_RELEASE_STORE_FILE")?.let { file(it) }
            if (store != null) {
                if (!store.exists()) throw GradleException("FROGTICK_RELEASE_STORE_FILE points to a missing file")
                storeFile = store
                storePassword = secret("FROGTICK_RELEASE_STORE_PASSWORD")
                keyAlias = secret("FROGTICK_RELEASE_KEY_ALIAS")
                keyPassword = secret("FROGTICK_RELEASE_KEY_PASSWORD")
            } else {
                initWith(getByName("debug"))
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }
    // Lint cannot read the API 37 platform files with this Android plugin, and fails on the included library.
    lint { checkReleaseBuilds = false }
    buildFeatures { buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    packaging { resources.excludes += "META-INF/versions/**" }
}

dependencies {
    implementation(project(":core"))
    implementation("io.github.vipemee:pond-kit:0.1.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.5.0")
}
