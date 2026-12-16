import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystorePropsFile = rootProject.file("keystore/keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) FileInputStream(keystorePropsFile).use { load(it) }
}

android {
    namespace = "com.community.gov"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.community.gov"
        minSdk = 26
        targetSdk = 35
        versionCode = 31
        versionName = "0.8.4"
        buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8000/\"")
        // 演示包：登录页「一键填入账号密码」是否可用。演示要现场切 7 个角色，
        // 手输口令太慢且易错；口令仅限后端 seed 的演示账号（RUN.md 已公开）。
        buildConfigField("boolean", "QUICK_ACCOUNTS", "true")
        // 契约版本单一来源：页面文案只引用这两个字段，升级接口时只改这里。
        buildConfigField("String", "API_CONTRACT_VERSION", "\"v1.8\"")
        buildConfigField("String", "API_CONTRACT_REVISION", "\"4\"")
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            // 演示包默认指向本机网关（8100）：经 adb reverse 后手机访问 127.0.0.1:8100，
            // 智能体三组走本地模型；网关未启动时可在「连接设置」改回 8000 直连后端。
            // （原为 10.47.37.195:8000，该主机已下线；内网地址可用 10.19.233.34:8000）
            buildConfigField("String", "API_BASE_URL", "\"http://127.0.0.1:8100/\"")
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
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
