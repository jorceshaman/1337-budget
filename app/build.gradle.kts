import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val appVersionName = "1.0.0"

val localPropertiesText = providers.fileContents(
    rootProject.layout.projectDirectory.file("local.properties")
).asText.orNull
val localProperties = Properties().apply {
    localPropertiesText?.let { load(it.reader()) }
}

val keystorePropertiesPath = providers.environmentVariable("KEYSTORE_PROPERTIES_FILE").orNull
    ?: localProperties.getProperty("KEYSTORE_PROPERTIES_FILE")
val keystorePropertiesFile = keystorePropertiesPath
    ?.takeIf { it.isNotBlank() }
    ?.let { rootProject.layout.projectDirectory.file(it).asFile }
val keystorePropertiesText = keystorePropertiesFile?.let { file ->
    providers.fileContents(rootProject.layout.projectDirectory.file(file.absolutePath)).asText.orNull
}
val keystoreProperties = Properties().apply {
    keystorePropertiesText?.let { load(it.reader()) }
}

android {
    namespace = "com.danielsapps.budget1337"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.danielsapps.budget1337"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = appVersionName
    }

    val rawReleaseStorePath = providers.environmentVariable("KEYSTORE_PATH").orNull
        ?: keystoreProperties.getProperty("storeFile")
    val resolvedReleaseStoreFile = rawReleaseStorePath
        ?.takeIf { it.isNotBlank() }
        ?.let { path ->
            val candidate = File(path)
            if (candidate.isAbsolute) {
                candidate
            } else {
                keystorePropertiesFile?.parentFile?.resolve(path) ?: rootProject.file(path)
            }
        }
    val releaseStorePassword = providers.environmentVariable("STORE_PASSWORD").orNull
        ?: keystoreProperties.getProperty("storePassword")
    val releaseKeyAlias = providers.environmentVariable("KEY_ALIAS").orNull
        ?: keystoreProperties.getProperty("keyAlias")
    val releaseKeyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
        ?: keystoreProperties.getProperty("keyPassword")
    val hasReleaseSigning = resolvedReleaseStoreFile != null &&
        resolvedReleaseStoreFile.isFile &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = resolvedReleaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

androidComponents {
    beforeVariants { variantBuilder ->
        variantBuilder.androidTest.enable = false
        if (variantBuilder.buildType == "release") {
            variantBuilder.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
        }
    }
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set("1337-Budget-v$appVersionName.apk")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.sqlite.bundled)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
