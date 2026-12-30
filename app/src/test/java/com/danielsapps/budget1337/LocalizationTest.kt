package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.export.SpreadsheetImporter
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {

    private val expectedMlKitCodes = setOf(
        "af", "ar", "be", "bg", "bn", "ca", "cs", "cy", "da", "de",
        "el", "en", "eo", "es", "et", "fa", "fi", "fr", "ga", "gl",
        "gu", "he", "hi", "hr", "ht", "hu", "id", "is", "it", "ja",
        "ka", "kn", "ko", "lt", "lv", "mk", "mr", "ms", "mt", "nl",
        "no", "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sv", "sw",
        "ta", "te", "th", "tl", "tr", "uk", "ur", "vi", "zh"
    )

    private val expectedTranslatedQualifiers = listOf(
        "af", "ar", "be", "bg", "bn", "ca", "cs", "cy", "da", "de",
        "el", "eo", "es", "et", "fa", "fi", "fr", "ga", "gl", "gu",
        "hi", "hr", "ht", "hu", "in", "is", "it", "iw", "ja", "ka",
        "kn", "ko", "lt", "lv", "mk", "mr", "ms", "mt", "nb", "nl",
        "pl", "pt", "ro", "ru", "sk", "sl", "sq", "sv", "sw", "ta",
        "te", "th", "tl", "b+fil", "tr", "uk", "ur", "vi", "zh-rCN", "zh-rTW"
    )

    private fun resolveResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/res from working directory ${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): Pair<LinkedHashMap<String, String>, Set<String>> {
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        val doc = dbf.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val nonTrans = mutableSetOf<String>()
        for (i in 0 until nodes.length) {
            val elem = nodes.item(i) as Element
            val name = elem.getAttribute("name")
            assertFalse("Duplicate key '$name' in ${file.path}", map.containsKey(name))
            map[name] = elem.textContent ?: ""
            if (elem.getAttribute("translatable") == "false") {
                nonTrans.add(name)
            }
        }
        return map to nonTrans
    }

    @Test
    fun all59MlKitLanguagesAreConfiguredAndFormatted() {
        assertEquals(59, AppLocaleManager.ALL_LANGUAGES.size)
        val actualTags = AppLocaleManager.ALL_LANGUAGES.map { it.tag }.toSet()
        assertEquals(expectedMlKitCodes, actualTags)

        for (lang in AppLocaleManager.ALL_LANGUAGES) {
            assertTrue("Blank native name for ${lang.tag}", lang.nativeName.isNotBlank())
            assertTrue("Blank english name for ${lang.tag}", lang.englishName.isNotBlank())
            val display = AppLocaleManager.formatPickerDisplayName(lang, Locale.US)
            assertTrue("Blank display name for ${lang.tag}", display.isNotBlank())
        }

        val spanish = AppLocaleManager.findLanguage("es")
        assertNotNull(spanish)
        assertEquals("Español (Spanish)", AppLocaleManager.formatPickerDisplayName(spanish!!, Locale.US))

        val english = AppLocaleManager.findLanguage("en")
        assertNotNull(english)
        assertEquals("English", AppLocaleManager.formatPickerDisplayName(english!!, Locale.US))
    }

    @Test
    fun tagNormalizationAndRtlDetectionWork() {
        assertEquals("he", AppLocaleManager.normalizeToSupportedTag("iw"))
        assertEquals("id", AppLocaleManager.normalizeToSupportedTag("in"))
        assertEquals("no", AppLocaleManager.normalizeToSupportedTag("nb"))
        assertEquals("no", AppLocaleManager.normalizeToSupportedTag("nn"))
        assertEquals("tl", AppLocaleManager.normalizeToSupportedTag("fil"))
        assertEquals("zh", AppLocaleManager.normalizeToSupportedTag("zh-CN"))
        assertEquals("zh", AppLocaleManager.normalizeToSupportedTag("zh_CN"))
        assertEquals("es", AppLocaleManager.normalizeToSupportedTag("es-MX"))
        assertEquals("system", AppLocaleManager.normalizeToSupportedTag("system"))
        assertEquals("system", AppLocaleManager.normalizeToSupportedTag(""))
        assertEquals("system", AppLocaleManager.normalizeToSupportedTag("   "))

        assertTrue(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("ar")))
        assertTrue(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("fa")))
        assertTrue(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("he")))
        assertTrue(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("iw")))
        assertTrue(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("ur")))

        assertFalse(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("en")))
        assertFalse(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("es")))
        assertFalse(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("ja")))
        assertFalse(AppLocaleManager.isRtlLocale(Locale.forLanguageTag("zh")))
    }

    @Test
    fun localesConfigMatchesAll59MlKitTags() {
        val localesConfigFile = resolveResDir().resolve("xml/locales_config.xml")
        assertTrue("Missing locales_config.xml", localesConfigFile.isFile)
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        val doc = dbf.newDocumentBuilder().parse(localesConfigFile)
        val nodes = doc.getElementsByTagName("locale")
        val tags = mutableSetOf<String>()
        for (i in 0 until nodes.length) {
            val elem = nodes.item(i) as Element
            tags.add(elem.getAttribute("android:name"))
        }
        assertEquals(59, tags.size)
        assertEquals(expectedMlKitCodes, tags)
    }

    @Test
    fun all60TranslatedStringsXmlFilesAreValidAndComplete() {
        val resDir = resolveResDir()
        val forbiddenDirs = listOf("values-he", "values-b+he", "values-id", "values-b+id", "values-no", "values-zh")
        for (dir in forbiddenDirs) {
            assertFalse("Forbidden duplicate directory $dir exists", resDir.resolve(dir).exists())
        }

        val baseFiles = resDir.resolve("values")
            .listFiles { f -> f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("Expected base strings*.xml files", baseFiles.isNotEmpty())

        val seenBaseKeys = mutableMapOf<String, String>()
        var totalBaseTrans = 0
        val parsedBaseFiles = baseFiles.map { baseFile ->
            val (baseAll, baseNonTrans) = parseStringsXml(baseFile)
            for (key in baseAll.keys) {
                val prev = seenBaseKeys.putIfAbsent(key, baseFile.name)
                assertTrue("Duplicate key '$key' across values/$prev and values/${baseFile.name}", prev == null)
            }
            val baseTrans = baseAll.filterKeys { it !in baseNonTrans }
            totalBaseTrans += baseTrans.size
            Triple(baseFile, baseTrans, baseNonTrans)
        }
        assertTrue("Expected translatable base keys", totalBaseTrans > 1000)

        val pendingFile = listOfNotNull(
            resDir.parentFile?.parentFile?.parentFile?.parentFile?.resolve("tools/i18n/pending_translations.json"),
            File("../tools/i18n/pending_translations.json"),
            File("tools/i18n/pending_translations.json")
        ).firstOrNull { it.isFile }
        val hasPendingQueue = pendingFile?.readText(Charsets.UTF_8)?.trim()
            ?.let { it.isNotEmpty() && it != "{}" }
            ?: false

        if (hasPendingQueue) {
            // During intermediate English-only dev passes before :app:translatePendingStrings drains,
            // verify existing locale XML files are well-formed without failing on queued changes.
            for (qual in expectedTranslatedQualifiers) {
                val dir = resDir.resolve("values-$qual")
                if (!dir.isDirectory) continue
                val locFiles = dir.listFiles { f ->
                    f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml")
                }.orEmpty()
                for (locFile in locFiles) {
                    parseStringsXml(locFile)
                }
            }
            return
        }

        val specRegex = Regex("""%\d+\$[sd]""")
        val nonPosRegex = Regex("""(?<!%)%[sd]""")
        val maskedPctRegex = Regex("""%\d+\$[sd]|%%""")
        val unescapedAposRegex = Regex("""(?<!\\)'""")
        val unescapedQuotRegex = Regex("(?<!\\\\)\"")

        val failures = mutableListOf<String>()
        for (qual in expectedTranslatedQualifiers) {
            for ((baseFile, baseTrans, baseNonTrans) in parsedBaseFiles) {
                val file = resDir.resolve("values-$qual/${baseFile.name}")
                if (!file.isFile) {
                    failures.add("Missing values-$qual/${baseFile.name}")
                    continue
                }
                val (locValues, _) = parseStringsXml(file)
                val missing = baseTrans.keys.filter { it !in locValues }
                if (missing.isNotEmpty()) {
                    failures.add("values-$qual/${baseFile.name} missing ${missing.size} keys (first: ${missing.take(5)})")
                }
                val forbiddenPresent = locValues.keys.filter { it in baseNonTrans }
                if (forbiddenPresent.isNotEmpty()) {
                    failures.add("values-$qual/${baseFile.name} contains non-translatable keys: $forbiddenPresent")
                }
                val extra = locValues.keys.filter { it !in baseTrans && it !in baseNonTrans }
                if (extra.isNotEmpty()) {
                    failures.add("values-$qual/${baseFile.name} has extra keys (first: ${extra.take(5)})")
                }
                for ((key, baseVal) in baseTrans) {
                    val locVal = locValues[key] ?: continue
                    if (locVal.isBlank()) {
                        failures.add("values-$qual/${baseFile.name} '$key' is blank")
                        continue
                    }
                    val baseSpecs = specRegex.findAll(baseVal).map { it.value }.groupingBy { it }.eachCount()
                    val locSpecs = specRegex.findAll(locVal).map { it.value }.groupingBy { it }.eachCount()
                    if (baseSpecs != locSpecs) {
                        failures.add("values-$qual/${baseFile.name} '$key' placeholder mismatch: expected $baseSpecs got $locSpecs")
                    }
                    if (nonPosRegex.containsMatchIn(locVal)) {
                        failures.add("values-$qual/${baseFile.name} '$key' has non-positional format specifier: $locVal")
                    }
                    if (baseSpecs.isNotEmpty()) {
                        if (maskedPctRegex.replace(locVal, "").contains('%')) {
                            failures.add("values-$qual/${baseFile.name} '$key' has unescaped '%': $locVal")
                        }
                    } else if (locVal.contains("%%")) {
                        failures.add("values-$qual/${baseFile.name} '$key' has unused '%%': $locVal")
                    }
                    val checkVal = if (locVal.length >= 2 && locVal.startsWith('"') && locVal.endsWith('"')) {
                        locVal.substring(1, locVal.length - 1)
                    } else {
                        locVal
                    }
                    if (unescapedAposRegex.containsMatchIn(checkVal)) {
                        failures.add("values-$qual/${baseFile.name} '$key' has unescaped apostrophe: $locVal")
                    }
                    if (unescapedQuotRegex.containsMatchIn(checkVal)) {
                        failures.add("values-$qual/${baseFile.name} '$key' has unescaped double quote: $locVal")
                    }
                }
            }
        }
        assertTrue(
            "Localization validation failed (${failures.size} issues):\n" + failures.take(40).joinToString("\n"),
            failures.isEmpty()
        )
    }

    @Test
    fun spreadsheetImporterSupportsLocalizedHeadersAndEnglishHeaders() {
        val resDir = resolveResDir()
        val keyToCanonical = listOf(
            "export_col_title" to "title",
            "export_col_amount" to "amount",
            "export_col_date" to "date",
            "export_col_type" to "type",
            "export_col_category" to "category",
            "export_col_frequency" to "frequency",
            "item_kind_bill" to "bill",
            "item_kind_payroll" to "payroll",
            "freq_monthly" to "monthly",
            "export_col_account_name" to "account name",
            "export_col_current_balance" to "current balance",
            "bank_type_checking" to "checking",
            "export_col_debt_name" to "debt name",
            "export_col_debt_type" to "debt type",
            "export_col_apr" to "apr",
            "debt_type_credit_card" to "credit card",
            "export_col_savings_goal" to "savings goal",
            "export_col_target_amount" to "target amount",
            "export_col_saved" to "saved",
            "export_col_target_date" to "target date"
        )

        val testQualifiers = listOf("es", "ja", "ar", "ru")
        for (qual in testQualifiers) {
            val (strings, _) = parseStringsXml(resDir.resolve("values-$qual/strings.xml"))
            val aliasMap = LinkedHashMap<String, String>()
            val langLocale = AppLocaleManager.toAndroidLocale(if (qual == "iw") "he" else qual)
            for ((k, canonical) in keyToCanonical) {
                val locVal = strings.getValue(k)
                    .replace("\\'", "'")
                    .replace("\\\"", "\"")
                    .trim()
                    .lowercase(langLocale)
                if (locVal.isNotEmpty() && locVal != canonical) {
                    aliasMap[locVal] = canonical
                    aliasMap[locVal.lowercase(Locale.ROOT)] = canonical
                }
            }

            fun v(key: String) = strings.getValue(key)
                .replace("\\'", "'")
                .replace("\\\"", "\"")
                .replace(",", " ")

            val itemsCsv = buildString {
                appendLine("${v("export_col_title")},${v("export_col_amount")},${v("export_col_type")},${v("export_col_category")},${v("export_col_frequency")},${v("export_col_date")}")
                appendLine("Rent,1500.00,${v("item_kind_bill")},Housing,${v("freq_monthly")},2026-05-01")
                appendLine("Salary,3200.00,${v("item_kind_payroll")},Work,${v("freq_monthly")},2026-05-15")
            }
            val parsedItems = SpreadsheetImporter.parseSpreadsheet(
                fileName = "items_$qual.csv",
                bytes = itemsCsv.toByteArray(Charsets.UTF_8),
                localizedHeaderAliases = aliasMap
            ).getOrThrow()
            assertEquals("[$qual] items count", 2, parsedItems.items.size)
            assertEquals("[$qual] bill kind", ItemKind.BILL, parsedItems.items[0].kind)
            assertEquals("[$qual] bill freq", RecurrenceFrequency.MONTHLY, parsedItems.items[0].frequency)
            assertEquals("[$qual] payroll kind", ItemKind.PAYROLL, parsedItems.items[1].kind)

            val accountsCsv = buildString {
                appendLine("${v("export_col_account_name")},${v("export_col_type")},${v("export_col_current_balance")}")
                appendLine("Main Bank,${v("bank_type_checking")},4250.50")
            }
            val parsedAccounts = SpreadsheetImporter.parseSpreadsheet(
                fileName = "accounts_$qual.csv",
                bytes = accountsCsv.toByteArray(Charsets.UTF_8),
                localizedHeaderAliases = aliasMap
            ).getOrThrow()
            assertEquals("[$qual] accounts count", 1, parsedAccounts.accounts.size)
            assertEquals("[$qual] checking type", BankAccountType.CHECKING, parsedAccounts.accounts[0].type)
            assertEquals("[$qual] checking balance", 425050L, parsedAccounts.accounts[0].balanceCents)

            val debtsCsv = buildString {
                appendLine("${v("export_col_debt_name")},${v("export_col_debt_type")},${v("export_col_current_balance")},${v("export_col_apr")}")
                appendLine("Visa Rewards,${v("debt_type_credit_card")},1200.00,24.99%")
            }
            val parsedDebts = SpreadsheetImporter.parseSpreadsheet(
                fileName = "debts_$qual.csv",
                bytes = debtsCsv.toByteArray(Charsets.UTF_8),
                localizedHeaderAliases = aliasMap
            ).getOrThrow()
            assertEquals("[$qual] debts count", 1, parsedDebts.debts.size)
            assertEquals("[$qual] credit card type", DebtAccountType.CREDIT_CARD, parsedDebts.debts[0].debtType)
            assertEquals("[$qual] credit card balance", 120000L, parsedDebts.debts[0].currentBalanceCents)

            val goalsCsv = buildString {
                appendLine("${v("export_col_savings_goal")},${v("export_col_target_amount")},${v("export_col_saved")},${v("export_col_target_date")}")
                appendLine("Emergency Fund,10000.00,2500.00,2027-06-01")
            }
            val parsedGoals = SpreadsheetImporter.parseSpreadsheet(
                fileName = "goals_$qual.csv",
                bytes = goalsCsv.toByteArray(Charsets.UTF_8),
                localizedHeaderAliases = aliasMap
            ).getOrThrow()
            assertEquals("[$qual] goals count", 1, parsedGoals.goals.size)
            assertEquals("[$qual] goal target", 1000000L, parsedGoals.goals[0].targetAmountCents)
            assertEquals("[$qual] goal saved", 250000L, parsedGoals.goals[0].savedAmountCents)
        }

        // Verify standard English CSV remains backwards-compatible with empty alias map
        val englishCsv = """
            Title,Amount,Type,Frequency,Date
            Internet,75.00,Bill,Monthly,2026-05-10
        """.trimIndent()
        val parsedEn = SpreadsheetImporter.parseSpreadsheet(
            fileName = "english.csv",
            bytes = englishCsv.toByteArray(Charsets.UTF_8)
        ).getOrThrow()
        assertEquals(1, parsedEn.items.size)
        assertEquals(7500L, parsedEn.items[0].amountCents)
    }
}
