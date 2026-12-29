package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.ImportAccountDraft
import com.danielsapps.budget1337.export.ImportDebtDraft
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.sync.SimpleFinAccount
import com.danielsapps.budget1337.sync.SimpleFinAccountKind
import com.danielsapps.budget1337.sync.SimpleFinAccountSet
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinHolding
import com.danielsapps.budget1337.sync.SimpleFinMapper
import com.danielsapps.budget1337.sync.SimpleFinOrg
import com.danielsapps.budget1337.sync.SimpleFinTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64

class SimpleFinTest {

    @Test
    fun setupTokenDecoding_decodesValidHttpsClaimUrlAndRejectsNonHttps() {
        val claimUrl = "https://beta-bridge.simplefin.org/simplefin/claim/demo-token-123"
        val token = Base64.getEncoder().encodeToString(claimUrl.toByteArray(Charsets.UTF_8))

        val decoded = SimpleFinClient.decodeSetupTokenToClaimUrl(token).getOrThrow()
        assertEquals(claimUrl, decoded)

        val httpToken = Base64.getEncoder().encodeToString("http://insecure.example/claim".toByteArray())
        assertTrue(SimpleFinClient.decodeSetupTokenToClaimUrl(httpToken).isFailure)
    }

    @Test
    fun parseAccessUrl_splitsEndpointAndBuildsBasicAuthHeader() {
        val accessUrl = "https://alice:s3cr3t@beta-bridge.simplefin.org/simplefin"
        assertTrue(SimpleFinClient.isDirectAccessUrl(accessUrl))
        assertFalse(SimpleFinClient.isDirectAccessUrl("not-a-url"))

        val parsed = SimpleFinClient.parseAccessUrl(accessUrl).getOrThrow()
        assertEquals("https://beta-bridge.simplefin.org/simplefin", parsed.baseEndpointUrl)
        val expectedAuth = "Basic " + Base64.getEncoder().encodeToString("alice:s3cr3t".toByteArray(Charsets.UTF_8))
        assertEquals(expectedAuth, parsed.basicAuthHeader)
    }

    @Test
    fun parseAmountToCents_handlesFallbackAndOptionalNulls() {
        assertEquals(123_456L, SimpleFinClient.parseAmountToCents("1234.56"))
        assertEquals(-45_000L, SimpleFinClient.parseAmountToCents("-450.00"))
        assertEquals(0L, SimpleFinClient.parseAmountToCents("invalid"))
        assertNull(SimpleFinClient.parseOptionalAmountToCents(""))
        assertNull(SimpleFinClient.parseOptionalAmountToCents(null))
    }

