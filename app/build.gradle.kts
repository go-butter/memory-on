import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
}

// AI 중계 서버 주소와 토큰은 local.properties에서 읽음 (git에 안 올라감).
// providers.fileContents로 읽어야 configuration cache가 파일이 바뀐 것을 알아챔.
// 이 두 key만 읽음 (다른 key는 BuildConfig에 안 넣음).
val localProps = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText.orNull?.let { load(StringReader(it)) }
}

fun buildConfigString(value: String?): String =
    "\"" + (value ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.memory_on"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.memory_on"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            buildConfigField("String", "RELAY_URL", buildConfigString(localProps.getProperty("RELAY_URL")))
            buildConfigField("String", "RELAY_APP_TOKEN", buildConfigString(localProps.getProperty("RELAY_APP_TOKEN")))
        }
        release {
            // release에는 주소도 토큰도 넣지 않음 (HTTPS 서버가 생기기 전까지 AI 채팅은 꺼져 있음)
            buildConfigField("String", "RELAY_URL", "\"\"")
            buildConfigField("String", "RELAY_APP_TOKEN", "\"\"")
            optimization {
                enable = false
            }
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
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.face.detection)
    implementation(libs.litert)
    implementation(libs.exifinterface)
    // 이미 appcompat/activity를 통해 2.6.2로 들어와 있던 것을 직접 적음 (버전 변경 없음)
    implementation(libs.lifecycle.viewmodel)
    // 보호자 연결: 익명/이메일 로그인과 QR 만들기/읽기
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}