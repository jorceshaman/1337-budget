package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.IdCountRow
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.repository.BudgetTxRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

/**
 * Shared builders, ZIP helpers, and lightweight in-memory fake DAOs for pure JVM unit tests.
 */
internal object TestFixtures {

    fun unzipEntriesToText(bytes: ByteArray): Map<String, String> {
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        return entries
    }

    fun biweeklyPayroll(
        id: Long = 1L,
        title: String = "Bi-Weekly Payroll",
        amountCents: Long = 200_000L,
        start: LocalDate = LocalDate.of(2026, 11, 6),
        linkedAccountId: Long? = null
    ) = BudgetItemEntity(
        id = id,
        title = title,
        amountCents = amountCents,
        kind = ItemKind.PAYROLL,
        frequency = RecurrenceFrequency.WEEKLY,
        interval = 2,
        dayOfWeek = start.dayOfWeek.value,
        startDateEpochDay = start.toEpochDay(),
        linkedAccountId = linkedAccountId
    )

    fun monthlyBill(
        id: Long = 2L,
        title: String = "Electric",
        amountCents: Long = 15_000L,
        dayOfMonth: Int = 15,
        start: LocalDate = LocalDate.of(2026, 9, 1),
        kind: ItemKind = ItemKind.BILL,
        linkedAccountId: Long? = null,
        linkedDebtId: Long? = null,
        linkedPromoId: Long? = null,
        paycheckSplitCount: Int = 0
    ) = BudgetItemEntity(
        id = id,
        title = title,
        amountCents = amountCents,
        kind = kind,
        frequency = RecurrenceFrequency.MONTHLY,
        scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
        dayOfMonth = dayOfMonth,
        startDateEpochDay = start.toEpochDay(),
        linkedAccountId = linkedAccountId,
        linkedDebtId = linkedDebtId,
        linkedPromoId = linkedPromoId,
        paycheckSplitCount = paycheckSplitCount
    )

    fun bankAccount(
        id: Long = 0L,
        name: String = "Main Checking",
        type: BankAccountType = BankAccountType.CHECKING,
        balanceCents: Long = 250_000L,
        availableBalanceCents: Long? = null,
        isDefaultForBills: Boolean = false,
        simpleFinAccountId: String? = null,
        notes: String = ""
    ) = BankAccountEntity(
        id = id,
        name = name,
        type = type,
        balanceCents = balanceCents,
        availableBalanceCents = availableBalanceCents,
        isDefaultForBills = isDefaultForBills,
        simpleFinAccountId = simpleFinAccountId,
        notes = notes
    )

    fun debt(
        id: Long = 0L,
        name: String = "Sapphire Visa",
        debtType: DebtAccountType = DebtAccountType.CREDIT_CARD,
        originalBalanceCents: Long = 0L,
        currentBalanceCents: Long = 150_000L,
        aprBasisPoints: Int = 2499,
        minimumPaymentCents: Long = 4_500L,
        dueDayOfMonth: Int = 1,
        autoIncrementMonthlyInterest: Boolean = false,
        priorityRank: Int = 0,
        simpleFinAccountId: String? = null,
        notes: String = ""
    ) = DebtEntity(
        id = id,
        name = name,
        debtType = debtType,
        originalBalanceCents = originalBalanceCents,
        currentBalanceCents = currentBalanceCents,
        aprBasisPoints = aprBasisPoints,
        minimumPaymentCents = minimumPaymentCents,
        dueDayOfMonth = dueDayOfMonth,
        autoIncrementMonthlyInterest = autoIncrementMonthlyInterest,
        priorityRank = priorityRank,
        simpleFinAccountId = simpleFinAccountId,
        notes = notes
    )

    fun savingsGoal(
        id: Long = 0L,
        name: String = "Emergency Fund",
        targetAmountCents: Long = 100_000L,
        savedAmountCents: Long = 0L,
        linkedAccountId: Long? = null,
        targetDate: LocalDate = LocalDate.of(2027, 6, 1)
    ) = SavingsGoalEntity(
        id = id,
        name = name,
        targetAmountCents = targetAmountCents,
        savedAmountCents = savedAmountCents,
        targetDateEpochDay = targetDate.toEpochDay(),
        linkedAccountId = linkedAccountId,
        includeInPaycheckPlan = true
    )

    fun debtPromo(
        id: Long = 0L,
        debtId: Long,
        name: String = "12mo 0% Promo",
        originalBalanceCents: Long = 60_000L,
        currentBalanceCents: Long = 60_000L,
        startDate: LocalDate = LocalDate.of(2026, 6, 1),
        endDate: LocalDate = LocalDate.of(2027, 6, 1)
    ) = DebtPromoEntity(
        id = id,
        debtId = debtId,
        name = name,
        originalBalanceCents = originalBalanceCents,
        currentBalanceCents = currentBalanceCents,
        promoAprBasisPoints = 0,
        financingMonths = 12,
        startDateEpochDay = startDate.toEpochDay(),
        promoEndDateEpochDay = endDate.toEpochDay()
    )

    fun occurrenceRecord(
        id: Long = 0L,
        budgetItemId: Long,
        scheduledDate: LocalDate,
        actualAmountCents: Long = 15_000L,
        isCompleted: Boolean = false,
        isSkipped: Boolean = false,
        overrideDate: LocalDate? = null,
        minPaycheckDate: LocalDate? = null,
        linkedAccountTransactionId: Long? = null,
        linkedDebtTransactionId: Long? = null,
        externalTransactionId: String? = null,
        note: String = ""
    ) = OccurrenceRecordEntity(
        id = id,
        budgetItemId = budgetItemId,
        scheduledDateEpochDay = scheduledDate.toEpochDay(),
        actualAmountCents = actualAmountCents,
        isCompleted = isCompleted,
        isSkipped = isSkipped,
        overrideDateEpochDay = overrideDate?.toEpochDay(),
        minPaycheckDateEpochDay = minPaycheckDate?.toEpochDay(),
        linkedAccountTransactionId = linkedAccountTransactionId,
        linkedDebtTransactionId = linkedDebtTransactionId,
        externalTransactionId = externalTransactionId,
        note = note
    )
}

