import java.io.File
import java.util.Properties
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val appVersionName = "1.1.0"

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
        versionCode = 2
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

abstract class CheckHardcodedStringsTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val kotlinSrcDir: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resDir: DirectoryProperty

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @TaskAction
    fun run() {
        val srcRoot = kotlinSrcDir.get().asFile
        val resourcesRoot = resDir.get().asFile
        val issues = mutableListOf<String>()

        // --- Check A: Hardcoded user-facing strings in UI / worker / export sources ---
        val skipFiles = setOf("BudgetPreviews.kt", "AppLocaleManager.kt", "UiText.kt")
        val targetFiles = buildList {
            srcRoot.resolve("MainActivity.kt").takeIf { it.isFile }?.let(::add)
            srcRoot.resolve("worker/BudgetAutomationWorker.kt").takeIf { it.isFile }?.let(::add)
            srcRoot.resolve("export/ExportFileHelper.kt").takeIf { it.isFile }?.let(::add)
            srcRoot.resolve("export/PdfReportExporter.kt").takeIf { it.isFile }?.let(::add)
            srcRoot.resolve("ui").walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.name !in skipFiles }
                .sortedBy { it.path }
                .forEach(::add)
        }.distinctBy { it.canonicalPath }

        val uiPatterns = listOf(
            Regex("\\bText\\s*\\(\\s*(?:text\\s*=\\s*)?\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\bAutoSizeSingleLineText\\s*\\(\\s*(?:text\\s*=\\s*)?\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\bBadgeChip\\s*\\(\\s*(?:text\\s*=\\s*)?\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\bcontentDescription\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\b(?:label|placeholder|title|supportingText)\\s*=\\s*\\{\\s*Text\\s*\\(\\s*(?:text\\s*=\\s*)?\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\.(?:setContentTitle|setContentText|bigText)\\s*\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\""),
            Regex("\\b(?:Toast\\.makeText|NotificationChannel|Intent\\.createChooser|createConfirmDeviceCredentialIntent)\\s*\\([^;\\n]*\"((?:[^\"\\\\]|\\\\.)*)\"")
        )
        val interpolationRegex = Regex("""\$\{[^}]+\}|\$[A-Za-z_]\w*""")
        val lettersRegex = Regex("""\p{L}{2,}""")
        val allowedLiterals = setOf("SimpleFIN", "1337", "YYYY-MM-DD")

        var scannedFiles = 0
        for (file in targetFiles) {
            scannedFiles++
            val relPath = file.relativeTo(srcRoot).path.replace('\\', '/')
            file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || line.contains("i18n-ignore")) {
                    return@forEachIndexed
                }
                if (file.name == "PdfReportExporter.kt" &&
                    (line.contains("R.string.") || line.contains("drawText(\"1337\""))
                ) {
                    return@forEachIndexed
                }
                for (rx in uiPatterns) {
                    for (match in rx.findAll(line)) {
                        val literal = match.groupValues[1]
                        if (literal in allowedLiterals || literal.startsWith("http://") || literal.startsWith("https://")) {
                            continue
                        }
                        val stripped = interpolationRegex.replace(literal, "")
                        if (lettersRegex.containsMatchIn(stripped)) {
                            issues.add("[HARDCODED] $relPath:${idx + 1}: \"$literal\"")
                        }
                    }
                }
            }
        }

        // --- Check B: Translation completeness & format placeholder validation ---
        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val baseValuesDir = resourcesRoot.resolve("values")
        val baseFiles = baseValuesDir.listFiles { f ->
            f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml")
        }?.sortedBy { it.name }.orEmpty()
        if (baseFiles.isEmpty()) {
            throw GradleException("Missing base string resources in: ${baseValuesDir.path}")
        }

        val specRegex = Regex("""%\d+\$[sd]""")
        val nonPosRegex = Regex("""(?<!%)%[sd]""")
        val maskedPctRegex = Regex("""%\d+\$[sd]|%%""")
        val unescapedAposRegex = Regex("""(?<!\\)'""")
        val unescapedQuotRegex = Regex("(?<!\\\\)\"")

        fun parseStringsXml(file: File): Pair<LinkedHashMap<String, String>, Set<String>> {
            val doc = dbf.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val values = LinkedHashMap<String, String>()
            val nonTrans = mutableSetOf<String>()
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i) as Element
                val name = elem.getAttribute("name")
                val text = elem.textContent ?: ""
                if (values.containsKey(name)) {
                    issues.add("[DUP_KEY] ${file.parentFile.name}/${file.name}: duplicate key '$name'")
                }
                values[name] = text
                if (elem.getAttribute("translatable") == "false") {
                    nonTrans.add(name)
                }
            }
            return values to nonTrans
        }

        val requiredQualifiers = listOf(
            "af", "ar", "be", "bg", "bn", "ca", "cs", "cy", "da", "de",
            "el", "eo", "es", "et", "fa", "fi", "fr", "ga", "gl", "gu",
            "hi", "hr", "ht", "hu", "in", "is", "it", "iw", "ja", "ka",
            "kn", "ko", "lt", "lv", "mk", "mr", "ms", "mt", "nb", "nl",
            "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sv", "sw", "ta",
            "te", "th", "tl", "b+fil", "tr", "uk", "ur", "vi", "zh-rCN", "zh-rTW"
        )
        val forbiddenDirs = listOf("values-he", "values-b+he", "values-id", "values-b+id", "values-no", "values-zh")
        for (forbidden in forbiddenDirs) {
            if (resourcesRoot.resolve(forbidden).exists()) {
                issues.add("[FORBIDDEN_DIR] $forbidden must not exist (use values-iw, values-in, values-nb, values-zh-rCN/values-zh-rTW)")
            }
        }

        val seenBaseKeys = mutableMapOf<String, String>()
        var totalBaseTrans = 0
        var totalBaseNonTrans = 0
        val parsedBaseFiles = baseFiles.map { baseFile ->
            val (baseAll, baseNonTrans) = parseStringsXml(baseFile)
            for (key in baseAll.keys) {
                val prev = seenBaseKeys.putIfAbsent(key, baseFile.name)
                if (prev != null) {
                    issues.add("[DUP_KEY] values/${baseFile.name}: duplicate key '$key' (already in $prev)")
                }
            }
            val baseTrans = baseAll.filterKeys { it !in baseNonTrans }
            totalBaseTrans += baseTrans.size
            totalBaseNonTrans += baseNonTrans.size
            Triple(baseFile, baseTrans, baseNonTrans)
        }

        var validatedLocales = 0
        for (qual in requiredQualifiers) {
            var localeOk = true
            for ((baseFile, baseTrans, baseNonTrans) in parsedBaseFiles) {
                val file = resourcesRoot.resolve("values-$qual/${baseFile.name}")
                if (!file.isFile) {
                    issues.add("[MISSING_LOCALE] Missing values-$qual/${baseFile.name}")
                    localeOk = false
                    continue
                }
                val (locValues, _) = try {
                    parseStringsXml(file)
                } catch (e: Exception) {
                    issues.add("[XML_ERROR] values-$qual/${baseFile.name}: ${e.message}")
                    localeOk = false
                    continue
                }

                for (key in baseTrans.keys) {
                    if (key !in locValues) {
                        issues.add("[MISSING_KEY] values-$qual/${baseFile.name}: missing '$key'")
                    }
                }
                for (key in locValues.keys) {
                    if (key in baseNonTrans) {
                        issues.add("[NON_TRANSLATABLE_KEY] values-$qual/${baseFile.name}: should omit '$key'")
                    } else if (key !in baseTrans) {
                        issues.add("[EXTRA_KEY] values-$qual/${baseFile.name}: unknown key '$key'")
                    }
                }

                for ((key, baseVal) in baseTrans) {
                    val locVal = locValues[key] ?: continue
                    if (locVal.isBlank()) {
                        issues.add("[BLANK_VALUE] values-$qual/${baseFile.name}: '$key' is blank")
                        continue
                    }
                    val baseSpecs = specRegex.findAll(baseVal).map { it.value }.groupingBy { it }.eachCount()
                    val locSpecs = specRegex.findAll(locVal).map { it.value }.groupingBy { it }.eachCount()
                    if (baseSpecs != locSpecs) {
                        issues.add("[PLACEHOLDER_MISMATCH] values-$qual/${baseFile.name} '$key': expected $baseSpecs got $locSpecs")
                    }
                    if (nonPosRegex.containsMatchIn(locVal)) {
                        issues.add("[NON_POSITIONAL_FORMAT] values-$qual/${baseFile.name} '$key': '$locVal'")
                    }
                    if (baseSpecs.isNotEmpty()) {
                        if (maskedPctRegex.replace(locVal, "").contains('%')) {
                            issues.add("[UNESCAPED_PERCENT] values-$qual/${baseFile.name} '$key': '$locVal'")
                        }
                    } else if (locVal.contains("%%")) {
                        issues.add("[UNUSED_DOUBLE_PERCENT] values-$qual/${baseFile.name} '$key': '$locVal'")
                    }
                    val checkVal = if (locVal.length >= 2 && locVal.startsWith('"') && locVal.endsWith('"')) {
                        locVal.substring(1, locVal.length - 1)
                    } else {
                        locVal
                    }
                    if (unescapedAposRegex.containsMatchIn(checkVal)) {
                        issues.add("[UNESCAPED_APOS] values-$qual/${baseFile.name} '$key': '$locVal'")
                    }
                    if (unescapedQuotRegex.containsMatchIn(checkVal)) {
                        issues.add("[UNESCAPED_QUOT] values-$qual/${baseFile.name} '$key': '$locVal'")
                    }
                }
            }
            if (localeOk) {
                validatedLocales++
            }
        }

        val out = reportFile.get().asFile
        out.parentFile.mkdirs()
        if (issues.isNotEmpty()) {
            val preview = issues.take(100).joinToString("\n")
            val extraNote = if (issues.size > 100) "\n... and ${issues.size - 100} more issues" else ""
            out.writeText("FAILED (${issues.size} issues)\n$preview$extraNote\n", Charsets.UTF_8)
            throw GradleException("checkHardcodedStrings failed with ${issues.size} issue(s):\n$preview$extraNote")
        }
        out.writeText(
            "OK: scanned $scannedFiles Kotlin files, base=$totalBaseTrans translatable + $totalBaseNonTrans non-translatable across ${baseFiles.size} file(s), validated $validatedLocales/${requiredQualifiers.size} locales.\n",
            Charsets.UTF_8
        )
    }
}

