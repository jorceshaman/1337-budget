package com.danielsapps.budget1337.export

import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.Formatters
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Zero-dependency parser for external spreadsheets (.xlsx OOXML workbooks, .csv, .tsv)
 * created in Excel, Google Sheets, Numbers, LibreOffice, or bank/budget tools.
 */
object SpreadsheetImporter {

    private data class RawSheet(
        val name: String,
        val rows: List<List<String>>
    )

    private enum class TableDomain {
        BUDGET_ITEMS,
        DEBTS,
        PROMOS,
        ACCOUNTS,
        GOALS,
        SKIP
    }

    private val DIGITS_REGEX = Regex("\\d+")
    private val CD_WORD_REGEX = Regex("\\bcd\\b")
    private val MMA_WORD_REGEX = Regex("\\bmma\\b")

    private val SKIP_TITLE_PREFIXES = listOf(
        "total", "totals", "subtotal", "grand total", "leftover",
        "net cashflow", "gross paycheck", "before 1st check",
        "metric", "1337 budgeting", "summary"
    )

    private val HEADER_KEYWORDS = setOf(
        "name", "title", "item", "bill", "description", "payee", "merchant",
        "amount", "cost", "price", "payment", "income", "expense", "debit", "credit",
        "balance", "current balance", "original balance", "apr", "apr %", "interest rate",
        "date", "due date", "due day", "target date", "type", "kind", "category",
        "account", "checking & savings accounts", "debt", "debt name", "card", "loan",
        "goal", "savings goal", "target amount", "saved", "frequency", "schedule",
        "promo", "promo name", "financing months", "bill / debt", "entry / bill / goal"
    )

    private val ITEM_HEADER_EXACT = setOf(
        "title", "name", "item", "bill", "description", "payee", "merchant", "cost", "price", "payment"
    )

    private val RETIREMENT_KEYWORDS = listOf(
        "401k", "401(k)", "403b", "403(b)", "457", "roth", "ira", "retirement", "pension", "tsp", "sep "
    )
    private val HSA_KEYWORDS = listOf("hsa", "fsa", "health savings", "medical savings")
    private val INVESTMENT_KEYWORDS = listOf(
        "invest", "broker", "taxable", "529", "custodial", "utma", "ugma", "crypto",
        "stock", "portfolio", "vanguard", "fidelity", "schwab", "robinhood", "betterment", "wealthfront"
    )
    private val SAVINGS_KEYWORDS = listOf("saving", "hysa", "reserve", "vault")
    private val CASH_KEYWORDS = listOf("cash", "wallet", "paypal", "venmo", "apple cash", "prepaid")
    private val LOAN_KEYWORDS = listOf("loan", "auto", "car ", "student", "personal", "affirm", "klarna", "bnpl", "installment")

    private val DATE_FORMATTERS: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M-d-yyyy", Locale.US),
        DateTimeFormatter.ofPattern("M/d/yy", Locale.US),
        DateTimeFormatter.ofPattern("yyyy/M/d", Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d, yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMM d yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("d MMM yyyy").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("MMMM d, yyyy").toFormatter(Locale.US)
    )