internal class ImmediateTxRunner : BudgetTxRunner {
    override suspend fun <R> run(block: suspend () -> R): R = block()
}

/**
 * Shared backing store for the 4 fake DAOs so cross-DAO queries (like MATCHED/UNMATCHED
 * filtering or foreign-key-style relationships) stay coherent in pure JVM tests.
 */
internal class FakeBudgetDataStore {
    val bankAccounts = LinkedHashMap<Long, BankAccountEntity>()
    val savingsGoals = LinkedHashMap<Long, SavingsGoalEntity>()
    val goalContributions = LinkedHashMap<Long, GoalContributionEntity>()
    val debts = LinkedHashMap<Long, DebtEntity>()
    val debtPromos = LinkedHashMap<Long, DebtPromoEntity>()
    val paycheckDebtPayments = LinkedHashMap<Long, PaycheckDebtPaymentEntity>()
    val budgetItems = LinkedHashMap<Long, BudgetItemEntity>()
    val occurrences = LinkedHashMap<Long, OccurrenceRecordEntity>()
    val occurrencesByItemDate = HashMap<Pair<Long, Long>, Long>()
    val accountTransactions = LinkedHashMap<Long, AccountTransactionEntity>()
    val debtTransactions = LinkedHashMap<Long, DebtTransactionEntity>()

    private var nextAccountId = 1L
    private var nextGoalId = 1L
    private var nextGoalContribId = 1L
    private var nextDebtId = 1L
    private var nextPromoId = 1L
    private var nextPaycheckDebtPayId = 1L
    private var nextItemId = 1L
    private var nextOccId = 1L
    private var nextAccountTxId = 1L
    private var nextDebtTxId = 1L

    fun allocAccountId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextAccountId++
        if (id >= nextAccountId) nextAccountId = id + 1L
        return id
    }

    fun allocGoalId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextGoalId++
        if (id >= nextGoalId) nextGoalId = id + 1L
        return id
    }

    fun allocGoalContribId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextGoalContribId++
        if (id >= nextGoalContribId) nextGoalContribId = id + 1L
        return id
    }

    fun allocDebtId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextDebtId++
        if (id >= nextDebtId) nextDebtId = id + 1L
        return id
    }

    fun allocPromoId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextPromoId++
        if (id >= nextPromoId) nextPromoId = id + 1L
        return id
    }

    fun allocPaycheckDebtPayId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextPaycheckDebtPayId++
        if (id >= nextPaycheckDebtPayId) nextPaycheckDebtPayId = id + 1L
        return id
    }

    fun allocItemId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextItemId++
        if (id >= nextItemId) nextItemId = id + 1L
        return id
    }

    fun allocOccId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextOccId++
        if (id >= nextOccId) nextOccId = id + 1L
        return id
    }

    fun allocAccountTxId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextAccountTxId++
        if (id >= nextAccountTxId) nextAccountTxId = id + 1L
        return id
    }

    fun allocDebtTxId(requested: Long): Long {
        val id = if (requested > 0L) requested else nextDebtTxId++
        if (id >= nextDebtTxId) nextDebtTxId = id + 1L
        return id
    }

    fun clearAccountTxReferences(deletedTxIds: Set<Long>) {
        if (deletedTxIds.isEmpty()) return
        goalContributions.keys.toList().forEach { id ->
            val c = goalContributions[id] ?: return@forEach
            val newSrc = c.sourceAccountTransactionId.takeUnless { it in deletedTxIds }
            val newDst = c.destAccountTransactionId.takeUnless { it in deletedTxIds }
            if (newSrc != c.sourceAccountTransactionId || newDst != c.destAccountTransactionId) {
                goalContributions[id] = c.copy(sourceAccountTransactionId = newSrc, destAccountTransactionId = newDst)
            }
        }
        occurrences.keys.toList().forEach { id ->
            val o = occurrences[id] ?: return@forEach
            if (o.linkedAccountTransactionId in deletedTxIds) {
                occurrences[id] = o.copy(linkedAccountTransactionId = null)
            }
        }
        paycheckDebtPayments.keys.toList().forEach { id ->
            val p = paycheckDebtPayments[id] ?: return@forEach
            if (p.sourceAccountTransactionId in deletedTxIds) {
                paycheckDebtPayments[id] = p.copy(sourceAccountTransactionId = null)
            }
        }
    }

    fun clearDebtTxReferences(deletedTxIds: Set<Long>) {
        if (deletedTxIds.isEmpty()) return
        occurrences.keys.toList().forEach { id ->
            val o = occurrences[id] ?: return@forEach
            if (o.linkedDebtTransactionId in deletedTxIds) {
                occurrences[id] = o.copy(linkedDebtTransactionId = null)
            }
        }
        paycheckDebtPayments.keys.toList().forEach { id ->
            val p = paycheckDebtPayments[id] ?: return@forEach
            if (p.debtTransactionId in deletedTxIds) {
                paycheckDebtPayments[id] = p.copy(debtTransactionId = null)
            }
        }
    }

    val accountGoalDao: AccountGoalDao = FakeAccountGoalDao(this)
    val debtDao: DebtDao = FakeDebtDao(this)
    val scheduleDao: ScheduleDao = FakeScheduleDao(this)
    val txDao: TransactionHistoryDao = FakeTransactionHistoryDao(this)
    val txRunner: BudgetTxRunner = ImmediateTxRunner()
}