abstract class TranslatePendingStringsTask : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:Internal
    abstract val repoRootDir: DirectoryProperty

    @get:Input
    abstract val pythonExecutable: Property<String>

    @get:Input
    abstract val translationMode: Property<String>

    @get:Input
    abstract val offlineFallback: Property<Boolean>

    @TaskAction
    fun run() {
        val rootDir = repoRootDir.get().asFile
        val py = pythonExecutable.get()
        val mode = translationMode.get()
        val offline = offlineFallback.get() && mode == "debug"

        val geminiKey = System.getenv("GEMINI_API_KEY")?.trim().orEmpty()
        val translateKey = System.getenv("GOOGLE_TRANSLATE_API_KEY")?.trim().orEmpty()

        execOperations.exec {
            workingDir = rootDir
            commandLine(py, "tools/i18n/stage_string_changes.py")
        }

        val drainCmd = buildList {
            add(py)
            add("tools/i18n/translate_pending.py")
            add("--mode")
            add(mode)
            if (offline) {
                add("--offline")
            }
        }
        execOperations.exec {
            workingDir = rootDir
            if (geminiKey.isNotEmpty()) {
                environment("GEMINI_API_KEY", geminiKey)
            }
            if (translateKey.isNotEmpty()) {
                environment("GOOGLE_TRANSLATE_API_KEY", translateKey)
            }
            commandLine(drainCmd)
        }
    }
}

