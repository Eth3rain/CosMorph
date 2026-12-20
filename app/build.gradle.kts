import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 签名信息放在根目录的 keystore.properties（已加入 .gitignore）。没有这个文件时 release 包不签名。
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) keystorePropertiesFile.inputStream().use { load(it) }
}

android {
    namespace = "com.eth3rain.customtailoring"
    // Compose 1.13 要求 compileSdk 至少为 37.1
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.eth3rain.customtailoring"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.1.1"
    }

    signingConfigs {
        if (keystorePropertiesFile.isFile) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("somaLocal").isPresent) {
                val phone = providers.gradleProperty("phoneDemo").isPresent
                applicationIdSuffix = if (phone) ".humanetsoma" else ".somatryon"
                versionNameSuffix = if (phone) "-humanet-soma" else "-soma"
            }
            // 本机有发布密钥时调试包也用它签名：可以直接覆盖安装手机上的正式包，不用卸载、不丢数据
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // 调试包只装到 arm64 真机，排除其他架构的原生库以缩小体积。
            // 要在电脑的模拟器上走查时，加 -PextraAbi=x86_64 多打一种架构：模拟器靠转译跑 arm64 的包，三维页面会闪退。
            // 不带参数时打出来的包和原来一样，只有 arm64
            ndk {
                abiFilters += listOf("arm64-v8a")
                providers.gradleProperty("extraAbi").orNull?.takeIf { it.isNotBlank() }?.let { abiFilters += it.split(',') }
            }
            // 加 -PminifyDebug 让调试包也走 release 的规则文件（裁剪和优化），用来在真机上检查这一层是否正常；
            // 调试包不改类名，类名混淆只有 assembleRelease 的正式包才能验证
            val minifyForCheck = providers.gradleProperty("minifyDebug").isPresent
            isMinifyEnabled = minifyForCheck
            isShrinkResources = minifyForCheck
            if (minifyForCheck) {
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            // 发行包只保留 arm64：全架构的包超过 Gitee 发行版单文件 100 MB 的上限
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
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

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.coil.compose)
    implementation(libs.sceneview)

    implementation(libs.commonmark)
    implementation(libs.commonmark.tables)
    implementation(libs.commonmark.strikethrough)
    implementation(libs.commonmark.tasklist)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
