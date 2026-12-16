plugins {
    id("com.android.library")
}

android {
    namespace = "com.highcapable.kavaref.android"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        optIn.add("com.highcapable.kavaref.runtime.annotation.InternalApi")
    }
}

dependencies {
    compileOnly("androidx.annotation:annotation:1.11.0")
}
