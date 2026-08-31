plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example.saferoute"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.saferoute"
        minSdk = 24
        //noinspection OldTargetApi
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        getByName("debug") {
            buildConfigField("String", "BACKEND_BASE_URL", "\"http://10.0.2.2:8000\"")
            buildConfigField("String", "MAPTILER_API_KEY", "\"68h8fiy2MpTzU1YewSBK\"")
        }
        create("staging") {
            initWith(getByName("debug"))
            buildConfigField("String", "BACKEND_BASE_URL", "\"https://staging.saferoute.com/api\"")
            buildConfigField("String", "MAPTILER_API_KEY", "\"68h8fiy2MpTzU1YewSBK\"")
        }
        getByName("release") {
            optimization {
                enable = false
            }
            buildConfigField("String", "BACKEND_BASE_URL", "\"https://api.saferoute.com\"")
            buildConfigField("String", "MAPTILER_API_KEY", "\"68h8fiy2MpTzU1YewSBK\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.database)
    implementation(libs.firebase.storage)
    implementation(libs.play.services.maps)
    implementation(libs.play.services.location)
    implementation(libs.osmdroid.android)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.cardview)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    
    // Google Sign-In
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // Room Database
    implementation("androidx.room:room-runtime:2.6.1")
    annotationProcessor("androidx.room:room-compiler:2.6.1")

    // Glide library for image loading
    implementation("com.github.bumptech.glide:glide:4.16.0")
    annotationProcessor("com.github.bumptech.glide:compiler:4.16.0")

    // SwipeRefreshLayout
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")

    // WorkManager
    implementation("androidx.work:work-runtime:2.9.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.6.1")
    androidTestImplementation("androidx.test:rules:1.6.1")
}