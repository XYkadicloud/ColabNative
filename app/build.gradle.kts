plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val colabClientId: String = (providers.gradleProperty("colabClientId").orNull
    ?: "REPLACE_WITH_ANDROID_OAUTH_CLIENT_ID.apps.googleusercontent.com").trim()

val colabRedirectScheme: String =
    "com.googleusercontent.apps." + colabClientId.removeSuffix(".apps.googleusercontent.com")

android {
    // 仓库自带 debug 签名，保证本机与 CI 构建出来的包 SHA-1 一致（OAuth 只需登记一次）。
    signingConfigs {
        getByName("debug") {
            val bundled = rootProject.file("keystore/debug.keystore")
            if (bundled.exists()) {
                storeFile = bundled
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    namespace = "dev.colabnative"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.colabnative"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.1"

        // AppAuth 库自带的 RedirectUriReceiverActivity 会占用 appAuthRedirectScheme，
        // 这里给一个占位值，避免它抢走真实回调；真实回调由 MainActivity 处理。
        manifestPlaceholders["appAuthRedirectScheme"] = "dev.colabnative.oauth.placeholder"

        // Google Android OAuth 的回调 scheme = 反转的 client id（去掉 .apps.googleusercontent.com）
        // 必须与 AuthConfig.REDIRECT_SCHEME 保持一致
        manifestPlaceholders["colabRedirectScheme"] = colabRedirectScheme
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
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
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:auth"))
    implementation(project(":core:colab-api"))
    implementation(project(":core:jupyter"))
    implementation(project(":core:storage"))
    implementation(project(":core:service"))
    implementation(project(":feature:runtime"))
    implementation(project(":feature:notebook"))
    implementation(project(":feature:terminal"))
    implementation(project(":feature:ai-secrets"))

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