internal class FakeAccountGoalDao(private val store: FakeBudgetDataStore) : AccountGoalDao {
    override fun observeAllBankAccounts(): Flow<List<BankAccountEntity>> =
        flowOf(store.bankAccounts.values.sortedWith(compareBy({ it.type.ordinal }, { !it.isDefaultForBills }, { it.name })))

    override suspend fun getAllBankAccountsOnce(): List<BankAccountEntity> =
        store.bankAccounts.values.sortedBy { it.id }

    override suspend fun getBankAccountById(id: Long): BankAccountEntity? = store.bankAccounts[id]

    override suspend fun getBankAccountBySimpleFinId(simpleFinId: String): BankAccountEntity? =
        store.bankAccounts.values.firstOrNull { it.simpleFinAccountId == simpleFinId }

    override suspend fun insertBankAccount(account: BankAccountEntity): Long {
        val id = store.allocAccountId(account.id)
        store.bankAccounts[id] = account.copy(id = id)
        return id
    }

    override suspend fun insertBankAccounts(accounts: List<BankAccountEntity>) {
        accounts.forEach { insertBankAccount(it) }
    }

    override suspend fun updateBankAccount(account: BankAccountEntity) {
        if (store.bankAccounts.containsKey(account.id)) store.bankAccounts[account.id] = account
    }

    override suspend fun clearOtherDefaultForBills(keepId: Long) {
        store.bankAccounts.keys.toList().forEach { id ->
            val acc = store.bankAccounts[id] ?: return@forEach
            if (acc.isDefaultForBills && id != keepId) {
                store.bankAccounts[id] = acc.copy(isDefaultForBills = false)
            }
        }
    }

    override suspend fun deleteBankAccount(account: BankAccountEntity) {
        store.bankAccounts.remove(account.id)
        // Mirror Room CASCADE / SET_NULL foreign keys
        val deletedTxIds = store.accountTransactions.values
            .filter { it.accountId == account.id }
            .map { it.id }
            .toSet()
        store.accountTransactions.entries.removeIf { it.value.accountId == account.id }
        store.clearAccountTxReferences(deletedTxIds)
        store.savingsGoals.keys.toList().forEach { gId ->
            val g = store.savingsGoals[gId] ?: return@forEach
            if (g.linkedAccountId == account.id) store.savingsGoals[gId] = g.copy(linkedAccountId = null)
        }
        store.budgetItems.keys.toList().forEach { iId ->
            val i = store.budgetItems[iId] ?: return@forEach
            if (i.linkedAccountId == account.id) store.budgetItems[iId] = i.copy(linkedAccountId = null)
        }
    }

    override suspend fun deleteAllBankAccounts() {
        val deletedTxIds = store.accountTransactions.keys.toSet()
        store.bankAccounts.clear()
        store.accountTransactions.clear()
        store.clearAccountTxReferences(deletedTxIds)
    }

    override fun observeAllSavingsGoals(): Flow<List<SavingsGoalEntity>> =
        flowOf(store.savingsGoals.values.sortedWith(compareBy({ it.isCompleted }, { it.targetDateEpochDay }, { it.name })))

    override suspend fun getAllSavingsGoalsOnce(): List<SavingsGoalEntity> =
        store.savingsGoals.values.sortedBy { it.id }

    override suspend fun repointSavingsGoalsAccount(fromAccountId: Long, toAccountId: Long) {
        store.savingsGoals.keys.toList().forEach { id ->
            val g = store.savingsGoals[id] ?: return@forEach
            if (g.linkedAccountId == fromAccountId) store.savingsGoals[id] = g.copy(linkedAccountId = toAccountId)
        }
    }

    override suspend fun getSavingsGoalById(id: Long): SavingsGoalEntity? = store.savingsGoals[id]

    override suspend fun insertSavingsGoal(goal: SavingsGoalEntity): Long {
        val id = store.allocGoalId(goal.id)
        store.savingsGoals[id] = goal.copy(id = id)
        return id
    }

    override suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>) {
        goals.forEach { insertSavingsGoal(it) }
    }

    override suspend fun updateSavingsGoal(goal: SavingsGoalEntity) {
        if (store.savingsGoals.containsKey(goal.id)) store.savingsGoals[goal.id] = goal
    }

    override suspend fun deleteSavingsGoal(goal: SavingsGoalEntity) {
        store.savingsGoals.remove(goal.id)
        store.goalContributions.entries.removeIf { it.value.goalId == goal.id }
    }

    override suspend fun deleteAllSavingsGoals() {
        store.savingsGoals.clear()
        store.goalContributions.clear()
    }

    override fun observeAllGoalContributions(): Flow<List<GoalContributionEntity>> =
        flowOf(store.goalContributions.values.sortedWith(compareByDescending<GoalContributionEntity> { it.dateEpochDay }.thenByDescending { it.id }))

    override suspend fun getGoalContributionsChunkAfter(lastId: Long, limit: Int): List<GoalContributionEntity> =
        store.goalContributions.values.filter { it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getGoalContributionById(id: Long): GoalContributionEntity? = store.goalContributions[id]

    override suspend fun getGoalContributionForPaycheck(goalId: Long, paycheckKey: String): GoalContributionEntity? =
        store.goalContributions.values.firstOrNull { it.goalId == goalId && it.paycheckKey == paycheckKey }

    override suspend fun getGoalContributionByAccountTxId(txId: Long): GoalContributionEntity? =
        store.goalContributions.values.firstOrNull {
            it.sourceAccountTransactionId == txId || it.destAccountTransactionId == txId
        }

    override suspend fun clearGoalContributionSourceTxIds(txIds: List<Long>) {
        if (txIds.isEmpty()) return
        val idSet = txIds.toSet()
        store.goalContributions.keys.toList().forEach { id ->
            val c = store.goalContributions[id] ?: return@forEach
            if (c.sourceAccountTransactionId in idSet) {
                store.goalContributions[id] = c.copy(sourceAccountTransactionId = null)
            }
        }
    }

    override suspend fun clearGoalContributionDestTxIds(txIds: List<Long>) {
        if (txIds.isEmpty()) return
        val idSet = txIds.toSet()
        store.goalContributions.keys.toList().forEach { id ->
            val c = store.goalContributions[id] ?: return@forEach
            if (c.destAccountTransactionId in idSet) {
                store.goalContributions[id] = c.copy(destAccountTransactionId = null)
            }
        }
    }

    override suspend fun insertGoalContribution(contribution: GoalContributionEntity): Long {
        val id = store.allocGoalContribId(contribution.id)
        store.goalContributions[id] = contribution.copy(id = id)
        return id
    }

    override suspend fun insertGoalContributions(contributions: List<GoalContributionEntity>) {
        contributions.forEach { insertGoalContribution(it) }
    }

    override suspend fun deleteGoalContributionById(id: Long) {
        store.goalContributions.remove(id)
    }

    override suspend fun deleteAllGoalContributions() {
        store.goalContributions.clear()
    }
}