    @Test
    fun parseAccountSetJson_deserializesAccountsAndTransactions() {
        val payload = """
            {
              "errors": [],
              "accounts": [
                {
                  "org": {"name": "Chase Bank", "domain": "chase.com"},
                  "id": "ACT-1",
                  "name": "Total Checking",
                  "currency": "USD",
                  "balance": "2450.75",
                  "balance-date": 1730000000,
                  "transactions": [
                    {
                      "id": "TX-1",
                      "posted": 1730000000,
                      "amount": "-85.00",
                      "description": "COMCAST XFINITY",
                      "pending": false
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val set = SimpleFinClient.parseAccountSetJson(payload).getOrThrow()
        assertEquals(1, set.accounts.size)
        assertEquals("ACT-1", set.accounts[0].id)
        assertEquals(245_075L, SimpleFinClient.parseAmountToCents(set.accounts[0].balance))
        assertEquals(1, set.accounts[0].transactions.size)
        assertFalse(set.accounts[0].transactions[0].pending)
    }

    @Test
    fun toImportReviewDraft_detectsAccountsDebtsAndRecurringBills() {
        val zone = ZoneOffset.UTC
        val sep15 = LocalDate.of(2026, 9, 15).atStartOfDay(zone).toEpochSecond()
        val oct15 = LocalDate.of(2026, 10, 15).atStartOfDay(zone).toEpochSecond()
        val nov15 = LocalDate.of(2026, 11, 15).atStartOfDay(zone).toEpochSecond()

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Chase"),
                    id = "ACC-CHK",
                    name = "Total Checking",
                    balance = "3200.00",
                    transactions = listOf(
                        SimpleFinTransaction(id = "t1", posted = sep15, amount = "-79.99", description = "XFINITY INTERNET"),
                        SimpleFinTransaction(id = "t2", posted = oct15, amount = "-79.99", description = "XFINITY INTERNET"),
                        SimpleFinTransaction(id = "t3", posted = nov15, amount = "-79.99", description = "XFINITY INTERNET")
                    )
                ),
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Amex"),
                    id = "ACC-CC",
                    name = "Blue Cash Card",
                    balance = "-640.25"
                )
            )
        )

        val draft = SimpleFinMapper.toImportReviewDraft(
            accountSet = accountSet,
            zoneId = zone
        )

        assertEquals(1, draft.accounts.size)
        assertEquals(320_000L, draft.accounts.first().balanceCents)
        assertEquals(1, draft.debts.size)
        assertEquals(64_025L, draft.debts.first().currentBalanceCents)
        assertEquals(0L, draft.debts.first().originalBalanceCents)
        assertTrue(draft.items.any { it.title.contains("Xfinity", ignoreCase = true) && it.amountCents == 7_999L })
    }

    @Test
    fun findTransactionMatches_matchesPostedOnlyEnforcesOneToOneAndAvoidsFalsePositives() {
        val zone = ZoneOffset.UTC
        val dueDate = LocalDate.of(2026, 11, 15)
        val postedEpoch = LocalDate.of(2026, 11, 16).atStartOfDay(zone).toEpochSecond()

        val internetBill = BudgetItemEntity(
            id = 10L,
            title = "Xfinity Internet",
            amountCents = 8_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 15,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay(),
            linkedAccountId = 1L
        )
        val unrelatedBill = BudgetItemEntity(
            id = 11L,
            title = "Water Utility",
            amountCents = 8_500L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 15,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay(),
            linkedAccountId = 99L // Different unlinked account
        )

        val occInternet = ScheduledOccurrence(
            item = internetBill,
            date = dueDate,
            amountCents = 8_000L,
            isCompleted = false,
            isSkipped = false,
            record = null
        )
        val occWater = ScheduledOccurrence(
            item = unrelatedBill,
            date = dueDate,
            amountCents = 8_500L,
            isCompleted = false,
            isSkipped = false,
            record = null
        )

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    id = "SF-CHK-1",
                    name = "Checking",
                    balance = "2000.00",
                    transactions = listOf(
                        // Should match internetBill
                        SimpleFinTransaction(
                            id = "TX-POSTED",
                            posted = postedEpoch,
                            amount = "-79.99",
                            description = "COMCAST XFINITY INTERNET",
                            pending = false
                        ),
                        // Pending tx must be ignored even if exact match
                        SimpleFinTransaction(
                            id = "TX-PENDING",
                            posted = postedEpoch,
                            amount = "-85.00",
                            description = "WATER UTILITY BILL",
                            pending = true
                        ),
                        // Unrelated merchant & different account & >$1 diff => must not match
                        SimpleFinTransaction(
                            id = "TX-GROCERY",
                            posted = postedEpoch,
                            amount = "-82.50",
                            description = "TRADER JOES #104",
                            pending = false
                        )
                    )
                )
            )
        )

        val matches = SimpleFinMapper.findTransactionMatches(
            accountSet = accountSet,
            unpaidOccurrences = listOf(occInternet, occWater),
            linkedAccountIdBySimpleFinId = mapOf("SF-CHK-1" to 1L),
            linkedDebtIdBySimpleFinId = emptyMap(),
            zoneId = zone
        )

        assertEquals(1, matches.size)
        assertEquals("TX-POSTED", matches.first().transaction.id)
        assertEquals(10L, matches.first().occurrence.item.id)
        assertEquals(7_999L, matches.first().transactionAmountCents)

        // Already matched externalTransactionId should not match again
        val secondPass = SimpleFinMapper.findTransactionMatches(
            accountSet = accountSet,
            unpaidOccurrences = listOf(occInternet, occWater),
            linkedAccountIdBySimpleFinId = mapOf("SF-CHK-1" to 1L),
            linkedDebtIdBySimpleFinId = emptyMap(),
            alreadyMatchedExternalTxIds = setOf("TX-POSTED"),
            zoneId = zone
        )
        assertTrue(secondPass.isEmpty())
    }

    @Test
    fun parseAccountSetJson_supportsV2ConnectionsErrlistHoldingsAndExtra() {
        val payload = """
            {
              "errlist": ["Partial timeout on 1 institution"],
              "connections": [
                {
                  "conn_id": "CONN-FID",
                  "name": "Fidelity",
                  "org_name": "Fidelity Investments"
                }
              ],
              "accounts": [
                {
                  "conn_id": "CONN-FID",
                  "id": "ACT-INV-1",
                  "name": "Individual Brokerage",
                  "currency": "USD",
                  "balance": "28400.00",
                  "available-balance": "1250.50",
                  "balance-date": 1730000000,
                  "extra": {"account-type": "investment"},
                  "holdings": [
                    {
                      "id": "H-1",
                      "symbol": "VTI",
                      "description": "Vanguard Total Stock Market ETF",
                      "shares": "100.5",
                      "market_value": "28400.00",
                      "cost_basis": "21000.00"
                    },
                    {
                      "id": "H-2",
                      "symbol": "QQQ",
                      "shares": "10",
                      "market-value": "5000.00",
                      "cost-basis": "4200.00"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val set = SimpleFinClient.parseAccountSetJson(payload).getOrThrow()
        assertEquals(1, set.allErrors.size)
        assertEquals(1, set.accounts.size)
        val acct = set.accounts.first()
        assertEquals("Fidelity Investments", set.orgNameFor(acct))
        assertEquals(125_050L, SimpleFinClient.parseOptionalAmountToCents(acct.availableBalance))
        assertEquals(2, acct.holdings.size)
        val snakeHolding = acct.holdings.first { it.id == "H-1" }
        assertEquals("VTI", snakeHolding.symbol)
        assertEquals("28400.00", snakeHolding.effectiveMarketValue)
        assertEquals("21000.00", snakeHolding.effectiveCostBasis)
        val hyphenHolding = acct.holdings.first { it.id == "H-2" }
        assertEquals("5000.00", hyphenHolding.effectiveMarketValue)
        assertEquals("4200.00", hyphenHolding.effectiveCostBasis)
        assertEquals(SimpleFinAccountKind.INVESTMENT, SimpleFinMapper.classifyAccount(acct))
    }

    @Test
    fun classifyAllSimpleFinAccountAndDebtTypes() {
        assertEquals(
            SimpleFinAccountKind.CHECKING,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "1", name = "Everyday Checking", balance = "1200.00"))
        )
        assertEquals(
            SimpleFinAccountKind.CASH,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "2", name = "Apple Cash Wallet", balance = "250.00"))
        )
        assertEquals(
            SimpleFinAccountKind.SAVINGS,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "3", name = "High Yield Savings", balance = "8500.00"))
        )
        assertEquals(
            SimpleFinAccountKind.MONEY_MARKET,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "4", name = "Ally Money Market", balance = "15000.00"))
        )
        assertEquals(
            SimpleFinAccountKind.CD,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "5", name = "12-Month Certificate of Deposit", balance = "5000.00"))
        )
        assertEquals(
            SimpleFinAccountKind.HSA,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "6", name = "HealthEquity HSA", balance = "4200.00"))
        )
        assertEquals(
            SimpleFinAccountKind.INVESTMENT,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "7", name = "Fidelity Brokerage", balance = "25000.00"))
        )
        assertEquals(
            SimpleFinAccountKind.RETIREMENT,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "8", name = "Vanguard Roth IRA", balance = "48000.00"))
        )
        assertEquals(
            SimpleFinAccountKind.DEBT,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "9", name = "30-Year Home Mortgage", balance = "-320000.00"))
        )
        assertEquals(
            SimpleFinAccountKind.DEBT,
            SimpleFinMapper.classifyAccount(SimpleFinAccount(id = "10", name = "Account 9999", balance = "-500.00"))
        )

        assertEquals(
            DebtAccountType.CREDIT_CARD,
            SimpleFinMapper.classifyDebtSubtype(SimpleFinAccount(id = "d1", name = "Chase Sapphire Visa", balance = "-900.00"))
        )
        assertEquals(
            DebtAccountType.LINE_OF_CREDIT,
            SimpleFinMapper.classifyDebtSubtype(SimpleFinAccount(id = "d2", name = "Home Equity Line HELOC", balance = "-12000.00"))
        )
        assertEquals(
            DebtAccountType.LOAN,
            SimpleFinMapper.classifyDebtSubtype(SimpleFinAccount(id = "d3", name = "Honda Auto Loan", balance = "-14500.00"))
        )
        assertEquals(
            DebtAccountType.MORTGAGE,
            SimpleFinMapper.classifyDebtSubtype(SimpleFinAccount(id = "d4", name = "Rocket Mortgage", balance = "-290000.00"))
        )
    }

    @Test
    fun toImportReviewDraft_skipsBrokerageTradeNoiseAndPreservesHoldings() {
        val zone = ZoneOffset.UTC
        val sep15 = LocalDate.of(2026, 9, 15).atStartOfDay(zone).toEpochSecond()
        val oct15 = LocalDate.of(2026, 10, 15).atStartOfDay(zone).toEpochSecond()
        val nov15 = LocalDate.of(2026, 11, 15).atStartOfDay(zone).toEpochSecond()

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Vanguard"),
                    id = "ACC-INV",
                    name = "Vanguard Brokerage",
                    balance = "52000.00",
                    holdings = listOf(
                        SimpleFinHolding(
                            id = "h1",
                            symbol = "VTI",
                            shares = "200",
                            marketValue = "52000.00"
                        )
                    ),
                    transactions = listOf(
                        SimpleFinTransaction(id = "b1", posted = sep15, amount = "-500.00", description = "BUY VTI"),
                        SimpleFinTransaction(id = "b2", posted = oct15, amount = "-500.00", description = "BUY VTI"),
                        SimpleFinTransaction(id = "b3", posted = nov15, amount = "-500.00", description = "BUY VTI")
                    )
                )
            )
        )

        val draft = SimpleFinMapper.toImportReviewDraft(accountSet = accountSet, zoneId = zone)
        assertEquals(1, draft.accounts.size)
        assertEquals(BankAccountType.INVESTMENT, draft.accounts.first().type)
        assertTrue(draft.accounts.first().holdingsJson.contains("VTI"))
        assertTrue("Brokerage trades should not generate recurring bill drafts", draft.items.isEmpty())
    }

    @Test
    fun toImportReviewDraft_persistsIndividualItemsInDraftAndKeepsAccountTotalUnchanged() {
        val zone = ZoneOffset.UTC
        val nov10 = LocalDate.of(2026, 11, 10).atStartOfDay(zone).toEpochSecond()
        val nov12 = LocalDate.of(2026, 11, 12).atStartOfDay(zone).toEpochSecond()

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Chase"),
                    id = "ACC-CHK-2",
                    name = "Total Checking",
                    balance = "1500.00",
                    transactions = listOf(
                        SimpleFinTransaction(id = "tx-1", posted = nov10, amount = "-42.50", description = "TARGET #210", pending = false),
                        SimpleFinTransaction(id = "tx-2", posted = 0L, transactedAt = nov12, amount = "-18.75", description = "COFFEE SHOP", pending = true)
                    )
                )
            )
        )

        val draft = SimpleFinMapper.toImportReviewDraft(accountSet = accountSet, zoneId = zone)
        assertEquals(1, draft.accounts.size)
        // Strict total-only invariant: account balance stays exact SimpleFIN reported total ($1,500.00)
        assertEquals(150_000L, draft.accounts.first().balanceCents)
        // Individual transactions (posted + pending) are preserved in draft JSON for inspection & persistence
        val persistedTxs = SimpleFinClient.decodeTransactionsJson(draft.accounts.first().simpleFinTransactionsJson)
        assertEquals(2, persistedTxs.size)
        assertTrue(persistedTxs.any { it.id == "tx-1" && !it.pending })
        assertTrue(persistedTxs.any { it.id == "tx-2" && it.pending })
    }

    @Test
    fun buildDraftsFromSelectedTransactions_groupsAndInfersRecurrenceAndKind() {
        val selected = listOf(
            SelectedSimpleFinItem(
                label = "COMCAST XFINITY #8832",
                signedCashImpactCents = -7_999L,
                date = LocalDate.of(2026, 10, 15),
                accountOrDebtName = "Main Checking",
                isFromDebtAccount = false,
                externalTransactionId = "tx-x1",
                isPending = false
            ),
            SelectedSimpleFinItem(
                label = "COMCAST XFINITY #8832",
                signedCashImpactCents = -7_999L,
                date = LocalDate.of(2026, 11, 15),
                accountOrDebtName = "Main Checking",
                isFromDebtAccount = false,
                externalTransactionId = "tx-x2",
                isPending = false
            ),
            SelectedSimpleFinItem(
                label = "ACME CORP PAYROLL DIRECT DEP",
                signedCashImpactCents = 240_000L,
                date = LocalDate.of(2026, 11, 13),
                accountOrDebtName = "Main Checking",
                isFromDebtAccount = false,
                externalTransactionId = "tx-p1",
                isPending = false
            ),
            SelectedSimpleFinItem(
                label = "AUTOPAY PAYMENT THANK YOU",
                signedCashImpactCents = -35_000L,
                date = LocalDate.of(2026, 11, 18),
                accountOrDebtName = "Chase Sapphire",
                isFromDebtAccount = true,
                isDebtPayment = true,
                externalTransactionId = "tx-d1",
                isPending = false
            )
        )

        val drafts = SimpleFinMapper.buildDraftsFromSelectedTransactions(selected)
        assertEquals(3, drafts.size)

        val xfinity = drafts.first { it.title.contains("Xfinity", ignoreCase = true) }
        assertEquals(ItemKind.BILL, xfinity.kind)
        assertEquals(7_999L, xfinity.amountCents)
        assertEquals(RecurrenceFrequency.MONTHLY, xfinity.frequency)
        assertEquals("Main Checking", xfinity.linkedAccountName)
        assertEquals("tx-x2", xfinity.matchedExternalTransactionId)

        val payroll = drafts.first { it.kind == ItemKind.PAYROLL }
        assertEquals(240_000L, payroll.amountCents)

        val debtPay = drafts.first { it.kind == ItemKind.DEBT_PAYMENT }
        assertEquals(35_000L, debtPay.amountCents)
        assertEquals("Chase Sapphire", debtPay.linkedDebtName)
    }

    @Test
    fun reclassifyDrafts_preservesSimpleFinMetadataAndRematchesConflicts() {
        val existingDebt = DebtEntity(
            id = 55L,
            name = "Misclassified Card",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 200_000L,
            currentBalanceCents = 150_000L,
            aprBasisPoints = 2299,
            simpleFinAccountId = "SF-99"
        )
        val existingAccount = BankAccountEntity(
            id = 77L,
            name = "Misclassified Card",
            type = BankAccountType.CHECKING,
            balanceCents = 150_000L,
            simpleFinAccountId = "SF-99"
        )

        val accountDraft = ImportAccountDraft(
            key = "acc_1",
            name = "Misclassified Card",
            type = BankAccountType.CHECKING,
            balanceCents = 140_000L,
            simpleFinAccountId = "SF-99",
            simpleFinTransactionsJson = """[{"id":"t1","posted":1730000000,"amount":"-25.00","description":"STORE"}]"""
        )

        val asDebt = SimpleFinMapper.reclassifyAccountDraftToDebt(
            accountDraft = accountDraft,
            targetDebtType = DebtAccountType.CREDIT_CARD,
            existingDebts = listOf(existingDebt)
        )
        assertEquals(DebtAccountType.CREDIT_CARD, asDebt.debtType)
        assertEquals("SF-99", asDebt.simpleFinAccountId)
        assertEquals(55L, asDebt.conflictExistingId)
        assertEquals(2299, asDebt.aprBasisPoints)
        assertEquals(accountDraft.simpleFinTransactionsJson, asDebt.simpleFinTransactionsJson)

        val backToAccount = SimpleFinMapper.reclassifyDebtDraftToAccount(
            debtDraft = asDebt,
            targetAccountType = BankAccountType.SAVINGS,
            existingAccounts = listOf(existingAccount)
        )
        assertEquals(BankAccountType.SAVINGS, backToAccount.type)
        assertEquals("SF-99", backToAccount.simpleFinAccountId)
        assertEquals(77L, backToAccount.conflictExistingId)
        assertEquals(accountDraft.simpleFinTransactionsJson, backToAccount.simpleFinTransactionsJson)
    }

    @Test
    fun toImportReviewDraft_preservesSingleDefaultForBillsWhenExistingDefaultPresent() {
        val existingDefault = BankAccountEntity(
            id = 1L,
            name = "Existing Primary Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 400_000L,
            isDefaultForBills = true
        )
        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Chase"),
                    id = "SF-NEW-CHK-1",
                    name = "New Checking 1",
                    balance = "1200.00"
                ),
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Ally"),
                    id = "SF-NEW-CHK-2",
                    name = "New Checking 2",
                    balance = "800.00"
                )
            )
        )

        val withExisting = SimpleFinMapper.toImportReviewDraft(
            accountSet = accountSet,
            existingAccounts = listOf(existingDefault),
            zoneId = ZoneOffset.UTC
        )
        assertTrue(
            "Should not mark newly imported checking accounts as default when one already exists",
            withExisting.accounts.none { it.isDefaultForBills }
        )

        val withoutExisting = SimpleFinMapper.toImportReviewDraft(
            accountSet = accountSet,
            existingAccounts = emptyList(),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(
            "Exactly one checking account should be marked default when none exist",
            1,
            withoutExisting.accounts.count { it.isDefaultForBills }
        )
    }

    @Test
    fun toImportReviewDraft_onlyUnlinkedAccountsFiltersLinkedAndSkipsRecurring() {
        val zone = ZoneOffset.UTC
        val sep15 = LocalDate.of(2026, 9, 15).atStartOfDay(zone).toEpochSecond()
        val oct15 = LocalDate.of(2026, 10, 15).atStartOfDay(zone).toEpochSecond()
        val nov15 = LocalDate.of(2026, 11, 15).atStartOfDay(zone).toEpochSecond()

        val linkedChecking = BankAccountEntity(
            id = 1L,
            name = "Total Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 250_000L,
            simpleFinAccountId = "SF-LINKED-CHK"
        )
        val linkedCard = DebtEntity(
            id = 2L,
            name = "Sapphire Visa",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 50_000L,
            simpleFinAccountId = "SF-LINKED-CC"
        )

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    id = "SF-LINKED-CHK",
                    name = "Total Checking",
                    balance = "2600.00",
                    transactions = listOf(
                        SimpleFinTransaction(id = "t1", posted = sep15, amount = "-50.00", description = "NETFLIX"),
                        SimpleFinTransaction(id = "t2", posted = oct15, amount = "-50.00", description = "NETFLIX"),
                        SimpleFinTransaction(id = "t3", posted = nov15, amount = "-50.00", description = "NETFLIX")
                    )
                ),
                SimpleFinAccount(
                    id = "SF-LINKED-CC",
                    name = "Sapphire Visa",
                    balance = "-450.00"
                ),
                SimpleFinAccount(
                    id = "SF-NEW-SAV",
                    name = "High Yield Savings",
                    balance = "8500.00"
                ),
                SimpleFinAccount(
                    id = "SF-NEW-CC",
                    name = "Freedom Unlimited Card",
                    balance = "-320.50"
                )
            )
        )

        val draft = SimpleFinMapper.toImportReviewDraft(
            accountSet = accountSet,
            existingAccounts = listOf(linkedChecking),
            existingDebts = listOf(linkedCard),
            zoneId = zone,
            onlyUnlinkedAccounts = true
        )

        assertEquals("New SimpleFIN Accounts", draft.sourceLabel)
        assertEquals(listOf("SF-NEW-SAV"), draft.accounts.map { it.simpleFinAccountId })
        assertEquals(listOf("SF-NEW-CC"), draft.debts.map { it.simpleFinAccountId })
        assertEquals(0L, draft.debts.single().originalBalanceCents)
        assertTrue("Checking for new accounts should skip recurring bill detection", draft.items.isEmpty())
    }

    @Test
    fun toImportReviewDraft_onConflictKeepsSimpleFinValuesAndDisablesAutoInterest() {
        val existingChecking = BankAccountEntity(
            id = 10L,
            name = "chase total checking",
            type = BankAccountType.SAVINGS, // conflicting type
            balanceCents = 100_000L, // stale manual balance
            availableBalanceCents = 90_000L,
            isDefaultForBills = true,
            notes = "Local note"
        )
        val existingCard = DebtEntity(
            id = 20L,
            name = "amex blue cash card",
            debtType = DebtAccountType.LOAN, // conflicting subtype
            originalBalanceCents = 120_000L,
            currentBalanceCents = 50_000L, // stale manual balance
            aprBasisPoints = 2399,
            minimumPaymentCents = 4_500L,
            dueDayOfMonth = 18,
            autoIncrementMonthlyInterest = true, // must be forced false for SimpleFIN
            priorityRank = 2,
            notes = "Local debt note"
        )

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Chase"),
                    id = "SF-CHK-CONFLICT",
                    name = "Total Checking",
                    balance = "2750.40",
                    availableBalance = "2700.00"
                ),
                SimpleFinAccount(
                    org = SimpleFinOrg(name = "Amex"),
                    id = "SF-CC-CONFLICT",
                    name = "Blue Cash Card",
                    balance = "-845.10",
                    availableBalance = "4154.90"
                )
            )
        )

        val draft = SimpleFinMapper.toImportReviewDraft(
            accountSet = accountSet,
            existingAccounts = listOf(existingChecking),
            existingDebts = listOf(existingCard),
            zoneId = ZoneOffset.UTC
        )

        val accDraft = draft.accounts.single()
        assertEquals(10L, accDraft.conflictExistingId)
        assertEquals(MergeTargetKind.BANK_ACCOUNT, accDraft.conflictExistingKind)
        assertEquals(ConflictResolutionMode.OVERWRITE_EXISTING, accDraft.conflictResolution)
        // SimpleFIN wins on conflicting values
        assertEquals("Chase Total Checking", accDraft.name)
        assertEquals(BankAccountType.CHECKING, accDraft.type)
        assertEquals(275_040L, accDraft.balanceCents)
        assertEquals(270_000L, accDraft.availableBalanceCents)
        assertEquals("Chase", accDraft.notes)
        // Non-conflicting local metadata preserved
        assertTrue(accDraft.isDefaultForBills)

        val debtDraft = draft.debts.single()
        assertEquals(20L, debtDraft.conflictExistingId)
        assertEquals(MergeTargetKind.DEBT, debtDraft.conflictExistingKind)
        assertEquals(ConflictResolutionMode.OVERWRITE_EXISTING, debtDraft.conflictResolution)
        // SimpleFIN wins on conflicting values
        assertEquals("Amex Blue Cash Card", debtDraft.name)
        assertEquals(DebtAccountType.CREDIT_CARD, debtDraft.debtType)
        assertEquals(84_510L, debtDraft.currentBalanceCents)
        assertEquals(415_490L, debtDraft.availableCreditCents)
        assertEquals("Amex", debtDraft.notes)
        // Auto-interest forced off for SimpleFIN
        assertFalse(debtDraft.autoIncrementMonthlyInterest)
        // Non-conflicting local debt settings preserved
        assertEquals(2399, debtDraft.aprBasisPoints)
        assertEquals(4_500L, debtDraft.minimumPaymentCents)
        assertEquals(18, debtDraft.dueDayOfMonth)
    }

    @Test
    fun associateAccountAndDebtDraftsWithExisting_supportsSameAndCrossTableMergeAndClear() {
        val manualChecking = BankAccountEntity(
            id = 5L,
            name = "My Local Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 111_100L,
            isDefaultForBills = true,
            notes = "Manual checking note"
        )
        val manualCard = DebtEntity(
            id = 8L,
            name = "My Local Visa",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 33_300L,
            aprBasisPoints = 1999,
            minimumPaymentCents = 3_500L,
            dueDayOfMonth = 22,
            autoIncrementMonthlyInterest = true,
            notes = "Manual card note"
        )

        val sfAccountDraft = ImportAccountDraft(
            key = "sf_acc_1",
            name = "Chase — Checking 1234",
            type = BankAccountType.CHECKING,
            balanceCents = 222_200L,
            notes = "Synced via SimpleFIN (Chase)",
            simpleFinAccountId = "SF-1"
        )
        // Associate SimpleFIN bank draft with manual bank account
        val linkedSame = SimpleFinMapper.associateAccountDraftWithExisting(
            draft = sfAccountDraft,
            targetAccount = manualChecking,
            targetDebt = null
        )
        assertEquals(5L, linkedSame.conflictExistingId)
        assertEquals(MergeTargetKind.BANK_ACCOUNT, linkedSame.conflictExistingKind)
        assertEquals(ConflictResolutionMode.OVERWRITE_EXISTING, linkedSame.conflictResolution)
        assertEquals("Chase — Checking 1234", linkedSame.name)
        assertEquals(222_200L, linkedSame.balanceCents)
        assertTrue(linkedSame.isDefaultForBills)

        // Associate SimpleFIN bank draft cross-table with manual debt
        val linkedCross = SimpleFinMapper.associateAccountDraftWithExisting(
            draft = sfAccountDraft,
            targetAccount = null,
            targetDebt = manualCard
        )
        assertEquals(8L, linkedCross.conflictExistingId)
        assertEquals(MergeTargetKind.DEBT, linkedCross.conflictExistingKind)
        assertEquals("My Local Visa", linkedCross.conflictExistingName)
        assertEquals(222_200L, linkedCross.balanceCents)

        // Clear association
        val clearedAcc = SimpleFinMapper.associateAccountDraftWithExisting(
            draft = linkedCross,
            targetAccount = null,
            targetDebt = null
        )
        assertNull(clearedAcc.conflictExistingId)
        assertNull(clearedAcc.conflictExistingKind)
        assertEquals(ConflictResolutionMode.ADD_AS_NEW, clearedAcc.conflictResolution)

        val sfDebtDraft = ImportDebtDraft(
            key = "sf_debt_1",
            name = "Chase — Sapphire 9876",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 77_700L,
            notes = "Synced via SimpleFIN (Chase)",
            simpleFinAccountId = "SF-2",
            autoIncrementMonthlyInterest = true
        )
        // Associate SimpleFIN debt draft with manual debt -> preserves APR/min/dueDay, forces auto-interest off, keeps SimpleFIN balance/name
        val linkedDebt = SimpleFinMapper.associateDebtDraftWithExisting(
            draft = sfDebtDraft,
            targetDebt = manualCard,
            targetAccount = null
        )
        assertEquals(8L, linkedDebt.conflictExistingId)
        assertEquals(MergeTargetKind.DEBT, linkedDebt.conflictExistingKind)
        assertEquals("Chase — Sapphire 9876", linkedDebt.name)
        assertEquals(77_700L, linkedDebt.currentBalanceCents)
        assertEquals(1999, linkedDebt.aprBasisPoints)
        assertEquals(3_500L, linkedDebt.minimumPaymentCents)
        assertEquals(22, linkedDebt.dueDayOfMonth)
        assertFalse(linkedDebt.autoIncrementMonthlyInterest)

        // Associate SimpleFIN debt draft cross-table with manual bank account
        val linkedDebtCross = SimpleFinMapper.associateDebtDraftWithExisting(
            draft = sfDebtDraft,
            targetDebt = null,
            targetAccount = manualChecking
        )
        assertEquals(5L, linkedDebtCross.conflictExistingId)
        assertEquals(MergeTargetKind.BANK_ACCOUNT, linkedDebtCross.conflictExistingKind)
        assertEquals("My Local Checking", linkedDebtCross.conflictExistingName)
        assertFalse(linkedDebtCross.autoIncrementMonthlyInterest)
    }
}
