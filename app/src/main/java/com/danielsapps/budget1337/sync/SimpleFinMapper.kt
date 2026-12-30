package com.danielsapps.budget1337.sync

import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.ImportAccountDraft
import com.danielsapps.budget1337.export.ImportBudgetItemDraft
import com.danielsapps.budget1337.export.ImportDebtDraft
import com.danielsapps.budget1337.export.ImportReviewDraft
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralUiText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class SimpleFinAccountKind {
    CHECKING,
    CASH,
    SAVINGS,
    MONEY_MARKET,
    CD,
    HSA,
    INVESTMENT,
    RETIREMENT,
    DEBT;

    fun toBankAccountTypeOrNull(): BankAccountType? = when (this) {
        CHECKING -> BankAccountType.CHECKING
        CASH -> BankAccountType.CASH
        SAVINGS -> BankAccountType.SAVINGS
        MONEY_MARKET -> BankAccountType.MONEY_MARKET
        CD -> BankAccountType.CD
        HSA -> BankAccountType.HSA
        INVESTMENT -> BankAccountType.INVESTMENT
        RETIREMENT -> BankAccountType.RETIREMENT
        DEBT -> null
    }

    companion object {
        fun fromBankAccountType(type: BankAccountType): SimpleFinAccountKind = when (type) {
            BankAccountType.CHECKING -> CHECKING
            BankAccountType.CASH -> CASH
            BankAccountType.SAVINGS -> SAVINGS
            BankAccountType.MONEY_MARKET -> MONEY_MARKET
            BankAccountType.CD -> CD
            BankAccountType.HSA -> HSA
            BankAccountType.INVESTMENT -> INVESTMENT
            BankAccountType.RETIREMENT -> RETIREMENT
        }
    }
}

data class SimpleFinTransactionMatch(
    val transaction: SimpleFinTransaction,
    val transactionDate: LocalDate,
    val transactionAmountCents: Long,
    val simpleFinAccountId: String,
    val isFromDebtAccount: Boolean,
    val occurrence: ScheduledOccurrence
)

data class SimpleFinSyncSummary(
    val accountsUpdated: Int = 0,
    val debtsUpdated: Int = 0,
    val transactionsLogged: Int = 0,
    val occurrencesMatched: Int = 0,
    val unlinkedAccountsAvailable: Int = 0,
    val providerErrors: List<String> = emptyList()
) {
    fun toUserMessage(): String {
        val parts = buildList {
            if (accountsUpdated > 0) add(Formatters.pluralize(accountsUpdated, "account"))
            if (debtsUpdated > 0) add(Formatters.pluralize(debtsUpdated, "card or loan"))
            if (occurrencesMatched > 0) add("${Formatters.pluralize(occurrencesMatched, "bill or paycheck")} matched")
        }
        val base = if (parts.isEmpty()) {
            "Synced with SimpleFIN (no linked accounts found yet)"
        } else {
            "Synced ${parts.joinToString(", ")}"
        }
        val extras = buildList {
            if (unlinkedAccountsAvailable > 0) {
                add("${Formatters.pluralize(unlinkedAccountsAvailable, "new account")} available")
            }
            if (providerErrors.isNotEmpty()) {
                add(Formatters.pluralize(providerErrors.size, "bank warning"))
            }
        }
        return if (extras.isNotEmpty()) {
            "$base • ${extras.joinToString(" • ")}"
        } else {
            base
        }
    }

    fun toUiText(): UiText {
        val parts = buildList {
            if (accountsUpdated > 0) add(pluralUiText(accountsUpdated, R.string.count_account_one, R.string.count_account_other))
            if (debtsUpdated > 0) add(pluralUiText(debtsUpdated, R.string.count_card_or_loan_one, R.string.count_card_or_loan_other))
            if (occurrencesMatched > 0) {
                add(
                    UiText.StringResource(
                        R.string.msg_sfin_synced_matched,
                        listOf(pluralUiText(occurrencesMatched, R.string.count_bill_or_paycheck_one, R.string.count_bill_or_paycheck_other))
                    )
                )
            }
        }
        val base = if (parts.isEmpty()) {
            UiText.StringResource(R.string.msg_sfin_synced_none)
        } else {
            UiText.StringResource(R.string.msg_sfin_synced_parts, listOf(UiText.Joined(parts, ", ")))
        }
        val extras = buildList {
            if (unlinkedAccountsAvailable > 0) {
                add(
                    UiText.StringResource(
                        R.string.msg_sfin_synced_available,
                        listOf(pluralUiText(unlinkedAccountsAvailable, R.string.count_new_account_one, R.string.count_new_account_other))
                    )
                )
            }
            if (providerErrors.isNotEmpty()) {
                add(pluralUiText(providerErrors.size, R.string.count_bank_warning_one, R.string.count_bank_warning_other))
            }
        }
        return if (extras.isNotEmpty()) {
            UiText.Joined(listOf(base) + extras, " • ")
        } else {
            base
        }
    }
}

object SimpleFinMapper {

    private val MORTGAGE_KEYWORDS = listOf("mortgage", "home loan", "fha loan", "va loan")

    private val LINE_OF_CREDIT_KEYWORDS = listOf("heloc", "line of credit", "credit line", "ploc", "home equity line")

    private val LOAN_KEYWORDS = listOf(
        "auto loan", "car loan", "student loan", "personal loan", "auto finance",
        "installment", "loan", "affirm", "klarna", "navient", "nelnet", "mohela"
    )

    private val CREDIT_CARD_KEYWORDS = listOf(
        "credit card", "credit", "visa", "mastercard", "amex", "american express", "discover",
        "sapphire", "freedom", "quicksilver", "venture", "savor", "double cash", "blue cash",
        "custom cash", "citi", "synchrony", "carecredit", "barclays"
    )

    private val HSA_KEYWORDS = listOf(
        "hsa", "health savings", "fsa", "flexible spending", "healthequity", "lively", "optum bank"
    )

    private val RETIREMENT_KEYWORDS = listOf(
        "401k", "401(k)", "403b", "403(b)", "457b", "457(b)", "roth ira", "traditional ira",
        "sep ira", "simple ira", "rollover ira", "ira", "retirement", "pension", "tsp",
        "thrift savings", "annuity"
    )

    private val INVESTMENT_KEYWORDS = listOf(
        "brokerage", "investment", "investing", "529", "utma", "ugma", "custodial",
        "taxable", "equities", "stocks", "crypto", "robinhood", "webull", "coinbase",
        "etrade", "e*trade", "vanguard", "fidelity", "schwab", "merrill"
    )