internal class FakeDebtDao(private val store: FakeBudgetDataStore) : DebtDao {
    override fun observeAllDebts(): Flow<List<DebtEntity>> =
        flowOf(store.debts.values.sortedWith(compareBy<DebtEntity> { if (it.priorityRank > 0) 0 else 1 }.thenBy { it.priorityRank }.thenByDescending { it.currentBalanceCents }.thenBy { it.name }))

    override suspend fun getAllDebtsOnce(): List<DebtEntity> = store.debts.values.sortedBy { it.id }

    override suspend fun getDebtById(id: Long): DebtEntity? = store.debts[id]

    override suspend fun getDebtBySimpleFinId(simpleFinId: String): DebtEntity? =
        store.debts.values.firstOrNull { it.simpleFinAccountId == simpleFinId }

    override suspend fun insertDebt(debt: DebtEntity): Long {
        val id = store.allocDebtId(debt.id)
        store.debts[id] = debt.copy(id = id)
        return id
    }

    override suspend fun insertDebts(debts: List<DebtEntity>) {
        debts.forEach { insertDebt(it) }
    }

    override suspend fun updateDebt(debt: DebtEntity) {
        if (store.debts.containsKey(debt.id)) store.debts[debt.id] = debt
    }

    override suspend fun deleteDebt(debt: DebtEntity) {
        store.debts.remove(debt.id)
        // Mirror Room CASCADE / SET_NULL foreign keys
        val deletedTxIds = store.debtTransactions.values
            .filter { it.debtId == debt.id }
            .map { it.id }
            .toSet()
        store.debtTransactions.entries.removeIf { it.value.debtId == debt.id }
        store.clearDebtTxReferences(deletedTxIds)
        store.debtPromos.entries.removeIf { it.value.debtId == debt.id }
        store.paycheckDebtPayments.entries.removeIf { it.value.debtId == debt.id }
        store.budgetItems.keys.toList().forEach { iId ->
            val i = store.budgetItems[iId] ?: return@forEach
            if (i.linkedDebtId == debt.id) store.budgetItems[iId] = i.copy(linkedDebtId = null)
        }
    }

    override suspend fun deleteAllDebts() {
        val deletedTxIds = store.debtTransactions.keys.toSet()
        store.debts.clear()
        store.debtTransactions.clear()
        store.clearDebtTxReferences(deletedTxIds)
        store.debtPromos.clear()
        store.paycheckDebtPayments.clear()
    }

    override fun observeAllDebtPromos(): Flow<List<DebtPromoEntity>> =
        flowOf(store.debtPromos.values.sortedWith(compareBy({ it.promoEndDateEpochDay }, { it.name })))

    override suspend fun getAllDebtPromosOnce(): List<DebtPromoEntity> = store.debtPromos.values.sortedBy { it.id }

    override suspend fun getDebtPromosForDebt(debtId: Long): List<DebtPromoEntity> =
        store.debtPromos.values.filter { it.debtId == debtId }.sortedWith(compareBy({ it.promoEndDateEpochDay }, { it.name }))

    override suspend fun getDebtPromoById(id: Long): DebtPromoEntity? = store.debtPromos[id]

    override suspend fun insertDebtPromo(promo: DebtPromoEntity): Long {
        val id = store.allocPromoId(promo.id)
        store.debtPromos[id] = promo.copy(id = id)
        return id
    }

    override suspend fun insertDebtPromos(promos: List<DebtPromoEntity>) {
        promos.forEach { insertDebtPromo(it) }
    }

    override suspend fun updateDebtPromo(promo: DebtPromoEntity) {
        if (store.debtPromos.containsKey(promo.id)) store.debtPromos[promo.id] = promo
    }

    override suspend fun repointDebtPromos(fromDebtId: Long, toDebtId: Long) {
        store.debtPromos.keys.toList().forEach { id ->
            val p = store.debtPromos[id] ?: return@forEach
            if (p.debtId == fromDebtId) store.debtPromos[id] = p.copy(debtId = toDebtId)
        }
    }

    override suspend fun deleteDebtPromo(promo: DebtPromoEntity) {
        store.debtPromos.remove(promo.id)
        // Mirror Room ON DELETE SET NULL for budget_items & debt_transactions referencing debt_promos
        store.budgetItems.keys.toList().forEach { id ->
            val item = store.budgetItems[id] ?: return@forEach
            if (item.linkedPromoId == promo.id) {
                store.budgetItems[id] = item.copy(linkedPromoId = null)
            }
        }
        store.debtTransactions.keys.toList().forEach { id ->
            val tx = store.debtTransactions[id] ?: return@forEach
            if (tx.linkedPromoId == promo.id) {
                store.debtTransactions[id] = tx.copy(linkedPromoId = null)
            }
        }
    }

