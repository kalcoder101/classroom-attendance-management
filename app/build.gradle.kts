plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.kal.classattendance"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.kal.classattendance"
        minSdk = 24
        targetSdk = 37
        versionCode = 4
        versionName = "1.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            // No dedicated keystore for this coursework app: sign the
            // optimized release build with the debug key so the APK
            // installs directly when sideloaded
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.androidx.work.runtime)
    implementation("androidx.preference:preference:1.2.1")
    implementation("androidx.security:security-crypto:1.1.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}