    private val MONEY_MARKET_KEYWORDS = listOf("money market", "mmda", "mma")

    private val CD_KEYWORDS = listOf("certificate of deposit", "share certificate", "certificate")
    private val CD_WORD_REGEX = Regex("\\bcd\\b")

    private val SAVINGS_KEYWORDS = listOf(
        "saving", "hysa", "high yield", "reserve", "vault", "emergency"
    )

    private val CASH_KEYWORDS = listOf(
        "cash management", "paypal", "venmo", "cash app", "apple cash", "wallet", "prepaid", "cash account"
    )

    private val CHECKING_KEYWORDS = listOf(
        "checking", "share draft", "spend", "debit", "everyday"
    )

    private val IGNORE_RECURRING_KEYWORDS = listOf(
        "transfer", "xfer", "payment thank you", "online payment", "autopay",
        "atm withdrawal", "cash withdrawal", "venmo", "zelle", "cash app",
        "dividend", "reinvestment", "buy ", "sell ", "bought", "sold"
    )

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "pos", "ach", "debit", "credit",
        "purchase", "payment", "bill", "auto", "online", "card", "chk", "inc", "llc", "com"
    )

    private val MERCHANT_PREFIX_REGEX = Regex("(?i)^(pos|ach|debit|credit|checkcard|purchase|recurring)\\s+")
    private val HASH_DIGITS_REGEX = Regex("#\\d+")
    private val LONG_DIGITS_REGEX = Regex("\\b\\d{4,}\\b")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
    private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9 ]")
    private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")

    fun classifyAccount(
        account: SimpleFinAccount,
        orgNameOverride: String? = null
    ): SimpleFinAccountKind {
        val orgName = orgNameOverride ?: account.org?.name.orEmpty()
        val extraHint = account.extraAccountTypeHint().lowercase(Locale.US)
        val nameOnly = account.name.lowercase(Locale.US)
        val combined = "$extraHint $nameOnly ${orgName.lowercase(Locale.US)}".trim()
        val balanceCents = SimpleFinClient.parseAmountToCents(account.balance)

        // 1. Check explicit SimpleFIN extra metadata hints first when available
        if (extraHint.isNotBlank()) {
            classifyByKeywords(extraHint, hasHoldings = account.holdings.isNotEmpty())?.let { return it }
        }

        // 2. Check account name first so e.g. "Fidelity Cash Management" or "Schwab Checking"
        //    isn't misclassified by brokerage org name alone.
        classifyByKeywords(nameOnly, hasHoldings = false)?.let { matched ->
            // If holdings are populated and name was ambiguous (e.g. "Individual"), upgrade to investment/retirement
            if (account.holdings.isNotEmpty() && matched == SimpleFinAccountKind.CHECKING) {
                return SimpleFinAccountKind.INVESTMENT
            }
            return matched
        }

        // 3. Check combined name + institution name
        classifyByKeywords(combined, hasHoldings = account.holdings.isNotEmpty())?.let { return it }

        // 4. Holdings present without explicit keywords -> Investment
        if (account.holdings.isNotEmpty()) {
            return SimpleFinAccountKind.INVESTMENT
        }

        // 5. SimpleFIN reports credit cards & loans with negative balances
        return if (balanceCents < 0L) SimpleFinAccountKind.DEBT else SimpleFinAccountKind.CHECKING
    }

    fun classifyDebtSubtype(
        account: SimpleFinAccount,
        orgNameOverride: String? = null
    ): DebtAccountType {
        val orgName = orgNameOverride ?: account.org?.name.orEmpty()
        val text = "${account.extraAccountTypeHint()} ${account.name} $orgName".lowercase(Locale.US)
        return when {
            MORTGAGE_KEYWORDS.any { text.contains(it) } -> DebtAccountType.MORTGAGE
            LINE_OF_CREDIT_KEYWORDS.any { text.contains(it) } -> DebtAccountType.LINE_OF_CREDIT
            LOAN_KEYWORDS.any { text.contains(it) } -> DebtAccountType.LOAN
            else -> DebtAccountType.CREDIT_CARD
        }
    }

    private fun classifyByKeywords(text: String, hasHoldings: Boolean): SimpleFinAccountKind? {
        if (text.isBlank()) return null

        // Liabilities first (mortgage / LOC / loan / credit card)
        if (MORTGAGE_KEYWORDS.any { text.contains(it) } ||
            LINE_OF_CREDIT_KEYWORDS.any { text.contains(it) } ||
            LOAN_KEYWORDS.any { text.contains(it) }
        ) {
            return SimpleFinAccountKind.DEBT
        }
        val isDebitOrHsaCard = text.contains("debit") || text.contains("hsa") || text.contains("fsa")
        if (!isDebitOrHsaCard && (CREDIT_CARD_KEYWORDS.any { text.contains(it) } || text.contains("card"))) {
            return SimpleFinAccountKind.DEBT
        }

        // Health savings & Retirement
        if (HSA_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.HSA
        if (RETIREMENT_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.RETIREMENT

        // Deposit & Cash types (before general brokerage org names)
        if (MONEY_MARKET_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.MONEY_MARKET
        if (CD_KEYWORDS.any { text.contains(it) } || CD_WORD_REGEX.containsMatchIn(text)) return SimpleFinAccountKind.CD
        if (SAVINGS_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.SAVINGS
        if (CASH_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.CASH
        if (CHECKING_KEYWORDS.any { text.contains(it) }) return SimpleFinAccountKind.CHECKING

        // Brokerage / Investment
        if (hasHoldings || INVESTMENT_KEYWORDS.any { text.contains(it) }) {
            return SimpleFinAccountKind.INVESTMENT
        }
        return null
    }

    /**
     * Converts a SimpleFIN account set into the unified [ImportReviewDraft] so users can review,
     * edit, reclassify, or uncheck discovered accounts, investments, credit cards/loans, and recurring items.
     */
    fun toImportReviewDraft(
        accountSet: SimpleFinAccountSet,
        existingAccounts: List<BankAccountEntity> = emptyList(),
        existingDebts: List<DebtEntity> = emptyList(),
        existingItems: List<BudgetItemEntity> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        onlyUnlinkedAccounts: Boolean = false
    ): ImportReviewDraft {
        val existingAccBySfin = existingAccounts.mapNotNull { a -> a.simpleFinAccountId?.let { it to a } }.toMap()
        val existingAccByName = existingAccounts.associateBy { normalizeName(it.name) }
        val existingDebtBySfin = existingDebts.mapNotNull { d -> d.simpleFinAccountId?.let { it to d } }.toMap()
        val existingDebtByName = existingDebts.associateBy { normalizeName(it.name) }
        val existingItemByName = existingItems.associateBy { normalizeName(it.title) }
        val linkedSfinIds = existingAccBySfin.keys + existingDebtBySfin.keys

        val sourceAccounts = if (onlyUnlinkedAccounts) {
            accountSet.accounts.filter { it.id.isNotBlank() && it.id !in linkedSfinIds }
        } else {
            accountSet.accounts
        }

        val accounts = mutableListOf<ImportAccountDraft>()
        val debts = mutableListOf<ImportDebtDraft>()

        sourceAccounts.forEachIndexed { idx, sfAcc ->
            val orgName = accountSet.orgNameFor(sfAcc).orEmpty()
            val displayName = buildAccountDisplayName(sfAcc, orgName)
            val balanceCents = SimpleFinClient.parseAmountToCents(sfAcc.balance)
            val availableCents = SimpleFinClient.parseOptionalAmountToCents(sfAcc.availableBalance)
            val holdingsJson = SimpleFinClient.encodeHoldingsJson(sfAcc.holdings)
            val txJson = SimpleFinClient.encodeTransactionsJson(sfAcc.transactions)

            // If already linked to an existing account or debt, preserve that classification
            val linkedExistingAcc = existingAccBySfin[sfAcc.id]
            val linkedExistingDebt = existingDebtBySfin[sfAcc.id]

            val kind = when {
                linkedExistingAcc != null -> SimpleFinAccountKind.fromBankAccountType(linkedExistingAcc.type)
                linkedExistingDebt != null -> SimpleFinAccountKind.DEBT
                else -> classifyAccount(sfAcc, orgName)
            }

            if (kind == SimpleFinAccountKind.DEBT) {
                val conflict = linkedExistingDebt ?: existingDebtByName[normalizeName(displayName)]
                val crossAccConflict = if (conflict == null) {
                    existingAccByName[normalizeName(displayName)]?.takeIf { it.simpleFinAccountId.isNullOrBlank() }
                } else {
                    null
                }
                val positiveBalance = abs(balanceCents)
                val inferredDebtType = if (linkedExistingDebt != null) {
                    linkedExistingDebt.debtType
                } else {
                    classifyDebtSubtype(sfAcc, orgName)
                }
                val resolvedOriginal = if (inferredDebtType == DebtAccountType.CREDIT_CARD) {
                    0L
                } else {
                    max(conflict?.originalBalanceCents ?: positiveBalance, positiveBalance)
                }
                debts.add(
                    ImportDebtDraft(
                        key = "sfin_debt_${idx}_${sfAcc.id}",
                        selected = true,
                        // SimpleFIN imported values take precedence on conflicts
                        name = displayName.ifBlank { conflict?.name ?: crossAccConflict?.name ?: "SimpleFIN Account" },
                        debtType = inferredDebtType,
                        currentBalanceCents = positiveBalance,
                        originalBalanceCents = resolvedOriginal,
                        aprBasisPoints = conflict?.aprBasisPoints ?: 0,
                        minimumPaymentCents = conflict?.minimumPaymentCents ?: 0L,
                        dueDayOfMonth = conflict?.dueDayOfMonth ?: 1,
                        // SimpleFIN-connected accounts update balances via API, never auto-add interest
                        autoIncrementMonthlyInterest = false,
                        interestDayOfMonth = conflict?.interestDayOfMonth ?: 1,
                        notes = orgName.ifBlank { conflict?.notes ?: crossAccConflict?.notes.orEmpty() },
                        simpleFinAccountId = sfAcc.id,
                        availableCreditCents = availableCents ?: conflict?.availableCreditCents ?: crossAccConflict?.availableBalanceCents,
                        holdingsJson = holdingsJson.ifBlank { conflict?.holdingsJson ?: crossAccConflict?.holdingsJson.orEmpty() },
                        priorityRank = conflict?.priorityRank ?: 0,
                        simpleFinTransactionsJson = txJson,
                        conflictExistingId = conflict?.id ?: crossAccConflict?.id,
                        conflictExistingName = conflict?.name ?: crossAccConflict?.name,
                        conflictExistingKind = when {
                            conflict != null -> MergeTargetKind.DEBT
                            crossAccConflict != null -> MergeTargetKind.BANK_ACCOUNT
                            else -> null
                        },
                        conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
                    )
                )
            } else {
                val conflict = linkedExistingAcc ?: existingAccByName[normalizeName(displayName)]
                val crossDebtConflict = if (conflict == null) {
                    existingDebtByName[normalizeName(displayName)]?.takeIf { it.simpleFinAccountId.isNullOrBlank() }
                } else {
                    null
                }
                val bankType = if (linkedExistingAcc != null) {
                    linkedExistingAcc.type
                } else {
                    kind.toBankAccountTypeOrNull() ?: BankAccountType.CHECKING
                }
                val isFirstChecking = bankType == BankAccountType.CHECKING &&
                    existingAccounts.none { it.isDefaultForBills } &&
                    accounts.none { it.isDefaultForBills }
                accounts.add(
                    ImportAccountDraft(
                        key = "sfin_acct_${idx}_${sfAcc.id}",
                        selected = true,
                        // SimpleFIN imported values take precedence on conflicts
                        name = displayName.ifBlank { conflict?.name ?: crossDebtConflict?.name ?: "SimpleFIN Account" },
                        type = bankType,
                        balanceCents = balanceCents,
                        isDefaultForBills = conflict?.isDefaultForBills ?: isFirstChecking,
                        notes = orgName.ifBlank { conflict?.notes ?: crossDebtConflict?.notes.orEmpty() },
                        simpleFinAccountId = sfAcc.id,
                        availableBalanceCents = availableCents ?: conflict?.availableBalanceCents ?: crossDebtConflict?.availableCreditCents,
                        holdingsJson = holdingsJson.ifBlank { conflict?.holdingsJson ?: crossDebtConflict?.holdingsJson.orEmpty() },
                        simpleFinTransactionsJson = txJson,
                        conflictExistingId = conflict?.id ?: crossDebtConflict?.id,
                        conflictExistingName = conflict?.name ?: crossDebtConflict?.name,
                        conflictExistingKind = when {
                            conflict != null -> MergeTargetKind.BANK_ACCOUNT
                            crossDebtConflict != null -> MergeTargetKind.DEBT
                            else -> null
                        },
                        conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
                    )
                )
            }
        }

        val detectedRecurring = if (onlyUnlinkedAccounts) {
            emptyList()
        } else {
            detectRecurringItems(
                accountSet = accountSet,
                existingItemByName = existingItemByName,
                zoneId = zoneId
            )
        }

        val summaryNote = buildString {
            if (onlyUnlinkedAccounts) {
                append("${Formatters.pluralize(sourceAccounts.size, "new account")} found")
            } else {
                append("${Formatters.pluralize(sourceAccounts.size, "account")} found")
            }
            if (detectedRecurring.isNotEmpty()) {
                append(" • ${Formatters.pluralize(detectedRecurring.size, "recurring pattern")} detected")
            }
            if (accountSet.allErrors.isNotEmpty()) {
                append(" • ${Formatters.pluralize(accountSet.allErrors.size, "bank warning")}")
            }
        }

        val summaryNoteUiText = UiText.Joined(
            buildList {
                add(
                    UiText.StringResource(
                        if (onlyUnlinkedAccounts) R.string.review_summary_sfin_new else R.string.review_summary_sfin_all,
                        listOf(
                            if (onlyUnlinkedAccounts) {
                                pluralUiText(sourceAccounts.size, R.string.count_new_account_one, R.string.count_new_account_other)
                            } else {
                                pluralUiText(sourceAccounts.size, R.string.count_account_one, R.string.count_account_other)
                            }
                        )
                    )
                )
                if (detectedRecurring.isNotEmpty()) {
                    add(
                        UiText.StringResource(
                            R.string.review_summary_sfin_recurring,
                            listOf(pluralUiText(detectedRecurring.size, R.string.count_recurring_pattern_one, R.string.count_recurring_pattern_other))
                        )
                    )
                }
                if (accountSet.allErrors.isNotEmpty()) {
                    add(
                        UiText.StringResource(
                            R.string.review_summary_sfin_warnings,
                            listOf(pluralUiText(accountSet.allErrors.size, R.string.count_bank_warning_one, R.string.count_bank_warning_other))
                        )
                    )
                }
            },
            separator = ""
        )

        return ImportReviewDraft(
            sourceLabel = if (onlyUnlinkedAccounts) "New SimpleFIN Accounts" else "SimpleFIN Bridge",
            sourceType = ImportSourceType.SIMPLEFIN,
            summaryNote = summaryNote,
            sourceLabelUiText = UiText.StringResource(
                if (onlyUnlinkedAccounts) R.string.review_source_new_simplefin else R.string.review_source_simplefin_bridge
            ),
            summaryNoteUiText = summaryNoteUiText,
            items = detectedRecurring,
            debts = debts,
            accounts = accounts
        )
    }

    /**
     * Scans 60-90 days of posted bank transactions to suggest recurring bills and paychecks.
     * Skips internal investment/retirement portfolio trade activity so ETF buys/dividends aren't
     * suggested as household bills.
     */
    fun detectRecurringItems(
        accountSet: SimpleFinAccountSet,
        existingItemByName: Map<String, BudgetItemEntity> = emptyMap(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<ImportBudgetItemDraft> {
        data class TxSample(
            val accountName: String,
            val isDebtAccount: Boolean,
            val displayTitle: String,
            val normalizedKey: String,
            val date: LocalDate,
            val amountCents: Long
        )

        val samples = mutableListOf<TxSample>()
        for (acc in accountSet.accounts) {
            val orgName = accountSet.orgNameFor(acc).orEmpty()
            val kind = classifyAccount(acc, orgName)
            if (kind == SimpleFinAccountKind.INVESTMENT || kind == SimpleFinAccountKind.RETIREMENT) {
                continue
            }
            val isDebt = kind == SimpleFinAccountKind.DEBT
            val accName = buildAccountDisplayName(acc, orgName)
            for (tx in acc.transactions) {
                if (tx.pending) continue
                val amount = SimpleFinClient.parseAmountToCents(tx.amount)
                if (amount == 0L) continue
                // Skip positive payments on debt accounts (those are card payments, not income)
                if (isDebt && amount > 0L) continue
                val rawLabel = tx.payee?.takeIf { it.isNotBlank() } ?: tx.description
                val cleanedTitle = cleanMerchantTitle(rawLabel)
                val normKey = normalizeMerchantKey(cleanedTitle)
                if (normKey.length < 3) continue
                if (IGNORE_RECURRING_KEYWORDS.any { normKey.contains(it) }) continue
                val epochSec = tx.posted.takeIf { it > 0L } ?: tx.transactedAt ?: continue
                val date = Instant.ofEpochSecond(epochSec).atZone(zoneId).toLocalDate()
                samples.add(
                    TxSample(
                        accountName = accName,
                        isDebtAccount = isDebt,
                        displayTitle = cleanedTitle,
                        normalizedKey = normKey,
                        date = date,
                        amountCents = amount
                    )
                )
            }
        }

        val results = mutableListOf<ImportBudgetItemDraft>()
        val grouped = samples.groupBy { "${it.normalizedKey}|${if (it.amountCents > 0) "+" else "-"}" }

        var idx = 0
        for ((_, group) in grouped) {
            val sorted = group.sortedBy { it.date }
            if (sorted.size < 2) continue

            val absAmounts = sorted.map { abs(it.amountCents) }.sorted()
            val medianAmt = absAmounts[absAmounts.size / 2]
            if (medianAmt < 100L) continue // Skip < $1 micro charges

            val tolerance = max(1500L, (medianAmt * 0.20).toLong())
            if (absAmounts.any { abs(it - medianAmt) > tolerance }) continue

            val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date) }
                .filter { it > 0L }
            if (gaps.isEmpty()) continue
            val avgGap = gaps.average()

            val (freq, interval) = when {
                avgGap in 5.0..9.0 -> RecurrenceFrequency.WEEKLY to 1
                avgGap in 12.0..16.5 -> RecurrenceFrequency.WEEKLY to 2
                avgGap in 25.0..35.0 -> RecurrenceFrequency.MONTHLY to 1
                else -> continue
            }

            val latest = sorted.last()
            val isIncome = latest.amountCents > 0L
            val kind = when {
                isIncome && (latest.normalizedKey.contains("payroll") ||
                    latest.normalizedKey.contains("direct dep") ||
                    latest.normalizedKey.contains("salary") ||
                    latest.normalizedKey.contains("paycheck") ||
                    (freq == RecurrenceFrequency.WEEKLY && interval == 2)) -> ItemKind.PAYROLL
                isIncome -> ItemKind.INCOME
                else -> ItemKind.BILL
            }

            val title = latest.displayTitle
            val conflict = existingItemByName[normalizeName(title)]
            val avgDay = sorted.map { it.date.dayOfMonth }.average().roundToInt().coerceIn(1, 31)

            results.add(
                ImportBudgetItemDraft(
                    key = "sfin_item_${idx++}_${latest.normalizedKey}",
                    selected = conflict == null, // Pre-select new patterns; uncheck duplicates by default
                    title = conflict?.title ?: title,
                    amountCents = medianAmt,
                    kind = conflict?.kind ?: kind,
                    category = conflict?.category ?: if (isIncome) "Income" else "Recurring",
                    notes = "Found in SimpleFIN (${sorted.size} posted)",
                    frequency = freq,
                    interval = interval,
                    scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
                    dayOfMonth = avgDay,
                    dayOfWeek = latest.date.dayOfWeek.value,
                    startDateEpochDay = sorted.first().date.toEpochDay(),
                    linkedAccountName = if (!latest.isDebtAccount) latest.accountName else "",
                    linkedDebtName = "",
                    conflictExistingId = conflict?.id,
                    conflictExistingName = conflict?.title,
                    conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
                )
            )
        }

        return results.sortedWith(compareByDescending<ImportBudgetItemDraft> { it.kind.isIncome }.thenBy { it.title })
    }

    /**
     * Matches posted SimpleFIN transactions (`pending == false`) against unpaid scheduled occurrences
     * within ±5 days and ±10% (or ±$5) of the scheduled amount.
     * Enforces 1-to-1 greedy matching and requires either merchant/title token overlap OR
     * linked account/debt + near-exact amount (within $1.00) to avoid false matches.
     */
    fun findTransactionMatches(
        accountSet: SimpleFinAccountSet,
        unpaidOccurrences: List<ScheduledOccurrence>,
        linkedAccountIdBySimpleFinId: Map<String, Long>,
        linkedDebtIdBySimpleFinId: Map<String, Long>,
        alreadyMatchedExternalTxIds: Set<String> = emptySet(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<SimpleFinTransactionMatch> {
        if (unpaidOccurrences.isEmpty()) return emptyList()

        data class Candidate(
            val match: SimpleFinTransactionMatch,
            val score: Int
        )

        val candidates = mutableListOf<Candidate>()
        val openOccurrencesWithTokens = unpaidOccurrences
            .filter { !it.isCompleted }
            .map { occ -> occ to extractTokens("${occ.item.title} ${occ.item.category}") }
        if (openOccurrencesWithTokens.isEmpty()) return emptyList()

        for (sfAcc in accountSet.accounts) {
            val localAccountId = linkedAccountIdBySimpleFinId[sfAcc.id]
            val localDebtId = linkedDebtIdBySimpleFinId[sfAcc.id]
            if (localAccountId == null && localDebtId == null) continue
            val isDebtAccount = localDebtId != null

            for (tx in sfAcc.transactions) {
                if (tx.pending || tx.id.isBlank()) continue
                if (tx.id in alreadyMatchedExternalTxIds) continue
                val txAmount = SimpleFinClient.parseAmountToCents(tx.amount)
                if (txAmount == 0L) continue
                val epochSec = tx.posted.takeIf { it > 0L } ?: tx.transactedAt ?: continue
                val txDate = Instant.ofEpochSecond(epochSec).atZone(zoneId).toLocalDate()
                val txAbs = abs(txAmount)
                val txTokens = extractTokens("${tx.payee.orEmpty()} ${tx.description} ${tx.memo.orEmpty()}")

                for ((occ, occTokens) in openOccurrencesWithTokens) {
                    val dayDelta = abs(ChronoUnit.DAYS.between(occ.date, txDate))
                    if (dayDelta > 5L) continue

                    // Sign compatibility check
                    val signMatches = if (isDebtAccount) {
                        if (occ.item.linkedDebtId == localDebtId && occ.item.kind.isExpense) {
                            txAmount > 0L
                        } else {
                            occ.item.kind.isExpense && txAmount < 0L
                        }
                    } else {
                        if (occ.item.kind.isIncome) txAmount > 0L else txAmount < 0L
                    }
                    if (!signMatches) continue

                    val amountDiff = abs(txAbs - occ.amountCents)
                    val maxTolerance = max(500L, (occ.amountCents * 0.10).toLong())
                    if (amountDiff > maxTolerance) continue

                    val tokenOverlap = txTokens.intersect(occTokens).size

                    val accountLinkedMatch =
                        (localAccountId != null && occ.item.linkedAccountId == localAccountId) ||
                            (localDebtId != null && occ.item.linkedDebtId == localDebtId)

                    val nearExactAmount = amountDiff <= 100L
                    if (tokenOverlap == 0 && !(accountLinkedMatch && nearExactAmount)) {
                        continue
                    }

                    var score = 0
                    score += (10 - dayDelta.toInt()) * 5
                    score += if (amountDiff == 0L) 60 else if (nearExactAmount) 40 else 15
                    score += tokenOverlap * 35
                    if (accountLinkedMatch) score += 30

                    candidates.add(
                        Candidate(
                            match = SimpleFinTransactionMatch(
                                transaction = tx,
                                transactionDate = txDate,
                                transactionAmountCents = txAbs,
                                simpleFinAccountId = sfAcc.id,
                                isFromDebtAccount = isDebtAccount,
                                occurrence = occ
                            ),
                            score = score
                        )
                    )
                }
            }
        }

        val usedTxIds = mutableSetOf<String>()
        val usedOccKeys = mutableSetOf<String>()
        val chosen = mutableListOf<SimpleFinTransactionMatch>()

        for (candidate in candidates.sortedByDescending { it.score }) {
            val txId = candidate.match.transaction.id
            val occKey = "${candidate.match.occurrence.item.id}_${candidate.match.occurrence.scheduledDate.toEpochDay()}"
            if (txId in usedTxIds || occKey in usedOccKeys) continue
            usedTxIds.add(txId)
            usedOccKeys.add(occKey)
            chosen.add(candidate.match)
        }

        return chosen
    }

    /**
     * Converts 1 or more selected SimpleFIN/account items into pre-filled [ImportBudgetItemDraft]
     * entries so users can turn individual bank or credit-card items into recurring bills,
     * debt payments, or paychecks/income.
     *
     * Note on sign convention for [SelectedSimpleFinItem.signedCashImpactCents]:
     * - Positive (`> 0`) means money coming in (bank deposit / paycheck / refund).
     * - Negative (`< 0`) means money going out (bank bill/charge OR credit card purchase).
     * - If [SelectedSimpleFinItem.isDebtPayment] is true, it creates an expense [ItemKind.DEBT_PAYMENT]
     *   linked to [SelectedSimpleFinItem.accountOrDebtName].
     */
    fun buildDraftsFromSelectedTransactions(
        selectedItems: List<SelectedSimpleFinItem>,
        existingItems: List<BudgetItemEntity> = emptyList()
    ): List<ImportBudgetItemDraft> {
        if (selectedItems.isEmpty()) return emptyList()
        val existingByName = existingItems.associateBy { normalizeName(it.title) }

        val grouped = selectedItems.groupBy { item ->
            val cleaned = cleanMerchantTitle(item.label)
            val normKey = normalizeMerchantKey(cleaned).ifBlank { "item_${item.externalTransactionId ?: item.date.toEpochDay()}" }
            val dir = when {
                item.isDebtPayment -> "debt_pay"
                item.signedCashImpactCents >= 0L -> "in"
                else -> "out"
            }
            "$normKey|$dir"
        }

        val drafts = mutableListOf<ImportBudgetItemDraft>()
        var idx = 0
        for ((_, group) in grouped) {
            val sorted = group.sortedBy { it.date }
            val latest = sorted.last()
            val cleanedTitle = cleanMerchantTitle(latest.label).ifBlank { "Recurring Item" }
            val normTitle = normalizeMerchantKey(cleanedTitle)
            val absAmounts = sorted.map { abs(it.signedCashImpactCents) }.filter { it > 0L }.sorted()
            val amountCents = if (absAmounts.isNotEmpty()) absAmounts[absAmounts.size / 2] else abs(latest.signedCashImpactCents)
            if (amountCents <= 0L) continue

            val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date) }.filter { it > 0L }
            val (freq, interval) = if (gaps.isNotEmpty()) {
                val avgGap = gaps.average()
                when {
                    avgGap in 5.0..9.0 -> RecurrenceFrequency.WEEKLY to 1
                    avgGap in 12.0..16.5 -> RecurrenceFrequency.WEEKLY to 2
                    avgGap in 24.0..36.0 -> RecurrenceFrequency.MONTHLY to 1
                    avgGap in 55.0..66.0 -> RecurrenceFrequency.MONTHLY to 2
                    avgGap in 85.0..96.0 -> RecurrenceFrequency.MONTHLY to 3
                    avgGap in 350.0..380.0 -> RecurrenceFrequency.YEARLY to 1
                    else -> RecurrenceFrequency.MONTHLY to 1
                }
            } else {
                RecurrenceFrequency.MONTHLY to 1
            }

            val kind = when {
                latest.isDebtPayment -> ItemKind.DEBT_PAYMENT
                latest.signedCashImpactCents > 0L -> {
                    if (normTitle.contains("payroll") ||
                        normTitle.contains("direct dep") ||
                        normTitle.contains("salary") ||
                        normTitle.contains("paycheck") ||
                        (freq == RecurrenceFrequency.WEEKLY && interval == 2)
                    ) {
                        ItemKind.PAYROLL
                    } else {
                        ItemKind.INCOME
                    }
                }
                else -> ItemKind.BILL
            }

            val conflict = existingByName[normalizeName(cleanedTitle)]
            val dayOfMonth = latest.date.dayOfMonth.coerceIn(1, 31)
            val category = conflict?.category?.ifBlank { null } ?: when (kind) {
                ItemKind.PAYROLL -> "Paycheck"
                ItemKind.INCOME -> "Income"
                ItemKind.DEBT_PAYMENT -> "Debt Payment"
                ItemKind.BILL -> inferCategoryFromLabel(normTitle)
            }

            drafts.add(
                ImportBudgetItemDraft(
                    key = "sfin_sel_${idx++}_${latest.externalTransactionId ?: latest.date.toEpochDay()}",
                    selected = true,
                    title = conflict?.title ?: cleanedTitle,
                    amountCents = amountCents,
                    kind = conflict?.kind ?: kind,
                    category = category,
                    notes = if (sorted.size > 1) {
                        "Created from ${sorted.size} selected SimpleFIN items"
                    } else {
                        "Created from SimpleFIN item (${latest.accountOrDebtName})"
                    },
                    frequency = freq,
                    interval = interval,
                    scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
                    dayOfMonth = dayOfMonth,
                    dayOfWeek = latest.date.dayOfWeek.value,
                    monthOfYear = latest.date.monthValue,
                    startDateEpochDay = sorted.first().date.toEpochDay(),
                    linkedAccountName = if (!latest.isFromDebtAccount) latest.accountOrDebtName else "",
                    linkedDebtName = if (latest.isDebtPayment && latest.isFromDebtAccount) latest.accountOrDebtName else "",
                    conflictExistingId = conflict?.id,
                    conflictExistingName = conflict?.title,
                    conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                    matchedExternalTransactionId = latest.externalTransactionId?.takeIf { !latest.isPending },
                    matchedOccurrenceEpochDay = latest.date.toEpochDay().takeIf { !latest.isPending && !latest.externalTransactionId.isNullOrBlank() }
                )
            )
        }
        return drafts
    }

    /**
     * Associates (or clears) a SimpleFIN [ImportAccountDraft] with an already-existing local
     * [BankAccountEntity] or [DebtEntity]. Conflicting fields (name, balance, type, available
     * balance, holdings, notes when non-blank) keep the imported SimpleFIN values, while
     * local-only settings (such as [BankAccountEntity.isDefaultForBills]) are preserved.
     */
    fun associateAccountDraftWithExisting(
        draft: ImportAccountDraft,
        targetAccount: BankAccountEntity? = null,
        targetDebt: DebtEntity? = null
    ): ImportAccountDraft = when {
        targetAccount != null -> draft.copy(
            isDefaultForBills = draft.type.canBeBillDefault && (targetAccount.isDefaultForBills || draft.isDefaultForBills),
            notes = draft.notes.ifBlank { targetAccount.notes },
            availableBalanceCents = draft.availableBalanceCents ?: targetAccount.availableBalanceCents,
            holdingsJson = draft.holdingsJson.ifBlank { targetAccount.holdingsJson },
            conflictExistingId = targetAccount.id,
            conflictExistingName = targetAccount.name,
            conflictExistingKind = MergeTargetKind.BANK_ACCOUNT,
            conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
        )
        targetDebt != null -> draft.copy(
            notes = draft.notes.ifBlank { targetDebt.notes },
            availableBalanceCents = draft.availableBalanceCents ?: targetDebt.availableCreditCents,
            holdingsJson = draft.holdingsJson.ifBlank { targetDebt.holdingsJson },
            conflictExistingId = targetDebt.id,
            conflictExistingName = targetDebt.name,
            conflictExistingKind = MergeTargetKind.DEBT,
            conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
        )
        else -> draft.copy(
            conflictExistingId = null,
            conflictExistingName = null,
            conflictExistingKind = null,
            conflictResolution = ConflictResolutionMode.ADD_AS_NEW
        )
    }

    /**
     * Associates (or clears) a SimpleFIN [ImportDebtDraft] with an already-existing local
     * [DebtEntity] or [BankAccountEntity]. Conflicting fields keep the imported SimpleFIN values
     * and [ImportDebtDraft.autoIncrementMonthlyInterest] stays disabled for SimpleFIN accounts,
     * while non-conflicting local budget settings (APR, minimum payment, due day, priority rank)
     * are preserved.
     */
    fun associateDebtDraftWithExisting(
        draft: ImportDebtDraft,
        targetDebt: DebtEntity? = null,
        targetAccount: BankAccountEntity? = null
    ): ImportDebtDraft = when {
        targetDebt != null -> {
            val resolvedOriginal = if (draft.debtType == DebtAccountType.CREDIT_CARD) {
                0L
            } else {
                max(targetDebt.originalBalanceCents, draft.currentBalanceCents)
            }
            draft.copy(
                originalBalanceCents = resolvedOriginal,
                aprBasisPoints = targetDebt.aprBasisPoints,
                minimumPaymentCents = targetDebt.minimumPaymentCents,
                dueDayOfMonth = targetDebt.dueDayOfMonth,
                autoIncrementMonthlyInterest = if (draft.simpleFinAccountId.isNullOrBlank()) targetDebt.autoIncrementMonthlyInterest else false,
                interestDayOfMonth = targetDebt.interestDayOfMonth,
                notes = draft.notes.ifBlank { targetDebt.notes },
                availableCreditCents = draft.availableCreditCents ?: targetDebt.availableCreditCents,
                holdingsJson = draft.holdingsJson.ifBlank { targetDebt.holdingsJson },
                priorityRank = targetDebt.priorityRank,
                conflictExistingId = targetDebt.id,
                conflictExistingName = targetDebt.name,
                conflictExistingKind = MergeTargetKind.DEBT,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
            )
        }
        targetAccount != null -> draft.copy(
            autoIncrementMonthlyInterest = if (draft.simpleFinAccountId.isNullOrBlank()) draft.autoIncrementMonthlyInterest else false,
            notes = draft.notes.ifBlank { targetAccount.notes },
            availableCreditCents = draft.availableCreditCents ?: targetAccount.availableBalanceCents,
            holdingsJson = draft.holdingsJson.ifBlank { targetAccount.holdingsJson },
            conflictExistingId = targetAccount.id,
            conflictExistingName = targetAccount.name,
            conflictExistingKind = MergeTargetKind.BANK_ACCOUNT,
            conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
        )
        else -> draft.copy(
            autoIncrementMonthlyInterest = if (draft.simpleFinAccountId.isNullOrBlank()) draft.autoIncrementMonthlyInterest else false,
            conflictExistingId = null,
            conflictExistingName = null,
            conflictExistingKind = null,
            conflictResolution = ConflictResolutionMode.ADD_AS_NEW
        )
    }

    /**
     * Reclassifies an [ImportAccountDraft] into an [ImportDebtDraft] while preserving SimpleFIN link,
     * holdings, transactions JSON, and immediately re-checking conflicts against [existingDebts].
     */
    fun reclassifyAccountDraftToDebt(
        accountDraft: ImportAccountDraft,
        targetDebtType: DebtAccountType,
        existingDebts: List<DebtEntity> = emptyList()
    ): ImportDebtDraft {
        val existingBySfin = existingDebts.mapNotNull { d -> d.simpleFinAccountId?.let { it to d } }.toMap()
        val existingByName = existingDebts.associateBy { normalizeName(it.name) }
        val explicitDebtConflict = if (accountDraft.conflictExistingKind == MergeTargetKind.DEBT && accountDraft.conflictExistingId != null) {
            existingDebts.find { it.id == accountDraft.conflictExistingId }
        } else {
            null
        }
        val conflict = explicitDebtConflict
            ?: accountDraft.simpleFinAccountId?.let { existingBySfin[it] }
            ?: existingByName[normalizeName(accountDraft.name)]
        val preserveCrossBankConflict = conflict == null &&
            accountDraft.conflictExistingId != null &&
            (accountDraft.conflictExistingKind == null || accountDraft.conflictExistingKind == MergeTargetKind.BANK_ACCOUNT)
        val absBal = abs(accountDraft.balanceCents)
        val resolvedOriginal = if (targetDebtType == DebtAccountType.CREDIT_CARD) {
            0L
        } else {
            max(conflict?.originalBalanceCents ?: absBal, absBal)
        }
        return ImportDebtDraft(
            key = "reclass_debt_${accountDraft.key}",
            selected = accountDraft.selected,
            name = accountDraft.name,
            debtType = targetDebtType,
            currentBalanceCents = absBal,
            originalBalanceCents = resolvedOriginal,
            aprBasisPoints = conflict?.aprBasisPoints ?: 0,
            minimumPaymentCents = conflict?.minimumPaymentCents ?: 0L,
            dueDayOfMonth = conflict?.dueDayOfMonth ?: 1,
            autoIncrementMonthlyInterest = if (accountDraft.simpleFinAccountId.isNullOrBlank()) {
                conflict?.autoIncrementMonthlyInterest ?: false
            } else {
                false
            },
            interestDayOfMonth = conflict?.interestDayOfMonth ?: 1,
            notes = accountDraft.notes,
            simpleFinAccountId = accountDraft.simpleFinAccountId,
            availableCreditCents = accountDraft.availableBalanceCents ?: conflict?.availableCreditCents,
            holdingsJson = accountDraft.holdingsJson,
            priorityRank = conflict?.priorityRank ?: 0,
            simpleFinTransactionsJson = accountDraft.simpleFinTransactionsJson,
            conflictExistingId = conflict?.id ?: if (preserveCrossBankConflict) accountDraft.conflictExistingId else null,
            conflictExistingName = conflict?.name ?: if (preserveCrossBankConflict) accountDraft.conflictExistingName else null,
            conflictExistingKind = when {
                conflict != null -> MergeTargetKind.DEBT
                preserveCrossBankConflict -> MergeTargetKind.BANK_ACCOUNT
                else -> null
            },
            conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
        )
    }

    /**
     * Reclassifies an [ImportDebtDraft] into an [ImportAccountDraft] while preserving SimpleFIN link,
     * holdings, transactions JSON, and immediately re-checking conflicts against [existingAccounts].
     */
    fun reclassifyDebtDraftToAccount(
        debtDraft: ImportDebtDraft,
        targetAccountType: BankAccountType,
        existingAccounts: List<BankAccountEntity> = emptyList()
    ): ImportAccountDraft {
        val existingBySfin = existingAccounts.mapNotNull { a -> a.simpleFinAccountId?.let { it to a } }.toMap()
        val existingByName = existingAccounts.associateBy { normalizeName(it.name) }
        val explicitBankConflict = if (debtDraft.conflictExistingKind == MergeTargetKind.BANK_ACCOUNT && debtDraft.conflictExistingId != null) {
            existingAccounts.find { it.id == debtDraft.conflictExistingId }
        } else {
            null
        }
        val conflict = explicitBankConflict
            ?: debtDraft.simpleFinAccountId?.let { existingBySfin[it] }
            ?: existingByName[normalizeName(debtDraft.name)]
        val preserveCrossDebtConflict = conflict == null &&
            debtDraft.conflictExistingId != null &&
            (debtDraft.conflictExistingKind == null || debtDraft.conflictExistingKind == MergeTargetKind.DEBT)
        return ImportAccountDraft(
            key = "reclass_acct_${debtDraft.key}",
            selected = debtDraft.selected,
            name = debtDraft.name,
            type = targetAccountType,
            balanceCents = debtDraft.currentBalanceCents,
            isDefaultForBills = conflict?.isDefaultForBills ?: false,
            notes = debtDraft.notes,
            simpleFinAccountId = debtDraft.simpleFinAccountId,
            availableBalanceCents = debtDraft.availableCreditCents ?: conflict?.availableBalanceCents,
            holdingsJson = debtDraft.holdingsJson,
            simpleFinTransactionsJson = debtDraft.simpleFinTransactionsJson,
            conflictExistingId = conflict?.id ?: if (preserveCrossDebtConflict) debtDraft.conflictExistingId else null,
            conflictExistingName = conflict?.name ?: if (preserveCrossDebtConflict) debtDraft.conflictExistingName else null,
            conflictExistingKind = when {
                conflict != null -> MergeTargetKind.BANK_ACCOUNT
                preserveCrossDebtConflict -> MergeTargetKind.DEBT
                else -> null
            },
            conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING
        )
    }

    private val CATEGORY_RULES: List<Pair<String, List<String>>> = listOf(
        "Housing" to listOf("rent", "mortgage", "hoa", "apartment", "property"),
        "Utilities" to listOf("electric", "power", "water", "gas", "internet", "comcast", "xfinity", "verizon", "att", "t mobile", "tmobile", "utility"),
        "Subscriptions" to listOf("netflix", "spotify", "hulu", "disney", "apple", "prime", "youtube", "hbo", "max", "icloud", "patreon", "gym", "fitness"),
        "Insurance" to listOf("geico", "progressive", "state farm", "allstate", "usaa", "insurance"),
        "Groceries" to listOf("grocery", "kroger", "walmart", "target", "costco", "aldi", "trader joe", "whole foods", "publix"),
        "Auto" to listOf("shell", "chevron", "exxon", "bp ", "auto", "toyota", "honda", "ford"),
        "Healthcare" to listOf("medical", "dental", "pharmacy", "cvs", "walgreens", "doctor", "health")
    )

    private fun inferCategoryFromLabel(normLabel: String): String =
        CATEGORY_RULES.firstOrNull { (_, keywords) -> keywords.any { normLabel.contains(it) } }?.first
            ?: "Recurring"

    fun buildAccountDisplayName(account: SimpleFinAccount, orgNameOverride: String = ""): String {
        val rawName = account.name.trim()
        val orgName = orgNameOverride.ifBlank { account.org?.name?.trim().orEmpty() }
        return when {
            rawName.isBlank() && orgName.isNotBlank() -> orgName
            rawName.isBlank() -> "SimpleFIN Account"
            orgName.isNotBlank() && !rawName.contains(orgName, ignoreCase = true) && rawName.length < 22 ->
                "$orgName $rawName"
            else -> rawName
        }
    }

    internal fun cleanMerchantTitle(raw: String): String {
        var cleaned = raw.trim()
            .replace(MERCHANT_PREFIX_REGEX, "")
            .replace(HASH_DIGITS_REGEX, "")
            .replace(LONG_DIGITS_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim(' ', '-', '*', '/')
        if (cleaned.length > 36) cleaned = cleaned.take(36).trim()
        if (cleaned.isNotEmpty() && cleaned == cleaned.uppercase(Locale.US)) {
            cleaned = cleaned.lowercase(Locale.US).split(" ").joinToString(" ") { word ->
                word.replaceFirstChar { it.titlecase(Locale.US) }
            }
        }
        return cleaned.ifBlank { raw.trim().take(32) }
    }

    private fun normalizeMerchantKey(title: String): String {
        return title.lowercase(Locale.US)
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(WHITESPACE_SPLIT_REGEX, " ")
            .trim()
    }

    private fun normalizeName(value: String): String = Formatters.normalizeName(value)

    private fun extractTokens(text: String): Set<String> {
        return text.lowercase(Locale.US)
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .split(WHITESPACE_SPLIT_REGEX)
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()
    }
}

data class SelectedSimpleFinItem(
    val externalTransactionId: String?,
    val label: String,
    /** Positive = cash in (deposit/income), Negative = cash out (charge/bill/payment). */
    val signedCashImpactCents: Long,
    val date: LocalDate,
    val isPending: Boolean = false,
    val isFromDebtAccount: Boolean = false,
    val isDebtPayment: Boolean = false,
    val accountOrDebtName: String = ""
)