    override suspend fun deleteAllDebtPromos() {
        store.debtPromos.clear()
    }

    override fun observeAllPaycheckDebtPayments(): Flow<List<PaycheckDebtPaymentEntity>> =
        flowOf(store.paycheckDebtPayments.values.sortedWith(compareByDescending<PaycheckDebtPaymentEntity> { it.dateEpochDay }.thenByDescending { it.id }))

    override suspend fun getPaycheckDebtPaymentsChunkAfter(lastId: Long, limit: Int): List<PaycheckDebtPaymentEntity> =
        store.paycheckDebtPayments.values.filter { it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getPaycheckDebtPayment(debtId: Long, paycheckKey: String): PaycheckDebtPaymentEntity? =
        store.paycheckDebtPayments.values.firstOrNull { it.debtId == debtId && it.paycheckKey == paycheckKey }

    override suspend fun getPaycheckDebtPaymentByAccountTxId(txId: Long): PaycheckDebtPaymentEntity? =
        store.paycheckDebtPayments.values.firstOrNull { it.sourceAccountTransactionId == txId }

    override suspend fun getPaycheckDebtPaymentByDebtTxId(txId: Long): PaycheckDebtPaymentEntity? =
        store.paycheckDebtPayments.values.firstOrNull { it.debtTransactionId == txId }

    override suspend fun clearPaycheckDebtPaymentAccountTxIds(txIds: List<Long>) {
        if (txIds.isEmpty()) return
        val idSet = txIds.toSet()
        store.paycheckDebtPayments.keys.toList().forEach { id ->
            val p = store.paycheckDebtPayments[id] ?: return@forEach
            if (p.sourceAccountTransactionId in idSet) {
                store.paycheckDebtPayments[id] = p.copy(sourceAccountTransactionId = null)
            }
        }
    }

    override suspend fun clearPaycheckDebtPaymentDebtTxIds(txIds: List<Long>) {
        if (txIds.isEmpty()) return
        val idSet = txIds.toSet()
        store.paycheckDebtPayments.keys.toList().forEach { id ->
            val p = store.paycheckDebtPayments[id] ?: return@forEach
            if (p.debtTransactionId in idSet) {
                store.paycheckDebtPayments[id] = p.copy(debtTransactionId = null)
            }
        }
    }

    override suspend fun insertPaycheckDebtPayment(payment: PaycheckDebtPaymentEntity): Long {
        val id = store.allocPaycheckDebtPayId(payment.id)
        store.paycheckDebtPayments[id] = payment.copy(id = id)
        return id
    }

    override suspend fun insertPaycheckDebtPayments(payments: List<PaycheckDebtPaymentEntity>) {
        payments.forEach { insertPaycheckDebtPayment(it) }
    }

    override suspend fun deletePaycheckDebtPaymentById(id: Long) {
        store.paycheckDebtPayments.remove(id)
    }

    override suspend fun deleteConflictingPaycheckDebtPayments(fromDebtId: Long, toDebtId: Long) {
        val existingKeys = store.paycheckDebtPayments.values
            .filter { it.debtId == toDebtId }
            .map { it.paycheckKey }
            .toSet()
        store.paycheckDebtPayments.entries.removeIf {
            it.value.debtId == fromDebtId && it.value.paycheckKey in existingKeys
        }
    }

    override suspend fun repointPaycheckDebtPayments(fromDebtId: Long, toDebtId: Long) {
        store.paycheckDebtPayments.keys.toList().forEach { id ->
            val p = store.paycheckDebtPayments[id] ?: return@forEach
            if (p.debtId == fromDebtId) store.paycheckDebtPayments[id] = p.copy(debtId = toDebtId)
        }
    }

    override suspend fun deleteAllPaycheckDebtPayments() {
        store.paycheckDebtPayments.clear()
    }
}

internal class FakeScheduleDao(private val store: FakeBudgetDataStore) : ScheduleDao {
    override fun observeAllBudgetItems(): Flow<List<BudgetItemEntity>> =
        flowOf(store.budgetItems.values.sortedWith(compareBy({ !it.isActive }, { it.title })))

    override suspend fun getAllBudgetItemsOnce(): List<BudgetItemEntity> = store.budgetItems.values.sortedBy { it.id }

    override suspend fun getBudgetItemById(id: Long): BudgetItemEntity? = store.budgetItems[id]

    override suspend fun getBudgetItemsForAccount(accountId: Long): List<BudgetItemEntity> =
        store.budgetItems.values.filter { it.linkedAccountId == accountId }.sortedBy { it.id }

    override suspend fun getBudgetItemsForDebt(debtId: Long): List<BudgetItemEntity> =
        store.budgetItems.values.filter { it.linkedDebtId == debtId }.sortedBy { it.id }

    override suspend fun getBudgetItemsForPromo(promoId: Long): List<BudgetItemEntity> =
        store.budgetItems.values.filter { it.linkedPromoId == promoId }.sortedBy { it.id }

    override suspend fun repointBudgetItemsAccount(fromAccountId: Long, toAccountId: Long) {
        store.budgetItems.keys.toList().forEach { id ->
            val item = store.budgetItems[id] ?: return@forEach
            if (item.linkedAccountId == fromAccountId) store.budgetItems[id] = item.copy(linkedAccountId = toAccountId)
        }
    }