    fun parseSpreadsheet(
        fileName: String,
        bytes: ByteArray,
        existingItems: List<BudgetItemEntity> = emptyList(),
        existingDebts: List<DebtEntity> = emptyList(),
        existingPromos: List<DebtPromoEntity> = emptyList(),
        existingAccounts: List<BankAccountEntity> = emptyList(),
        existingGoals: List<SavingsGoalEntity> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): Result<ImportReviewDraft> = runCatching {
        require(bytes.isNotEmpty()) { "Selected file is empty." }

        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte()

        val sheets = if (isZip || fileName.endsWith(".xlsx", ignoreCase = true)) {
            parseXlsxSheets(bytes)
        } else {
            val text = decodeTextBytes(bytes)
            parseDelimitedSheets(fileName.ifBlank { "Sheet" }, text)
        }

        require(sheets.isNotEmpty()) { "No readable sheets or rows found in file." }

        val existingItemMap = existingItems.associateBy { normalizeName(it.title) }
        val existingDebtMap = existingDebts.associateBy { normalizeName(it.name) }
        val existingDebtIdToName = existingDebts.associate { it.id to normalizeName(it.name) }
        val existingPromoMap = existingPromos.associateBy {
            "${existingDebtIdToName[it.debtId].orEmpty()}|${normalizeName(it.name)}"
        }
        val existingAccountMap = existingAccounts.associateBy { normalizeName(it.name) }
        val existingGoalMap = existingGoals.associateBy { normalizeName(it.name) }

        val itemDrafts = mutableListOf<ImportBudgetItemDraft>()
        val debtDrafts = mutableListOf<ImportDebtDraft>()
        val promoDrafts = mutableListOf<ImportPromoDraft>()
        val accountDrafts = mutableListOf<ImportAccountDraft>()
        val goalDrafts = mutableListOf<ImportGoalDraft>()

        val seenItemKeys = mutableSetOf<String>()
        val seenDebtNames = mutableSetOf<String>()
        val seenPromoKeys = mutableSetOf<String>()
        val seenAccountNames = mutableSetOf<String>()
        val seenGoalNames = mutableSetOf<String>()

        var keySeq = 1
        fun nextKey(prefix: String): String = "${prefix}_${keySeq++}"

        for (sheet in sheets) {
            val lowerSheetName = sheet.name.lowercase(Locale.US)
            if (lowerSheetName == "summary" || lowerSheetName.contains("paycheck plan")) {
                continue
            }

            val blocks = splitSheetIntoTableBlocks(sheet.rows)
            for (block in blocks) {
                val (sectionHint, headerIdx) = findHeaderRow(block)
                if (headerIdx == -1 || headerIdx >= block.lastIndex) continue
                val headers = block[headerIdx].map { it.trim().lowercase(Locale.US) }
                val domain = classifyTableDomain(sheet.name, sectionHint, headers)
                if (domain == TableDomain.SKIP) continue

                val dataRows = block.drop(headerIdx + 1)
                when (domain) {
                    TableDomain.ACCOUNTS -> {
                        val nameCol = findCol(headers, "checking & savings accounts", "accounts", "account", "account name", "bank", "name", "title")
                        val typeCol = findCol(headers, "type", "account type", "kind")
                        val balCol = findCol(headers, "current balance", "balance", "amount")
                        val availCol = findCol(headers, "available balance", "available")
                        val notesCol = findCol(headers, "notes", "note", "memo")
                        if (nameCol == -1 || balCol == -1) continue

                        for (row in dataRows) {
                            val name = row.cell(nameCol)
                            if (name.isBlank() || shouldSkipRowLabel(name)) continue
                            val bal = parseMoneyCents(row.cell(balCol)) ?: continue
                            val norm = normalizeName(name)
                            if (!seenAccountNames.add(norm)) continue
                            val type = inferBankAccountType(row.cell(typeCol), name)
                            val avail = parseMoneyCents(row.cell(availCol))
                            val existing = existingAccountMap[norm]
                            accountDrafts.add(
                                ImportAccountDraft(
                                    key = nextKey("acct"),
                                    selected = existing == null,
                                    name = name,
                                    type = type,
                                    balanceCents = bal,
                                    availableBalanceCents = avail,
                                    notes = row.cell(notesCol),
                                    conflictExistingId = existing?.id,
                                    conflictExistingName = existing?.name
                                )
                            )
                        }
                    }

                    TableDomain.GOALS -> {
                        val nameCol = findCol(headers, "savings goal", "goal", "goal name", "name", "title")
                        val targetCol = findCol(headers, "target amount", "target", "goal amount", "amount")
                        val savedCol = findCol(headers, "saved", "saved amount", "current", "current saved")
                        val dateCol = findCol(headers, "target date", "date", "due date", "deadline")
                        val linkedCol = findCol(headers, "linked savings account", "linked account", "account")
                        val notesCol = findCol(headers, "notes", "note")
                        if (nameCol == -1 || targetCol == -1) continue

                        for (row in dataRows) {
                            val name = row.cell(nameCol)
                            if (name.isBlank() || shouldSkipRowLabel(name)) continue
                            val target = parseMoneyCents(row.cell(targetCol))?.let { kotlin.math.abs(it) } ?: continue
                            if (target <= 0L) continue
                            val norm = normalizeName(name)
                            if (!seenGoalNames.add(norm)) continue
                            val saved = parseMoneyCents(row.cell(savedCol))?.coerceAtLeast(0L) ?: 0L
                            val targetDate = parseDate(row.cell(dateCol)) ?: today.plusMonths(6)
                            val existing = existingGoalMap[norm]
                            goalDrafts.add(
                                ImportGoalDraft(
                                    key = nextKey("goal"),
                                    selected = existing == null,
                                    name = name,
                                    targetAmountCents = target,
                                    savedAmountCents = saved,
                                    targetDateEpochDay = targetDate.toEpochDay(),
                                    linkedAccountName = row.cell(linkedCol),
                                    notes = row.cell(notesCol),
                                    conflictExistingId = existing?.id,
                                    conflictExistingName = existing?.name
                                )
                            )
                        }
                    }

                    TableDomain.PROMOS -> {
                        val cardCol = findCol(headers, "card", "parent debt", "debt", "debt name", "account")
                        val nameCol = findCol(headers, "promo", "promo name", "sub-debt", "financing", "description", "name", "title")
                        val balCol = findCol(headers, "current balance", "promo balance", "balance", "remaining", "amount")
                        val origCol = findCol(headers, "original balance", "original", "purchase amount")
                        val aprCol = findCol(headers, "promo apr", "apr", "rate")
                        val termCol = findCol(headers, "financing months", "term", "months", "promo months", "length")
                        val startCol = findCol(headers, "start date", "purchase date", "start")
                        val endCol = findCol(headers, "promo end", "end date", "expires", "expiration", "deadline", "payoff date")
                        val notesCol = findCol(headers, "notes", "note")
                        if (nameCol == -1 || balCol == -1) continue

                        for (row in dataRows) {
                            val promoName = row.cell(nameCol)
                            if (promoName.isBlank() || shouldSkipRowLabel(promoName)) continue
                            val bal = parseMoneyCents(row.cell(balCol))?.let { kotlin.math.abs(it) } ?: continue
                            if (bal <= 0L) continue
                            val parentName = row.cell(cardCol).ifBlank { existingDebts.firstOrNull()?.name ?: "Credit Card" }
                            val promoKey = "${normalizeName(parentName)}|${normalizeName(promoName)}"
                            if (!seenPromoKeys.add(promoKey)) continue
                            val orig = parseMoneyCents(row.cell(origCol))?.let { kotlin.math.abs(it) }?.coerceAtLeast(bal) ?: bal
                            val apr = parsePercentBps(row.cell(aprCol)) ?: 0
                            val startDate = parseDate(row.cell(startCol)) ?: today
                            val parsedEnd = parseDate(row.cell(endCol))
                            val months = parseInteger(row.cell(termCol))?.coerceIn(1, 120)
                                ?: if (parsedEnd != null && parsedEnd.isAfter(startDate)) {
                                    java.time.temporal.ChronoUnit.MONTHS.between(startDate, parsedEnd).toInt().coerceAtLeast(1)
                                } else {
                                    12
                                }
                            val endDate = parsedEnd ?: startDate.plusMonths(months.toLong())
                            val existing = existingPromoMap[promoKey]
                            promoDrafts.add(
                                ImportPromoDraft(
                                    key = nextKey("promo"),
                                    selected = existing == null,
                                    parentDebtName = parentName,
                                    name = promoName,
                                    currentBalanceCents = bal,
                                    originalBalanceCents = orig,
                                    promoAprBasisPoints = apr,
                                    financingMonths = months,
                                    startDateEpochDay = startDate.toEpochDay(),
                                    promoEndDateEpochDay = endDate.toEpochDay(),
                                    autoBudgetMonthly = true,
                                    notes = row.cell(notesCol),
                                    conflictExistingId = existing?.id,
                                    conflictExistingName = existing?.name
                                )
                            )
                        }
                    }

                    TableDomain.DEBTS -> {
                        val nameCol = findCol(headers, "debt name", "debt", "card", "card name", "loan", "lender", "name", "title")
                        val typeCol = findCol(headers, "debt type", "type", "account type", "kind")
                        val balCol = findCol(headers, "current balance", "balance", "amount owed", "owed", "principal", "amount")
                        val origCol = findCol(headers, "original balance", "original", "starting balance", "credit limit")
                        val availCreditCol = findCol(headers, "available credit", "available")
                        val aprCol = findCol(headers, "apr", "apr %", "interest rate", "rate")
                        val minCol = findCol(headers, "minimum payment", "min payment", "min pay", "minimum")
                        val dueCol = findCol(headers, "due day", "due date", "day")
                        val autoCol = findCol(headers, "auto monthly interest", "auto interest")
                        val intDayCol = findCol(headers, "interest day")
                        val promoMonthsCol = findCol(headers, "promo months", "0% months", "financing months", "special financing")
                        val promoBalCol = findCol(headers, "promo balance", "0% balance")
                        val notesCol = findCol(headers, "notes", "note")
                        if (nameCol == -1 || balCol == -1) continue

                        for (row in dataRows) {
                            val name = row.cell(nameCol)
                            if (name.isBlank() || shouldSkipRowLabel(name)) continue
                            val bal = parseMoneyCents(row.cell(balCol))?.let { kotlin.math.abs(it) } ?: continue
                            val norm = normalizeName(name)
                            if (!seenDebtNames.add(norm)) continue
                            val debtType = inferDebtAccountType(row.cell(typeCol), name)
                            val orig = if (debtType == DebtAccountType.CREDIT_CARD) {
                                0L
                            } else {
                                parseMoneyCents(row.cell(origCol))?.let { kotlin.math.abs(it) }?.coerceAtLeast(bal) ?: bal
                            }
                            val availCredit = parseMoneyCents(row.cell(availCreditCol))?.let { kotlin.math.abs(it) }
                            val apr = parsePercentBps(row.cell(aprCol)) ?: 0
                            val minPay = parseMoneyCents(row.cell(minCol))?.let { kotlin.math.abs(it) } ?: 0L
                            val dueDay = parseDayOfMonth(row.cell(dueCol)) ?: 1
                            val autoIntText = row.cell(autoCol).lowercase(Locale.US)
                            val autoInt = autoIntText == "yes" || autoIntText == "enabled" || autoIntText == "true"
                            val intDay = parseDayOfMonth(row.cell(intDayCol))?.coerceIn(1, 28) ?: 1
                            val existing = existingDebtMap[norm]

                            debtDrafts.add(
                                ImportDebtDraft(
                                    key = nextKey("debt"),
                                    selected = existing == null,
                                    name = name,
                                    debtType = debtType,
                                    currentBalanceCents = bal,
                                    originalBalanceCents = orig,
                                    availableCreditCents = availCredit,
                                    aprBasisPoints = apr,
                                    minimumPaymentCents = minPay,
                                    dueDayOfMonth = dueDay,
                                    autoIncrementMonthlyInterest = autoInt,
                                    interestDayOfMonth = intDay,
                                    notes = row.cell(notesCol),
                                    conflictExistingId = existing?.id,
                                    conflictExistingName = existing?.name
                                )
                            )

                            val inlinePromoMonths = parseInteger(row.cell(promoMonthsCol))
                            if (inlinePromoMonths != null && inlinePromoMonths > 0) {
                                val pBal = parseMoneyCents(row.cell(promoBalCol))?.let { kotlin.math.abs(it) } ?: bal
                                if (pBal > 0L) {
                                    val promoName = "$inlinePromoMonths-Mo 0% Promo"
                                    val pKey = "$norm|${normalizeName(promoName)}"
                                    if (seenPromoKeys.add(pKey)) {
                                        val existingPromo = existingPromoMap[pKey]
                                        promoDrafts.add(
                                            ImportPromoDraft(
                                                key = nextKey("promo"),
                                                selected = existingPromo == null,
                                                parentDebtName = name,
                                                name = promoName,
                                                currentBalanceCents = pBal,
                                                originalBalanceCents = pBal,
                                                promoAprBasisPoints = 0,
                                                financingMonths = inlinePromoMonths.coerceIn(1, 120),
                                                startDateEpochDay = today.toEpochDay(),
                                                promoEndDateEpochDay = today.plusMonths(inlinePromoMonths.toLong()).toEpochDay(),
                                                autoBudgetMonthly = true,
                                                conflictExistingId = existingPromo?.id,
                                                conflictExistingName = existingPromo?.name
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    TableDomain.BUDGET_ITEMS -> {
                        val titleCol = findCol(headers, "title", "name", "item", "bill", "description", "payee", "merchant", "expense", "entry")
                        val amountCol = findCol(headers, "amount", "cost", "price", "payment", "budget", "budgeted", "value", "total")
                        val incomeCol = findCol(headers, "income", "credit", "deposit", "paycheck", "inflow")
                        val expenseCol = findCol(headers, "bill / debt", "bill/debt", "expense", "debit", "withdrawal", "outflow")
                        val typeCol = findCol(headers, "type", "kind", "flow")
                        val catCol = findCol(headers, "category", "group", "tag")
                        val freqCol = findCol(headers, "frequency", "recurrence", "cadence", "period")
                        val schedCol = findCol(headers, "schedule", "rule")
                        val dateCol = findCol(headers, "date", "due date", "start date", "day", "due day", "due")
                        val debtCol = findCol(headers, "linked debt", "debt")
                        val acctCol = findCol(headers, "linked account", "account")
                        val notesCol = findCol(headers, "notes", "note", "memo")

                        if (titleCol == -1 || (amountCol == -1 && incomeCol == -1 && expenseCol == -1)) continue

                        for (row in dataRows) {
                            val title = row.cell(titleCol)
                            if (title.isBlank() || shouldSkipRowLabel(title)) continue

                            var signedAmount: Long? = null
                            var inferredIncome: Boolean? = null

                            if (incomeCol != -1 || expenseCol != -1) {
                                val inc = parseMoneyCents(row.cell(incomeCol))
                                val exp = parseMoneyCents(row.cell(expenseCol))
                                when {
                                    inc != null && inc != 0L -> {
                                        signedAmount = kotlin.math.abs(inc)
                                        inferredIncome = true
                                    }
                                    exp != null && exp != 0L -> {
                                        signedAmount = -kotlin.math.abs(exp)
                                        inferredIncome = false
                                    }
                                }
                            }
                            if (signedAmount == null && amountCol != -1) {
                                signedAmount = parseMoneyCents(row.cell(amountCol))
                            }
                            val rawCents = signedAmount ?: continue
                            val absCents = kotlin.math.abs(rawCents)
                            if (absCents == 0L) continue

                            val typeRaw = row.cell(typeCol)
                            val linkedDebtName = row.cell(debtCol)
                            val kind = inferItemKind(
                                typeRaw = typeRaw,
                                title = title,
                                category = row.cell(catCol),
                                linkedDebtName = linkedDebtName,
                                inferredIncome = inferredIncome,
                                rawSignedCents = rawCents,
                                hasExplicitSign = amountCol != -1 && (row.cell(amountCol).contains("-") || row.cell(amountCol).contains("("))
                            )

                            val dateStr = row.cell(dateCol)
                            val parsedDate = parseDate(dateStr)
                            val parsedDay = parsedDate?.dayOfMonth ?: parseDayOfMonth(dateStr) ?: today.dayOfMonth
                            val (freq, interval) = inferRecurrence(
                                freqRaw = row.cell(freqCol),
                                schedRaw = row.cell(schedCol),
                                hasFullDateOnly = freqCol == -1 && schedCol == -1 && parsedDate != null && !lowerSheetName.contains("rule") && !lowerSheetName.contains("budget")
                            )

                            val startDate = parsedDate ?: today.withDayOfMonth(parsedDay.coerceAtMost(today.lengthOfMonth()))
                            val dedupeKey = "${normalizeName(title)}|${kind.name}"
                            if (!seenItemKeys.add(dedupeKey)) continue

                            val existing = existingItemMap[normalizeName(title)]
                            itemDrafts.add(
                                ImportBudgetItemDraft(
                                    key = nextKey("item"),
                                    selected = existing == null,
                                    title = title,
                                    amountCents = absCents,
                                    kind = kind,
                                    category = row.cell(catCol),
                                    notes = row.cell(notesCol),
                                    frequency = freq,
                                    interval = interval,
                                    scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
                                    dayOfMonth = parsedDay.coerceIn(1, 31),
                                    dayOfWeek = startDate.dayOfWeek.value,
                                    monthOfYear = startDate.monthValue,
                                    startDateEpochDay = startDate.toEpochDay(),
                                    linkedDebtName = linkedDebtName,
                                    linkedAccountName = row.cell(acctCol),
                                    conflictExistingId = existing?.id,
                                    conflictExistingName = existing?.title
                                )
                            )
                        }
                    }

                    TableDomain.SKIP -> Unit
                }
            }
        }

        val total = itemDrafts.size + debtDrafts.size + promoDrafts.size + accountDrafts.size + goalDrafts.size
        val summary = "${Formatters.pluralize(sheets.size, "sheet")} scanned • ${Formatters.pluralize(total, "entry", "entries")} found"

        ImportReviewDraft(
            sourceLabel = fileName.ifBlank { "Spreadsheet" },
            sourceType = ImportSourceType.SPREADSHEET,
            summaryNote = summary,
            items = itemDrafts,
            debts = debtDrafts,
            promos = promoDrafts,
            accounts = accountDrafts,
            goals = goalDrafts
        )
    }

    // --- XLSX (OOXML) Reader ---

    private fun parseXlsxSheets(bytes: ByteArray): List<RawSheet> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name.removePrefix("/")] = zis.readBytes()
                }
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val styleInfo = entries["xl/styles.xml"]?.let(::parseStyleFormats) ?: StyleFormats()
        val relMap = entries["xl/_rels/workbook.xml.rels"]?.let(::parseRelationships).orEmpty()
        val workbookSheets = entries["xl/workbook.xml"]?.let { parseWorkbookSheetSpecs(it, relMap) }
            ?: entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
                .mapIndexed { idx, path -> "Sheet ${idx + 1}" to path }

        return workbookSheets.mapNotNull { (name, targetPath) ->
            val normalizedPath = when {
                targetPath.startsWith("xl/") -> targetPath
                targetPath.startsWith("/") -> targetPath.removePrefix("/")
                else -> "xl/$targetPath"
            }
            val xmlBytes = entries[normalizedPath] ?: return@mapNotNull null
            val rows = parseWorksheetXml(xmlBytes, sharedStrings, styleInfo)
            if (rows.isEmpty()) null else RawSheet(name = name, rows = rows)
        }
    }

    private data class StyleFormats(
        val dateStyleIndices: Set<Int> = emptySet(),
        val percentStyleIndices: Set<Int> = emptySet()
    )

    private fun parseStyleFormats(xmlBytes: ByteArray): StyleFormats {
        val doc = parseXml(xmlBytes)
        val customFmtCodes = mutableMapOf<Int, String>()
        val numFmts = doc.getElementsByTagName("numFmt")
        for (i in 0 until numFmts.length) {
            val el = numFmts.item(i) as? Element ?: continue
            val id = el.getAttribute("numFmtId").toIntOrNull() ?: continue
            customFmtCodes[id] = el.getAttribute("formatCode")
        }

        val dateStyles = mutableSetOf<Int>()
        val percentStyles = mutableSetOf<Int>()
        val cellXfsNodes = doc.getElementsByTagName("cellXfs")
        if (cellXfsNodes.length > 0) {
            val cellXfs = cellXfsNodes.item(0) as Element
            val xfs = cellXfs.getElementsByTagName("xf")
            for (i in 0 until xfs.length) {
                val xf = xfs.item(i) as? Element ?: continue
                val fmtId = xf.getAttribute("numFmtId").toIntOrNull() ?: continue
                val code = customFmtCodes[fmtId]?.lowercase(Locale.US) ?: ""
                val isBuiltInDate = fmtId in 14..22 || fmtId in 45..47
                val isBuiltInPercent = fmtId == 9 || fmtId == 10
                val isCustomPercent = code.contains("%")
                val isCustomDate = !isCustomPercent &&
                    !code.contains("$") &&
                    (code.contains("yy") || (code.contains("mm") && code.contains("dd")))
                if (isBuiltInDate || isCustomDate) dateStyles.add(i)
                if (isBuiltInPercent || isCustomPercent) percentStyles.add(i)
            }
        }
        return StyleFormats(dateStyleIndices = dateStyles, percentStyleIndices = percentStyles)
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val doc = parseXml(xmlBytes)
        val result = mutableListOf<String>()
        val sis = doc.getElementsByTagName("si")
        for (i in 0 until sis.length) {
            val si = sis.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent ?: "")
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun parseRelationships(xmlBytes: ByteArray): Map<String, String> {
        val doc = parseXml(xmlBytes)
        val map = mutableMapOf<String, String>()
        val nodes = doc.getElementsByTagName("Relationship")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val id = el.getAttribute("Id")
            val target = el.getAttribute("Target")
            if (id.isNotBlank() && target.isNotBlank()) {
                map[id] = target
            }
        }
        return map
    }

    private fun parseWorkbookSheetSpecs(
        xmlBytes: ByteArray,
        relMap: Map<String, String>
    ): List<Pair<String, String>> {
        val doc = parseXml(xmlBytes)
        val result = mutableListOf<Pair<String, String>>()
        val sheets = doc.getElementsByTagName("sheet")
        for (i in 0 until sheets.length) {
            val el = sheets.item(i) as? Element ?: continue
            val name = el.getAttribute("name").ifBlank { "Sheet ${i + 1}" }
            val rId = el.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                .ifBlank { el.getAttribute("r:id") }
            val target = relMap[rId] ?: "worksheets/sheet${i + 1}.xml"
            result.add(name to target)
        }
        return result
    }

    private fun parseWorksheetXml(
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        styleInfo: StyleFormats
    ): List<List<String>> {
        val doc = parseXml(xmlBytes)
        val rows = mutableListOf<List<String>>()
        val rowNodes = doc.getElementsByTagName("row")
        for (r in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(r) as? Element ?: continue
            val cellNodes = rowEl.getElementsByTagName("c")
            if (cellNodes.length == 0) {
                rows.add(emptyList())
                continue
            }
            val rowCells = mutableListOf<String>()
            for (c in 0 until cellNodes.length) {
                val cellEl = cellNodes.item(c) as? Element ?: continue
                val ref = cellEl.getAttribute("r")
                val colIndex = columnIndexFromCellRef(ref) ?: rowCells.size
                while (rowCells.size < colIndex) {
                    rowCells.add("")
                }

                val type = cellEl.getAttribute("t")
                val styleIdx = cellEl.getAttribute("s").toIntOrNull()
                val textValue = when (type) {
                    "s" -> {
                        val idx = firstValueText(cellEl)?.trim()?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val tNodes = cellEl.getElementsByTagName("t")
                        buildString {
                            for (k in 0 until tNodes.length) {
                                append(tNodes.item(k).textContent ?: "")
                            }
                        }
                    }
                    "str", "b" -> firstValueText(cellEl).orEmpty()
                    else -> {
                        val raw = firstValueText(cellEl)?.trim().orEmpty()
                        if (raw.isEmpty()) {
                            ""
                        } else if (styleIdx != null && styleIdx in styleInfo.dateStyleIndices) {
                            val serial = raw.toDoubleOrNull()
                            if (serial != null && serial >= 1.0 && serial < 200_000.0) {
                                excelSerialToLocalDate(serial).toString()
                            } else {
                                raw
                            }
                        } else if (styleIdx != null && styleIdx in styleInfo.percentStyleIndices) {
                            val num = raw.toDoubleOrNull()
                            if (num != null) {
                                String.format(Locale.US, "%.2f%%", num * 100.0)
                            } else {
                                raw
                            }
                        } else {
                            raw
                        }
                    }
                }
                rowCells.add(textValue.trim())
            }
            rows.add(rowCells)
        }
        return rows
    }

    private fun parseXml(bytes: ByteArray) =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun firstValueText(parent: Element): String? {
        val list = parent.getElementsByTagName("v")
        return if (list.length > 0) list.item(0).textContent else null
    }

    private fun columnIndexFromCellRef(ref: String): Int? {
        if (ref.isBlank()) return null
        var col = 0
        var seenLetter = false
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
                seenLetter = true
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
                seenLetter = true
            } else {
                break
            }
        }
        return if (seenLetter) col - 1 else null
    }

    private fun excelSerialToLocalDate(serial: Double): LocalDate {
        // Excel epoch starts 1899-12-30 accounting for the 1900 leap year bug
        val days = serial.toLong()
        return LocalDate.of(1899, 12, 30).plusDays(days)
    }

    // --- CSV / TSV Reader ---

    private fun decodeTextBytes(bytes: ByteArray): String {
        val text = bytes.toString(Charsets.UTF_8)
        return text.removePrefix("\uFEFF")
    }

    private fun parseDelimitedSheets(name: String, content: String): List<RawSheet> {
        val delimiter = detectDelimiter(content)
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < content.length && content[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == delimiter -> {
                    currentRow.add(field.toString().trim())
                    field.setLength(0)
                }
                ch == '\r' -> {
                    currentRow.add(field.toString().trim())
                    field.setLength(0)
                    rows.add(currentRow.toList())
                    currentRow.clear()
                    if (i + 1 < content.length && content[i + 1] == '\n') i++
                }
                ch == '\n' -> {
                    currentRow.add(field.toString().trim())
                    field.setLength(0)
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString().trim())
            rows.add(currentRow.toList())
        }
        return if (rows.isEmpty()) emptyList() else listOf(RawSheet(name = name, rows = rows))
    }

    private fun detectDelimiter(content: String): Char {
        val sampleLines = content.lineSequence().filter { it.isNotBlank() }.take(10).toList()
        if (sampleLines.isEmpty()) return ','
        val candidates = listOf(',', '\t', ';')
        return candidates.maxByOrNull { delim ->
            sampleLines.sumOf { line -> line.count { it == delim } }
        } ?: ','
    }

    // --- Table Classification & Field Heuristics ---

    private fun splitSheetIntoTableBlocks(rows: List<List<String>>): List<List<List<String>>> {
        val blocks = mutableListOf<MutableList<List<String>>>()
        var current = mutableListOf<List<String>>()
        for (row in rows) {
            val isEmpty = row.all { it.isBlank() }
            if (isEmpty) {
                if (current.isNotEmpty()) {
                    blocks.add(current)
                    current = mutableListOf()
                }
            } else {
                current.add(row)
            }
        }
        if (current.isNotEmpty()) blocks.add(current)
        return blocks
    }

    private fun findHeaderRow(block: List<List<String>>): Pair<String, Int> {
        var sectionHint = ""
        for (idx in block.indices.take(4)) {
            val row = block[idx]
            val nonBlank = row.filter { it.isNotBlank() }
            if (nonBlank.size == 1 && idx + 1 < block.size) {
                sectionHint = nonBlank.first().lowercase(Locale.US)
                continue
            }
            if (nonBlank.size >= 2 && looksLikeHeaderRow(row)) {
                return sectionHint to idx
            }
        }
        return sectionHint to -1
    }

    private fun looksLikeHeaderRow(row: List<String>): Boolean {
        val normalized = row.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (normalized.size < 2) return false
        val matches = normalized.count { cell ->
            cell in HEADER_KEYWORDS || HEADER_KEYWORDS.any { kw -> cell.contains(kw) }
        }
        return matches >= 2
    }

    private fun classifyTableDomain(
        sheetName: String,
        sectionHint: String,
        headers: List<String>
    ): TableDomain {
        val context = "${sheetName.lowercase(Locale.US)} $sectionHint"
        if (context.contains("paycheck plan") || headers.any { it.contains("entry / bill / goal") || it.contains("action / save note") }) {
            return TableDomain.SKIP
        }
        if (headers.any { it.contains("promo") || it.contains("special financing") || it.contains("financing months") } &&
            headers.none { it == "apr" || it == "minimum payment" }
        ) {
            return TableDomain.PROMOS
        }
        if (headers.any { it.contains("target amount") || it.contains("savings goal") || it == "goal" } ||
            sectionHint.contains("savings goal")
        ) {
            return TableDomain.GOALS
        }
        if (headers.any { it == "apr" || it == "apr %" || it.contains("interest rate") || it.contains("debt name") || it.contains("minimum payment") } ||
            context.contains("debt")
        ) {
            return TableDomain.DEBTS
        }
        if (headers.any { it.contains("checking & savings") || it == "account" || it == "accounts" || it == "account name" } &&
            headers.any { it.contains("balance") } &&
            headers.none { it == "title" || it == "description" || it == "payee" }
        ) {
            return TableDomain.ACCOUNTS
        }
        if (headers.any { h ->
                h in ITEM_HEADER_EXACT ||
                    h.contains("bill") || h.contains("item") || h.contains("title") || h.contains("name") ||
                    h.contains("amount") || h.contains("cost") || h.contains("price") || h.contains("payment") ||
                    h.contains("income") || h.contains("expense") || h.contains("debit") || h.contains("budget")
            }
        ) {
            return TableDomain.BUDGET_ITEMS
        }
        return TableDomain.SKIP
    }

    private fun findCol(headers: List<String>, vararg candidates: String): Int {
        for (candidate in candidates) {
            val exact = headers.indexOfFirst { it == candidate }
            if (exact != -1) return exact
        }
        for (candidate in candidates) {
            val partial = headers.indexOfFirst { it.contains(candidate) }
            if (partial != -1) return partial
        }
        return -1
    }

    private fun List<String>.cell(index: Int): String =
        if (index in indices) this[index].trim() else ""

    private fun shouldSkipRowLabel(label: String): Boolean {
        val lower = label.trim().lowercase(Locale.US)
        if (lower.isEmpty()) return true
        return SKIP_TITLE_PREFIXES.any { lower == it || lower.startsWith("$it ") || lower.startsWith("$it:") }
    }

    private fun normalizeName(raw: String): String = Formatters.normalizeName(raw)

    private fun parseMoneyCents(raw: String): Long? = Formatters.parseDollarsToCentsOrNull(raw)

    private fun parsePercentBps(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val hadPercent = trimmed.contains("%")
        val cleaned = trimmed.replace("%", "").trim()
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            // If no '%' sign and decimal <= 1.0 (e.g., 0.2499 from Excel), treat as fraction -> 24.99%
            val asPercent = if (!hadPercent && bd > BigDecimal.ZERO && bd < BigDecimal.ONE) {
                bd.multiply(BigDecimal(100))
            } else {
                bd
            }
            asPercent.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toInt()
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun parseInteger(raw: String): Int? {
        val digits = DIGITS_REGEX.find(raw)?.value ?: return null
        return digits.toIntOrNull()
    }

    private fun parseDayOfMonth(raw: String): Int? {
        if (raw.isBlank()) return null
        parseDate(raw)?.let { return it.dayOfMonth }
        return parseInteger(raw)?.takeIf { it in 1..31 }
    }

    private fun parseDate(raw: String): LocalDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        for (fmt in DATE_FORMATTERS) {
            try {
                return LocalDate.parse(trimmed, fmt)
            } catch (_: Exception) {
                // try next
            }
        }
        return null
    }

    private fun inferItemKind(
        typeRaw: String,
        title: String,
        category: String,
        linkedDebtName: String,
        inferredIncome: Boolean?,
        rawSignedCents: Long,
        hasExplicitSign: Boolean
    ): ItemKind {
        val t = typeRaw.lowercase(Locale.US)
        val combined = "${title.lowercase(Locale.US)} ${category.lowercase(Locale.US)}"
        return when {
            t.contains("payroll") || t.contains("paycheck") || t.contains("salary") -> ItemKind.PAYROLL
            t.contains("income") || t.contains("deposit") || t.contains("credit") -> ItemKind.INCOME
            t.contains("debt") || t.contains("loan") || t.contains("card") -> ItemKind.DEBT_PAYMENT
            t.contains("bill") || t.contains("expense") || t.contains("debit") -> ItemKind.BILL
            inferredIncome == true -> if (combined.contains("pay") || combined.contains("salary") || combined.contains("wage")) ItemKind.PAYROLL else ItemKind.INCOME
            inferredIncome == false -> if (linkedDebtName.isNotBlank()) ItemKind.DEBT_PAYMENT else ItemKind.BILL
            linkedDebtName.isNotBlank() -> ItemKind.DEBT_PAYMENT
            combined.contains("payroll") || combined.contains("paycheck") || combined.contains("salary") -> ItemKind.PAYROLL
            combined.contains("income") || combined.contains("dividend") || combined.contains("bonus") -> ItemKind.INCOME
            hasExplicitSign && rawSignedCents > 0L -> ItemKind.INCOME
            else -> ItemKind.BILL
        }
    }

    private fun inferRecurrence(
        freqRaw: String,
        schedRaw: String,
        hasFullDateOnly: Boolean
    ): Pair<RecurrenceFrequency, Int> {
        val combined = "${freqRaw.lowercase(Locale.US)} ${schedRaw.lowercase(Locale.US)}".trim()
        return when {
            combined.contains("bi-week") || combined.contains("biweek") || combined.contains("every 2 week") || combined.contains("fortnight") ->
                RecurrenceFrequency.WEEKLY to 2
            combined.contains("week") -> RecurrenceFrequency.WEEKLY to 1
            combined.contains("quarter") || combined.contains("every 3 month") -> RecurrenceFrequency.MONTHLY to 3
            combined.contains("year") || combined.contains("annual") -> RecurrenceFrequency.YEARLY to 1
            combined.contains("1-time") || combined.contains("one-time") || combined.contains("one time") || combined.contains("once") ->
                RecurrenceFrequency.ONE_TIME to 1
            combined.contains("month") -> RecurrenceFrequency.MONTHLY to 1
            hasFullDateOnly -> RecurrenceFrequency.ONE_TIME to 1
            else -> RecurrenceFrequency.MONTHLY to 1
        }
    }

    private fun inferBankAccountType(typeRaw: String, name: String): BankAccountType {
        val text = "${typeRaw.lowercase(Locale.US)} ${name.lowercase(Locale.US)}"
        return when {
            RETIREMENT_KEYWORDS.any { text.contains(it) } -> BankAccountType.RETIREMENT
            HSA_KEYWORDS.any { text.contains(it) } -> BankAccountType.HSA
            INVESTMENT_KEYWORDS.any { text.contains(it) } -> BankAccountType.INVESTMENT
            text.contains("certificate") || CD_WORD_REGEX.containsMatchIn(text) -> BankAccountType.CD
            text.contains("money market") || MMA_WORD_REGEX.containsMatchIn(text) -> BankAccountType.MONEY_MARKET
            SAVINGS_KEYWORDS.any { text.contains(it) } -> BankAccountType.SAVINGS
            CASH_KEYWORDS.any { text.contains(it) } -> BankAccountType.CASH
            else -> BankAccountType.CHECKING
        }
    }

    private fun inferDebtAccountType(typeRaw: String, name: String): DebtAccountType {
        val text = "${typeRaw.lowercase(Locale.US)} ${name.lowercase(Locale.US)}"
        return when {
            text.contains("mortgage") || text.contains("home loan") -> DebtAccountType.MORTGAGE
            text.contains("line of credit") || text.contains("heloc") || text.contains("ploc") -> DebtAccountType.LINE_OF_CREDIT
            LOAN_KEYWORDS.any { text.contains(it) } -> DebtAccountType.LOAN
            else -> DebtAccountType.CREDIT_CARD
        }
    }
}
