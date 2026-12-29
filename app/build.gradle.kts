import com.android.build.api.dsl.ApplicationExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.io.FileInputStream
import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.kotlin.compose)
}

configure<ApplicationExtension> {
    namespace = "app.themelab.launcher"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "app.themelab.launcher"
        minSdk = 31
        targetSdk = 36
        // Minutes since 2026 began: a newer build always installs over an older one, whether GitHub or your computer made it.
        versionCode = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()
        versionName = "0.4.1"
    }

    // Every build is signed with the same key, so any ThemeLab APK installs over any other.
    // A keystore.properties file, if there is one, takes over.
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val releaseSigning = signingConfigs.create("themelab") {
        if (keystorePropertiesFile.exists()) {
            val keystoreProperties = Properties()
            FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
            storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
            storePassword = keystoreProperties.getProperty("storePassword")
        } else {
            // Not under build/, which "gradle clean" would delete between writing the key and using it.
            val key = rootProject.file(".gradle/themelab.p12")
            key.parentFile.mkdirs()
            key.writeBytes(Base64.getMimeDecoder().decode(rootProject.file("ci/themelab.p12.b64").readText()))
            keyAlias = "themelab"
            keyPassword = "themelab"
            storeFile = key
            storePassword = "themelab"
        }
    }

    buildTypes {
        debug {
            signingConfig = releaseSigning
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = releaseSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    lint {
        // Wrong API levels and missing permission checks stop the build; matters of taste do not.
        textReport = true
        checkDependencies = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "UseKtx", "OldTargetApi")
    }

    testOptions {
        unitTests {
            // The UI tests run the real screens on the JVM (Robolectric), so they need the merged manifest and resources.
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "1536m"
                it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
                it.testLogging {
                    events("failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        languageVersion = KotlinVersion.KOTLIN_2_3
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(libs.core.ktx)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // Lets an APK installed by hand use src/main/baseline-prof.txt.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