    override suspend fun repointBudgetItemsDebt(fromDebtId: Long, toDebtId: Long) {
        store.budgetItems.keys.toList().forEach { id ->
            val item = store.budgetItems[id] ?: return@forEach
            if (item.linkedDebtId == fromDebtId) store.budgetItems[id] = item.copy(linkedDebtId = toDebtId)
        }
    }

    override suspend fun insertBudgetItem(item: BudgetItemEntity): Long {
        val id = store.allocItemId(item.id)
        store.budgetItems[id] = item.copy(id = id)
        return id
    }

    override suspend fun insertBudgetItems(items: List<BudgetItemEntity>) {
        items.forEach { insertBudgetItem(it) }
    }

    override suspend fun updateBudgetItem(item: BudgetItemEntity) {
        if (store.budgetItems.containsKey(item.id)) store.budgetItems[item.id] = item
    }

    override suspend fun deleteBudgetItem(item: BudgetItemEntity) {
        store.budgetItems.remove(item.id)
        val removed = store.occurrences.values.filter { it.budgetItemId == item.id }
        removed.forEach { o ->
            store.occurrences.remove(o.id)
            store.occurrencesByItemDate.remove(o.budgetItemId to o.scheduledDateEpochDay)
        }
    }

    override suspend fun deleteAllBudgetItems() {
        store.budgetItems.clear()
        store.occurrences.clear()
        store.occurrencesByItemDate.clear()
    }

    override fun observeRecentOccurrences(minHorizonEpochDay: Long): Flow<List<OccurrenceRecordEntity>> {
        val oneTimeIds = store.budgetItems.values
            .filter { it.frequency == RecurrenceFrequency.ONE_TIME }
            .map { it.id }
            .toSet()
        return flowOf(
            store.occurrences.values
                .filter {
                    it.scheduledDateEpochDay >= minHorizonEpochDay ||
                        !it.isCompleted ||
                        it.overrideDateEpochDay != null ||
                        it.budgetItemId in oneTimeIds
                }
                .sortedBy { it.scheduledDateEpochDay }
        )
    }

    override suspend fun getOccurrencesInWindow(minEpochDay: Long): List<OccurrenceRecordEntity> =
        store.occurrences.values
            .filter {
                it.scheduledDateEpochDay >= minEpochDay ||
                    (it.overrideDateEpochDay != null && it.overrideDateEpochDay >= minEpochDay) ||
                    !it.isCompleted
            }
            .sortedBy { it.id }

    override suspend fun getExistingOccurrenceExternalIds(externalIds: List<String>): List<String> {
        if (externalIds.isEmpty()) return emptyList()
        val set = externalIds.toSet()
        return store.occurrences.values
            .mapNotNull { it.externalTransactionId }
            .filter { it in set }
    }

    override suspend fun getOccurrencesChunkAfter(lastId: Long, limit: Int): List<OccurrenceRecordEntity> =
        store.occurrences.values.filter { it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getOccurrence(budgetItemId: Long, dateEpochDay: Long): OccurrenceRecordEntity? {
        val id = store.occurrencesByItemDate[budgetItemId to dateEpochDay] ?: return null
        return store.occurrences[id]
    }

    override suspend fun getOccurrenceByExternalId(externalId: String): OccurrenceRecordEntity? =
        store.occurrences.values.firstOrNull { it.externalTransactionId == externalId }

    override suspend fun getOccurrenceByLinkedAccountTxId(txId: Long): OccurrenceRecordEntity? =
        store.occurrences.values.firstOrNull { it.linkedAccountTransactionId == txId }

    override suspend fun getOccurrenceByLinkedDebtTxId(txId: Long): OccurrenceRecordEntity? =
        store.occurrences.values.firstOrNull { it.linkedDebtTransactionId == txId }

    override suspend fun getOccurrencesByLinkedAccountTxIds(txIds: List<Long>): List<OccurrenceRecordEntity> {
        if (txIds.isEmpty()) return emptyList()
        val idSet = txIds.toSet()
        return store.occurrences.values.filter { it.linkedAccountTransactionId in idSet }
    }

    override suspend fun getOccurrencesByLinkedDebtTxIds(txIds: List<Long>): List<OccurrenceRecordEntity> {
        if (txIds.isEmpty()) return emptyList()
        val idSet = txIds.toSet()
        return store.occurrences.values.filter { it.linkedDebtTransactionId in idSet }
    }

    override suspend fun getOccurrencesForBudgetItems(budgetItemIds: List<Long>): List<OccurrenceRecordEntity> {
        val idSet = budgetItemIds.toSet()
        return store.occurrences.values.filter { it.budgetItemId in idSet }.sortedBy { it.id }
    }

    override suspend fun insertOccurrence(record: OccurrenceRecordEntity): Long {
        val key = record.budgetItemId to record.scheduledDateEpochDay
        val existingId = store.occurrencesByItemDate[key]
        if (existingId != null && existingId != record.id) {
            store.occurrences.remove(existingId)
        }
        val id = store.allocOccId(record.id)
        val stored = record.copy(id = id)
        store.occurrences[id] = stored
        store.occurrencesByItemDate[key] = id
        return id
    }

    override suspend fun insertOccurrences(records: List<OccurrenceRecordEntity>) {
        records.forEach { insertOccurrence(it) }
    }

    override suspend fun updateOccurrence(record: OccurrenceRecordEntity) {
        val previous = store.occurrences[record.id] ?: return
        if (previous.budgetItemId != record.budgetItemId || previous.scheduledDateEpochDay != record.scheduledDateEpochDay) {
            store.occurrencesByItemDate.remove(previous.budgetItemId to previous.scheduledDateEpochDay)
        }
        store.occurrences[record.id] = record
        store.occurrencesByItemDate[record.budgetItemId to record.scheduledDateEpochDay] = record.id
    }

    override suspend fun updateOccurrences(records: List<OccurrenceRecordEntity>) {
        records.forEach { updateOccurrence(it) }
    }

    override suspend fun deleteAllOccurrences() {
        store.occurrences.clear()
        store.occurrencesByItemDate.clear()
    }
}

internal class FakeTransactionHistoryDao(private val store: FakeBudgetDataStore) : TransactionHistoryDao {
    override fun observeAccountTransactionCounts(): Flow<List<IdCountRow>> =
        flowOf(store.accountTransactions.values.groupBy { it.accountId }.map { (k, v) -> IdCountRow(k, v.size) })