val requestedTaskNames = gradle.startParameter.taskNames.map { it.substringAfterLast(':').lowercase() }
val isGradleOffline = gradle.startParameter.isOffline
val forceStrictI18n = providers.gradleProperty("i18n.strict")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)
val isFastCompileOrTestOnly = requestedTaskNames.isNotEmpty() && requestedTaskNames.all { name ->
    name.startsWith("compile") ||
        name.startsWith("ksp") ||
        name.startsWith("test") ||
        name == "classes" ||
        name == "testclasses"
}
val hasReleaseOrLintRequest = requestedTaskNames.any { name ->
    name.contains("release") ||
        name.contains("lint") ||
        name.contains("bundle") ||
        name.contains("checkhardcodedstrings") ||
        name == "check" ||
        name == "build"
}
val hasDebugBuildRequest = requestedTaskNames.any { name ->
    name.contains("debug") && !name.contains("lint")
}
val allowDebugFallback = hasDebugBuildRequest && !hasReleaseOrLintRequest && !forceStrictI18n
val pythonCmd = providers.gradleProperty("i18n.python").orElse("python")

val translatePendingStrings = tasks.register<TranslatePendingStringsTask>("translatePendingStrings") {
    group = "localization"
    description = "Stages base strings*.xml changes and drains pending_translations.json across all 59 ML Kit languages."
    repoRootDir.set(rootProject.layout.projectDirectory)
    pythonExecutable.set(pythonCmd)
    translationMode.set(if (allowDebugFallback) "debug" else "strict")
    offlineFallback.set(allowDebugFallback && isGradleOffline)
    outputs.upToDateWhen { false }
}

val strictPreI18nTasks = setOf(
    "lintDebug",
    "lintAnalyzeDebug",
    "lintRelease",
    "lintAnalyzeRelease",
    "mergeReleaseResources",
    "checkHardcodedStrings"
)
tasks.matching { it.name in strictPreI18nTasks }.configureEach {
    dependsOn(translatePendingStrings)
}
if (!isFastCompileOrTestOnly) {
    tasks.matching { it.name == "mergeDebugResources" }.configureEach {
        dependsOn(translatePendingStrings)
    }
}
val resourceScanningTasks = setOf(
    "parseDebugLocalResources",
    "parseReleaseLocalResources",
    "packageDebugResources",
    "packageReleaseResources",
    "mapDebugSourceSetPaths",
    "mapReleaseSourceSetPaths"
)
tasks.matching { it.name in resourceScanningTasks }.configureEach {
    mustRunAfter(translatePendingStrings)
}

tasks.register<CheckHardcodedStringsTask>("checkHardcodedStrings") {
    group = "verification"
    description = "Checks UI/worker/export Kotlin files for hardcoded strings and validates all 60 translated values-*/strings*.xml folders."
    kotlinSrcDir.set(layout.projectDirectory.dir("src/main/java/com/danielsapps/budget1337"))
    resDir.set(layout.projectDirectory.dir("src/main/res"))
    reportFile.set(layout.buildDirectory.file("reports/i18n/checkHardcodedStrings.txt"))
}
