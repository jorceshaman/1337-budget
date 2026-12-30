package com.danielsapps.budget1337.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.danielsapps.budget1337.BudgetApplication
import com.danielsapps.budget1337.MainActivity
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.repository.BudgetRepository
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinCredentialStore
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager
import com.danielsapps.budget1337.ui.theme.AppPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

class BudgetAutomationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val budgetApp = applicationContext as? BudgetApplication
            val db = budgetApp?.database ?: BudgetDatabase.getInstance(applicationContext)
            val repo = budgetApp?.repository ?: BudgetRepository(db)
            repo.runAutomatedUpdates()

            // Optional daily SimpleFIN sync (respecting 20h cooldown; silently skips offline failures)
            val credStore = budgetApp?.simpleFinCredentialStore ?: SimpleFinCredentialStore(applicationContext)
            if (credStore.isConnected() && credStore.isAutoSyncDailyEnabled()) {
                val nowMs = System.currentTimeMillis()
                val lastSync = credStore.getLastSyncEpochMillis() ?: 0L
                val minIntervalMs = TimeUnit.HOURS.toMillis(20)
                if (nowMs - lastSync >= minIntervalMs) {
                    val accessUrl = credStore.getAccessUrl()
                    if (!accessUrl.isNullOrBlank()) {
                        val matchTx = credStore.isMatchPostedTransactionsEnabled()
                        val startSec = Instant.now().minus(30, ChronoUnit.DAYS).epochSecond
                        val fetched = SimpleFinClient.fetchAccountSet(
                            accessUrl = accessUrl,
                            startDateEpochSeconds = startSec,
                            balancesOnly = false
                        )
                        fetched.onSuccess { accountSet ->
                            repo.syncSimpleFinAccountSet(
                                accountSet = accountSet,
                                matchPostedTransactions = matchTx,
                                syncTimestampMillis = nowMs
                            )
                            credStore.setLastSyncEpochMillis(nowMs)
                        }
                    }
                }
            }

            // Optional local due-bill & 0% promo notifications
            sendLocalRemindersIfEnabled(AppLocaleManager.wrapContext(applicationContext), db)

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun sendLocalRemindersIfEnabled(context: Context, db: BudgetDatabase) {
        val settings = AppPreferences.load(context)
        if (!settings.billRemindersEnabled && !settings.promoRemindersEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureNotificationChannel(context)
        val scheduleDao = db.scheduleDao()
        val debtDao = db.debtDao()
        val today = LocalDate.now()

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Fetch shared schedule & debt data once when either reminder channel is enabled
        val items = scheduleDao.getAllBudgetItemsOnce()
        val records = scheduleDao.getOccurrencesInWindow(today.minusDays(45).toEpochDay())
        val debts = debtDao.getAllDebtsOnce()
        val promos = debtDao.getAllDebtPromosOnce()
        val recordMap = records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val zeroBalanceDebtIds = debts.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()
        val zeroBalancePromoIds = promos.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()

        if (settings.billRemindersEnabled) {
            val upcoming = RecurrenceCalculator.generateOccurrencesForRange(
                items = items,
                records = records,
                rangeStart = today,
                rangeEnd = today.plusDays(settings.reminderDaysAhead.toLong()),
                recordMap = recordMap,
                zeroBalanceDebtIds = zeroBalanceDebtIds,
                zeroBalancePromoIds = zeroBalancePromoIds
            ).filter { it.item.kind.isExpense && !it.isCompleted && !it.isSkipped }

            if (upcoming.isNotEmpty()) {
                val totalDue = upcoming.sumOf { it.amountCents }
                val title = if (upcoming.size == 1) {
                    context.getString(R.string.notif_bill_due_single, upcoming.first().item.title)
                } else {
                    context.getString(R.string.notif_bill_due_multi, upcoming.size, Formatters.formatCents(totalDue))
                }
                val body = upcoming.take(3).joinToString(" • ") { occ ->
                    context.getString(
                        R.string.notif_bill_due_item,
                        occ.item.title,
                        Formatters.formatCents(occ.amountCents),
                        Formatters.formatDate(occ.date)
                    )
                }
                val notif = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(contentPendingIntent)
                    .setAutoCancel(true)
                    .build()
                runCatching {
                    NotificationManagerCompat.from(context).notify(NOTIF_ID_BILLS, notif)
                }
            }
        }

        if (settings.promoRemindersEnabled) {
            val breakdowns = DebtInterestEngine.computeDebtBreakdowns(
                debts = debts,
                allPromos = promos,
                allItems = items,
                records = records,
                today = today,
                recordMap = recordMap
            )
            val alertPromos = debts.flatMap { debt ->
                breakdowns[debt.id]
                    ?.promoSummaries
                    .orEmpty()
                    .filter { !it.isPaidOff && (it.isExpired || it.daysRemaining <= 30L || it.isUnderBudgeted) }
                    .map { debt.name to it }
            }
            if (alertPromos.isNotEmpty()) {
                val first = alertPromos.first()
                val title = if (alertPromos.size == 1) {
                    context.getString(R.string.notif_promo_due_single, first.second.promo.name)
                } else {
                    context.getString(R.string.notif_promo_due_multi, alertPromos.size)
                }
                val body = alertPromos.take(3).joinToString(" • ") { (debtName, summary) ->
                    context.getString(
                        R.string.notif_promo_due_item,
                        debtName,
                        summary.promo.name,
                        Formatters.formatCents(summary.requiredMonthlyPaymentCents)
                    )
                }
                val notif = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(contentPendingIntent)
                    .setAutoCancel(true)
                    .build()
                runCatching {
                    NotificationManagerCompat.from(context).notify(NOTIF_ID_PROMOS, notif)
                }
            }
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "budget_1337_daily_automation"
        const val CHANNEL_ID_REMINDERS = "budget_1337_reminders"
        private const val NOTIF_ID_BILLS = 13371
        private const val NOTIF_ID_PROMOS = 13372

        fun ensureNotificationChannel(context: Context) {
            val localizedContext = AppLocaleManager.wrapContext(context)
            val manager = localizedContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID_REMINDERS,
                localizedContext.getString(R.string.notif_channel_reminders_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_reminders_desc)
            }
            manager.createNotificationChannel(channel)
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BudgetAutomationWorker>(
                repeatInterval = 1,
                repeatIntervalTimeUnit = TimeUnit.DAYS
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