    override suspend fun getAccountTransactionsPage(
        accountId: Long,
        searchQueryLower: String,
        filterMode: String,
        limit: Int,
        offset: Int
    ): List<AccountTransactionEntity> {
        val matchedExt = store.occurrences.values.mapNotNull { it.externalTransactionId }.toSet()
        return store.accountTransactions.values
            .filter { t ->
                t.accountId == accountId &&
                    (searchQueryLower.isEmpty() ||
                        t.note.lowercase().contains(searchQueryLower) ||
                        t.rawDescription.lowercase().contains(searchQueryLower)) &&
                    when (filterMode) {
                        "INCOME" -> t.amountCents > 0L
                        "EXPENSE" -> t.amountCents < 0L
                        "PENDING" -> t.isPending
                        "MATCHED" -> t.externalTransactionId != null && t.externalTransactionId in matchedExt
                        "UNMATCHED" -> t.externalTransactionId == null || t.externalTransactionId !in matchedExt
                        else -> true
                    }
            }
            .sortedWith(compareByDescending<AccountTransactionEntity> { it.isPending }.thenByDescending { it.dateEpochDay }.thenByDescending { it.id })
            .drop(offset)
            .take(limit)
    }

    override suspend fun getAccountTransactionsChunkAfter(lastId: Long, limit: Int): List<AccountTransactionEntity> =
        store.accountTransactions.values.filter { it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getAccountTransactionsForAccountChunkAfter(
        accountId: Long,
        lastId: Long,
        limit: Int
    ): List<AccountTransactionEntity> =
        store.accountTransactions.values.filter { it.accountId == accountId && it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getAccountTransactionById(id: Long): AccountTransactionEntity? = store.accountTransactions[id]

    override suspend fun insertAccountTransaction(tx: AccountTransactionEntity): Long {
        val id = store.allocAccountTxId(tx.id)
        store.accountTransactions[id] = tx.copy(id = id)
        return id
    }

    override suspend fun insertAccountTransactions(txs: List<AccountTransactionEntity>) {
        txs.forEach { insertAccountTransaction(it) }
    }

    override suspend fun insertAccountTransactionsIgnore(txs: List<AccountTransactionEntity>): List<Long> {
        val seenKeys = HashSet<Pair<Long, String>>(store.accountTransactions.size + txs.size)
        store.accountTransactions.values.forEach { existing ->
            val ext = existing.externalTransactionId
            if (ext != null) seenKeys.add(existing.accountId to ext)
        }
        return txs.map { tx ->
            val ext = tx.externalTransactionId
            if (ext != null && !seenKeys.add(tx.accountId to ext)) {
                -1L
            } else {
                insertAccountTransaction(tx)
            }
        }
    }

    override suspend fun deletePendingSyncedAccountTransactions(accountId: Long) {
        val deletedIds = store.accountTransactions.values
            .filter { it.accountId == accountId && it.isPending && it.externalTransactionId != null }
            .map { it.id }
            .toSet()
        store.accountTransactions.entries.removeIf {
            it.value.accountId == accountId && it.value.isPending && it.value.externalTransactionId != null
        }
        store.clearAccountTxReferences(deletedIds)
    }

    override suspend fun pruneOldUnmatchedAccountTransactions(cutoffEpochDay: Long): Int {
        val matchedExt = store.occurrences.values.mapNotNull { it.externalTransactionId }.toSet()
        val deletedIds = store.accountTransactions.values
            .filter { t ->
                t.externalTransactionId != null && !t.isPending && t.dateEpochDay < cutoffEpochDay && t.externalTransactionId !in matchedExt
            }
            .map { it.id }
            .toSet()
        deletedIds.forEach { store.accountTransactions.remove(it) }
        store.clearAccountTxReferences(deletedIds)
        return deletedIds.size
    }

    override suspend fun deleteAccountTransactionById(id: Long) {
        if (store.accountTransactions.remove(id) != null) {
            store.clearAccountTxReferences(setOf(id))
        }
    }

    override suspend fun deleteConflictingAccountTransactions(fromAccountId: Long, toAccountId: Long) {
        val existingExt = store.accountTransactions.values
            .filter { it.accountId == toAccountId && it.externalTransactionId != null }
            .mapNotNull { it.externalTransactionId }
            .toSet()
        val deletedIds = store.accountTransactions.values
            .filter { t ->
                t.accountId == fromAccountId && t.externalTransactionId != null && t.externalTransactionId in existingExt
            }
            .map { it.id }
            .toSet()
        deletedIds.forEach { store.accountTransactions.remove(it) }
        store.clearAccountTxReferences(deletedIds)
    }

    override suspend fun repointAccountTransactions(fromAccountId: Long, toAccountId: Long) {
        store.accountTransactions.keys.toList().forEach { id ->
            val t = store.accountTransactions[id] ?: return@forEach
            if (t.accountId == fromAccountId) store.accountTransactions[id] = t.copy(accountId = toAccountId)
        }
    }

    override suspend fun deleteAllAccountTransactions() {
        val deletedIds = store.accountTransactions.keys.toSet()
        store.accountTransactions.clear()
        store.clearAccountTxReferences(deletedIds)
    }

    override fun observeDebtTransactionCounts(): Flow<List<IdCountRow>> =
        flowOf(store.debtTransactions.values.groupBy { it.debtId }.map { (k, v) -> IdCountRow(k, v.size) })

    override suspend fun getDebtTransactionsPage(
        debtId: Long,
        searchQueryLower: String,
        filterMode: String,
        limit: Int,
        offset: Int
    ): List<DebtTransactionEntity> {
        val matchedExt = store.occurrences.values.mapNotNull { it.externalTransactionId }.toSet()
        return store.debtTransactions.values
            .filter { t ->
                t.debtId == debtId &&
                    (searchQueryLower.isEmpty() ||
                        t.note.lowercase().contains(searchQueryLower) ||
                        t.rawDescription.lowercase().contains(searchQueryLower)) &&
                    when (filterMode) {
                        "INCOME" -> t.amountCents < 0L
                        "EXPENSE" -> t.amountCents > 0L
                        "PENDING" -> t.isPending
                        "MATCHED" -> t.externalTransactionId != null && t.externalTransactionId in matchedExt
                        "UNMATCHED" -> t.externalTransactionId == null || t.externalTransactionId !in matchedExt
                        else -> true
                    }
            }
            .sortedWith(compareByDescending<DebtTransactionEntity> { it.isPending }.thenByDescending { it.dateEpochDay }.thenByDescending { it.id })
            .drop(offset)
            .take(limit)
    }

    override suspend fun getRecentDebtTransactionsForDebt(debtId: Long, limit: Int): List<DebtTransactionEntity> =
        store.debtTransactions.values
            .filter { it.debtId == debtId }
            .sortedWith(compareByDescending<DebtTransactionEntity> { it.dateEpochDay }.thenByDescending { it.id })
            .take(limit)

    override suspend fun getDebtTransactionsChunkAfter(lastId: Long, limit: Int): List<DebtTransactionEntity> =
        store.debtTransactions.values.filter { it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getDebtTransactionsForDebtChunkAfter(
        debtId: Long,
        lastId: Long,
        limit: Int
    ): List<DebtTransactionEntity> =
        store.debtTransactions.values.filter { it.debtId == debtId && it.id > lastId }.sortedBy { it.id }.take(limit)

    override suspend fun getDebtTransactionById(id: Long): DebtTransactionEntity? = store.debtTransactions[id]

    override suspend fun insertDebtTransaction(tx: DebtTransactionEntity): Long {
        val id = store.allocDebtTxId(tx.id)
        store.debtTransactions[id] = tx.copy(id = id)
        return id
    }

    override suspend fun insertDebtTransactions(txs: List<DebtTransactionEntity>) {
        txs.forEach { insertDebtTransaction(it) }
    }

    override suspend fun insertDebtTransactionsIgnore(txs: List<DebtTransactionEntity>): List<Long> {
        val seenKeys = HashSet<Pair<Long, String>>(store.debtTransactions.size + txs.size)
        store.debtTransactions.values.forEach { existing ->
            val ext = existing.externalTransactionId
            if (ext != null) seenKeys.add(existing.debtId to ext)
        }
        return txs.map { tx ->
            val ext = tx.externalTransactionId
            if (ext != null && !seenKeys.add(tx.debtId to ext)) {
                -1L
            } else {
                insertDebtTransaction(tx)
            }
        }
    }

    override suspend fun deletePendingSyncedDebtTransactions(debtId: Long) {
        val deletedIds = store.debtTransactions.values
            .filter { it.debtId == debtId && it.isPending && it.externalTransactionId != null }
            .map { it.id }
            .toSet()
        store.debtTransactions.entries.removeIf {
            it.value.debtId == debtId && it.value.isPending && it.value.externalTransactionId != null
        }
        store.clearDebtTxReferences(deletedIds)
    }

    override suspend fun pruneOldUnmatchedDebtTransactions(cutoffEpochDay: Long): Int {
        val matchedExt = store.occurrences.values.mapNotNull { it.externalTransactionId }.toSet()
        val deletedIds = store.debtTransactions.values
            .filter { t ->
                t.externalTransactionId != null && !t.isPending && t.dateEpochDay < cutoffEpochDay && t.externalTransactionId !in matchedExt
            }
            .map { it.id }
            .toSet()
        deletedIds.forEach { store.debtTransactions.remove(it) }
        store.clearDebtTxReferences(deletedIds)
        return deletedIds.size
    }

    override suspend fun deleteDebtTransactionById(id: Long) {
        if (store.debtTransactions.remove(id) != null) {
            store.clearDebtTxReferences(setOf(id))
        }
    }

    override suspend fun deleteConflictingDebtTransactions(fromDebtId: Long, toDebtId: Long) {
        val existingExt = store.debtTransactions.values
            .filter { it.debtId == toDebtId && it.externalTransactionId != null }
            .mapNotNull { it.externalTransactionId }
            .toSet()
        val deletedIds = store.debtTransactions.values
            .filter { t ->
                t.debtId == fromDebtId && t.externalTransactionId != null && t.externalTransactionId in existingExt
            }
            .map { it.id }
            .toSet()
        deletedIds.forEach { store.debtTransactions.remove(it) }
        store.clearDebtTxReferences(deletedIds)
    }

    override suspend fun repointDebtTransactions(fromDebtId: Long, toDebtId: Long) {
        store.debtTransactions.keys.toList().forEach { id ->
            val t = store.debtTransactions[id] ?: return@forEach
            if (t.debtId == fromDebtId) store.debtTransactions[id] = t.copy(debtId = toDebtId)
        }
    }

    override suspend fun deleteAllDebtTransactions() {
        val deletedIds = store.debtTransactions.keys.toSet()
        store.debtTransactions.clear()
        store.clearDebtTxReferences(deletedIds)
    }
}
