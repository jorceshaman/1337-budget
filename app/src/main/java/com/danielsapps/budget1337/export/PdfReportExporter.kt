package com.danielsapps.budget1337.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.MonthlyPaycheckPlan
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil

/**
 * Generates a vector PDF report featuring:
 * - Page 1 (Landscape): Monthly Calendar View with color-coded Income/Payroll & Bills/Debt items.
 * - Page 2+ (Portrait): Paycheck Allocation Plan (with split bills & "Save for" notes),
 *   Checking & Savings Accounts, Savings Goals, Itemized Schedule, and Debts & APR Overview.
 */
object PdfReportExporter {

    private const val LANDSCAPE_WIDTH = 792
    private const val LANDSCAPE_HEIGHT = 612
    private const val PORTRAIT_WIDTH = 612
    private const val PORTRAIT_HEIGHT = 792
    private const val SUMMARY_CARD_WIDTH = 118f
    private const val SUMMARY_CARD_HEIGHT = 36f

    private val colorPrimary = Color.rgb(15, 118, 110)     // Deep Teal
    private val colorIncome = Color.rgb(21, 128, 61)       // Green
    private val colorIncomeBg = Color.rgb(220, 252, 231)
    private val colorExpense = Color.rgb(185, 28, 28)      // Red
    private val colorExpenseBg = Color.rgb(254, 226, 226)
    private val colorAmber = Color.rgb(180, 83, 9)         // Save-aside accent
    private val colorSlateDark = Color.rgb(30, 41, 59)
    private val colorSlateMuted = Color.rgb(100, 116, 139)
    private val colorGridLine = Color.rgb(203, 213, 225)
    private val colorHeaderBg = Color.rgb(241, 245, 249)

    fun exportMonthlyPdf(
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity> = emptyList(),
        paycheckPlan: MonthlyPaycheckPlan? = null,
        debtPromos: List<DebtPromoEntity> = emptyList()
    ): ByteArray {
        val document = PdfDocument()
        try {
            drawCalendarPage(document, yearMonth, occurrences)
            drawDetailsAndDebtsPages(document, yearMonth, occurrences, items, debts, accounts, paycheckPlan, debtPromos)

            val output = ByteArrayOutputStream()
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
        }
    }

    private fun drawCalendarPage(
        document: PdfDocument,
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(LANDSCAPE_WIDTH, LANDSCAPE_HEIGHT, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val margin = 28f
        val contentWidth = LANDSCAPE_WIDTH - margin * 2

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val summaryLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateMuted
            textSize = 9.5f
        }
        val summaryValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top Header with 1337 brand badge
        val badgeSize = 32f
        val badgeTop = margin + 3f
        drawBrandBadge(canvas, margin, badgeTop, badgeSize)

        val headerTextX = margin + badgeSize + 10f
        canvas.drawText("1337 Budgeting", headerTextX, margin + 13f, subtitlePaint)
        canvas.drawText(
            "${Formatters.formatYearMonth(yearMonth)} — Calendar View",
            headerTextX,
            margin + 33f,
            titlePaint
        )

        val totalIncome = occurrences.filter { it.item.kind.isIncome }.sumOf { it.amountCents }
        val totalExpense = occurrences.filter { it.item.kind.isExpense }.sumOf { it.amountCents }
        val netCents = totalIncome - totalExpense

        // Summary pills on top-right
        val cardGap = 8f
        val cardsStartX = LANDSCAPE_WIDTH - margin - (SUMMARY_CARD_WIDTH * 3 + cardGap * 2)
        val cardTop = margin + 2f
        drawSummaryBox(canvas, cardsStartX, cardTop, "INCOME", Formatters.formatCents(totalIncome), colorIncome, summaryLabelPaint, summaryValPaint)
        drawSummaryBox(canvas, cardsStartX + SUMMARY_CARD_WIDTH + cardGap, cardTop, "BILLS & DEBTS", Formatters.formatCents(totalExpense), colorExpense, summaryLabelPaint, summaryValPaint)
        drawSummaryBox(
            canvas,
            cardsStartX + (SUMMARY_CARD_WIDTH + cardGap) * 2,
            cardTop,
            "LEFT OVER",
            Formatters.formatSignedCents(netCents),
            if (netCents >= 0) colorIncome else colorExpense,
            summaryLabelPaint,
            summaryValPaint
        )

        // Calendar Grid dimensions
        val gridTop = margin + 48f
        val dayHeaderHeight = 20f
        val gridHeight = LANDSCAPE_HEIGHT - gridTop - margin - 14f
        val firstOfMonth = yearMonth.atDay(1)
        val leadingBlankDays = if (firstOfMonth.dayOfWeek == DayOfWeek.SUNDAY) 0 else firstOfMonth.dayOfWeek.value
        val totalCells = leadingBlankDays + yearMonth.lengthOfMonth()
        val rows = ceil(totalCells / 7.0).toInt().coerceAtLeast(5)
        val colWidth = contentWidth / 7f
        val rowHeight = (gridHeight - dayHeaderHeight) / rows

        val headerBgPaint = Paint().apply { color = colorHeaderBg }
        canvas.drawRect(margin, gridTop, margin + contentWidth, gridTop + dayHeaderHeight, headerBgPaint)

        val dayHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val dayNames = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
        dayNames.forEachIndexed { i, label ->
            val cx = margin + i * colWidth + colWidth / 2f
            canvas.drawText(label, cx, gridTop + 13.5f, dayHeaderPaint)
        }

        val gridLinePaint = Paint().apply {
            color = colorGridLine
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val dayNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7.4f
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val outOfMonthPaint = Paint().apply {
            color = Color.rgb(248, 250, 252)
        }

        val byDate = occurrences.groupBy { it.date }
        val bodyTop = gridTop + dayHeaderHeight

        for (row in 0 until rows) {
            for (col in 0 until 7) {
                val cellIndex = row * 7 + col
                val dayNum = cellIndex - leadingBlankDays + 1
                val left = margin + col * colWidth
                val top = bodyTop + row * rowHeight
                val right = left + colWidth
                val bottom = top + rowHeight

                if (dayNum !in 1..yearMonth.lengthOfMonth()) {
                    canvas.drawRect(left, top, right, bottom, outOfMonthPaint)
                } else {
                    val date = LocalDate.of(yearMonth.year, yearMonth.month, dayNum)
                    canvas.drawText(dayNum.toString(), left + 4f, top + 11f, dayNumPaint)

                    val dayItems = byDate[date].orEmpty()
                    val pillHeight = 11.5f
                    val pillGap = 2f
                    val maxPills = ((rowHeight - 16f) / (pillHeight + pillGap)).toInt().coerceAtLeast(1)

                    dayItems.take(maxPills).forEachIndexed { idx, occ ->
                        val pillTop = top + 14f + idx * (pillHeight + pillGap)
                        val pillRect = RectF(left + 2.5f, pillTop, right - 2.5f, pillTop + pillHeight)
                        pillPaint.color = if (occ.item.kind.isIncome) colorIncomeBg else colorExpenseBg
                        canvas.drawRoundRect(pillRect, 2.5f, 2.5f, pillPaint)

                        itemTextPaint.color = if (occ.item.kind.isIncome) colorIncome else colorExpense
                        val checkPrefix = if (occ.isCompleted) "✓ " else ""
                        val amt = Formatters.formatCents(occ.amountCents)
                        val label = truncateText("$checkPrefix${occ.item.title} $amt", itemTextPaint, colWidth - 9f)
                        canvas.drawText(label, left + 4.5f, pillTop + 8.5f, itemTextPaint)
                    }

                    if (dayItems.size > maxPills) {
                        itemTextPaint.color = colorSlateMuted
                        canvas.drawText(
                            "+${dayItems.size - maxPills} more",
                            left + 4.5f,
                            bottom - 3f,
                            itemTextPaint
                        )
                    }
                }
                canvas.drawRect(left, top, right, bottom, gridLinePaint)
            }
        }
        canvas.drawRect(margin, gridTop, margin + contentWidth, bodyTop + rows * rowHeight, gridLinePaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateMuted
            textSize = 8f
        }
        canvas.drawText(
            "Generated by 1337 Budgeting  •  Green = Income/Paychecks  •  Red = Bills/Debts  •  ✓ = Paid/Received",
            margin,
            LANDSCAPE_HEIGHT - 12f,
            footerPaint
        )

        document.finishPage(page)
    }

    private fun drawBrandBadge(canvas: Canvas, x: Float, y: Float, size: Float) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val rect = RectF(x, y, x + size, y + size)
        canvas.drawRoundRect(rect, size * 0.22f, size * 0.22f, bg)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("1337", x + size / 2f, y + size * 0.55f, textPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 212, 191)
            strokeWidth = (size * 0.065f).coerceAtLeast(1.4f)
            strokeCap = Paint.Cap.ROUND
        }
        val inset = size * 0.20f
        canvas.drawLine(x + inset, y + size * 0.74f, x + size - inset, y + size * 0.74f, accentPaint)
    }

    private fun drawSummaryBox(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        valueColor: Int,
        labelPaint: Paint,
        valuePaint: Paint
    ) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorHeaderBg }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGridLine
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val rect = RectF(x, y, x + SUMMARY_CARD_WIDTH, y + SUMMARY_CARD_HEIGHT)
        canvas.drawRoundRect(rect, 5f, 5f, bg)
        canvas.drawRoundRect(rect, 5f, 5f, border)
        canvas.drawText(label, x + 7f, y + 13f, labelPaint)
        valuePaint.color = valueColor
        canvas.drawText(value, x + 7f, y + 29f, valuePaint)
    }

    private fun drawDetailsAndDebtsPages(
        document: PdfDocument,
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity>,
        paycheckPlan: MonthlyPaycheckPlan?,
        debtPromos: List<DebtPromoEntity>
    ) {
        val margin = 32f
        val contentWidth = PORTRAIT_WIDTH - margin * 2
        val debtMap = debts.associateBy { it.id }
        val promosByDebtId = debtPromos.groupBy { it.debtId }
        val itemsByDebtId = items.filter { it.linkedDebtId != null }.groupBy { it.linkedDebtId!! }

        var pageNum = 2
        var page = document.startPage(PdfDocument.PageInfo.Builder(PORTRAIT_WIDTH, PORTRAIT_HEIGHT, pageNum).create())
        var canvas = page.canvas
        var y = margin

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = colorGridLine
            strokeWidth = 0.7f
        }
        val bgHeader = Paint().apply { color = colorHeaderBg }

        fun ensureSpace(needed: Float) {
            if (y + needed > PORTRAIT_HEIGHT - margin) {
                document.finishPage(page)
                pageNum++
                page = document.startPage(PdfDocument.PageInfo.Builder(PORTRAIT_WIDTH, PORTRAIT_HEIGHT, pageNum).create())
                canvas = page.canvas
                y = margin
            }
        }

        drawBrandBadge(canvas, margin, y - 3f, 22f)
        canvas.drawText("1337 Budgeting — ${Formatters.formatYearMonth(yearMonth)} Details", margin + 30f, y + 14f, headerPaint)
        y += 30f

        // Section 1: Accounts
        if (accounts.isNotEmpty()) {
            ensureSpace(46f)
            canvas.drawText("Accounts (${Formatters.pluralize(accounts.size, "account")})", margin, y, sectionPaint)
            y += 14f

            val aType = margin + 220f
            val aBal = PORTRAIT_WIDTH - margin
            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            canvas.drawText("Account Name", margin + 2f, y, colHeadPaint)
            canvas.drawText("Type", aType, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Current Balance", aBal - 2f, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.LEFT
            y += 14f

            for (acc in accounts) {
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                canvas.drawText(truncateText(acc.name, rowPaint, 210f), margin + 2f, y, rowPaint)
                canvas.drawText(acc.type.displayName, aType, y, rowPaint)
                rowPaint.color = if (acc.balanceCents >= 0L) colorIncome else colorExpense
                rowPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(Formatters.formatCents(acc.balanceCents), aBal - 2f, y, rowPaint)
                rowPaint.textAlign = Paint.Align.LEFT
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
            y += 12f
        }

        // Section 2: Paycheck Allocation Plan (Bills + Split Parts + Goal Savings)
        if (paycheckPlan != null && paycheckPlan.buckets.isNotEmpty()) {
            ensureSpace(50f)
            canvas.drawText("Paycheck Plan (${Formatters.pluralize(paycheckPlan.buckets.size, "paycheck")})", margin, y, sectionPaint)
            y += 15f

            val pSplit = margin + 170f
            val pNote = margin + 215f
            val pAmt = PORTRAIT_WIDTH - margin

            for (bucket in paycheckPlan.buckets) {
                ensureSpace(34f)
                canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 6f, bgHeader)
                colHeadPaint.color = colorSlateDark
                val headerLabel = "${Formatters.formatMonthDay(bucket.paycheckOccurrence.date)} — ${bucket.paycheckOccurrence.item.title} (${Formatters.formatCents(bucket.paycheckAmountCents)})"
                canvas.drawText(truncateText(headerLabel, colHeadPaint, 360f), margin + 3f, y + 1f, colHeadPaint)
                colHeadPaint.textAlign = Paint.Align.RIGHT
                colHeadPaint.color = if (bucket.leftoverAfterGoalsCents >= 0L) colorIncome else colorExpense
                canvas.drawText("Leftover: ${Formatters.formatSignedCents(bucket.leftoverAfterGoalsCents)}", pAmt - 3f, y + 1f, colHeadPaint)
                colHeadPaint.textAlign = Paint.Align.LEFT
                colHeadPaint.color = colorSlateDark
                y += 16f

                for (alloc in bucket.billAllocations) {
                    ensureSpace(15f)
                    rowPaint.color = colorSlateDark
                    canvas.drawText(truncateText(alloc.billOccurrence.item.title, rowPaint, 162f), margin + 4f, y, rowPaint)
                    rowPaint.color = if (alloc.isSplit) colorAmber else colorSlateMuted
                    canvas.drawText(if (alloc.isSplit) alloc.fractionLabel else "Full", pSplit, y, rowPaint)
                    rowPaint.color = colorSlateMuted
                    canvas.drawText(truncateText(alloc.actionNote, rowPaint, pAmt - pNote - 64f), pNote, y, rowPaint)
                    rowPaint.color = colorExpense
                    rowPaint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("-${Formatters.formatCents(alloc.allocatedAmountCents)}", pAmt - 2f, y, rowPaint)
                    rowPaint.textAlign = Paint.Align.LEFT
                    canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                    y += 14f
                }

                for (goalAlloc in bucket.goalAllocations) {
                    ensureSpace(15f)
                    rowPaint.color = colorPrimary
                    canvas.drawText(truncateText("Goal: ${goalAlloc.goal.name}", rowPaint, 162f), margin + 4f, y, rowPaint)
                    canvas.drawText("Goal", pSplit, y, rowPaint)
                    rowPaint.color = colorSlateMuted
                    canvas.drawText(truncateText(goalAlloc.actionNote, rowPaint, pAmt - pNote - 64f), pNote, y, rowPaint)
                    rowPaint.color = colorPrimary
                    rowPaint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("-${Formatters.formatCents(goalAlloc.suggestedAmountCents)}", pAmt - 2f, y, rowPaint)
                    rowPaint.textAlign = Paint.Align.LEFT
                    canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                    y += 14f
                }

                for (debtAlloc in bucket.priorityDebtAllocations) {
                    ensureSpace(15f)
                    val rankTag = if (debtAlloc.priorityRank > 0) "#${debtAlloc.priorityRank}" else "Priority"
                    rowPaint.color = colorAmber
                    canvas.drawText(truncateText("Debt: ${debtAlloc.debt.name}", rowPaint, 162f), margin + 4f, y, rowPaint)
                    canvas.drawText(rankTag, pSplit, y, rowPaint)
                    rowPaint.color = colorSlateMuted
                    canvas.drawText(truncateText(debtAlloc.actionNote, rowPaint, pAmt - pNote - 64f), pNote, y, rowPaint)
                    rowPaint.color = colorAmber
                    rowPaint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("-${Formatters.formatCents(debtAlloc.suggestedAmountCents)}", pAmt - 2f, y, rowPaint)
                    rowPaint.textAlign = Paint.Align.LEFT
                    canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                    y += 14f
                }
                y += 8f
            }
            y += 6f
        }

        // Section 3: Savings Goals
        val goalSummaries = paycheckPlan?.goalSummaries.orEmpty()
        if (goalSummaries.isNotEmpty()) {
            ensureSpace(46f)
            canvas.drawText("Savings Goals (${goalSummaries.size})", margin, y, sectionPaint)
            y += 14f

            val gDate = margin + 150f
            val gSaved = margin + 230f
            val gTarget = margin + 310f
            val gChecks = margin + 390f
            val gPerCheck = PORTRAIT_WIDTH - margin

            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            canvas.drawText("Goal", margin + 2f, y, colHeadPaint)
            canvas.drawText("Target Date", gDate, y, colHeadPaint)
            canvas.drawText("Saved", gSaved, y, colHeadPaint)
            canvas.drawText("Target", gTarget, y, colHeadPaint)
            canvas.drawText("Checks", gChecks, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Per Check", gPerCheck - 2f, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.LEFT
            y += 14f

            for (gs in goalSummaries) {
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                canvas.drawText(truncateText(gs.goal.name, rowPaint, 142f), margin + 2f, y, rowPaint)
                canvas.drawText(Formatters.formatDate(gs.targetDate), gDate, y, rowPaint)
                canvas.drawText(Formatters.formatCents(gs.goal.savedAmountCents), gSaved, y, rowPaint)
                canvas.drawText(Formatters.formatCents(gs.goal.targetAmountCents), gTarget, y, rowPaint)
                canvas.drawText(gs.paychecksUntilGoal.toString(), gChecks, y, rowPaint)
                rowPaint.color = colorPrimary
                rowPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(Formatters.formatCents(gs.suggestedPerCheckCents), gPerCheck - 2f, y, rowPaint)
                rowPaint.textAlign = Paint.Align.LEFT
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
            y += 12f
        }

        // Section 4: Itemized Monthly Schedule
        ensureSpace(46f)
        canvas.drawText("Itemized Schedule (${Formatters.pluralize(occurrences.size, "entry", "entries")})", margin, y, sectionPaint)
        y += 14f

        val colTitle = margin + 68f
        val colType = margin + 235f
        val colDebt = margin + 325f
        val colStatus = margin + 415f
        val colAmt = PORTRAIT_WIDTH - margin

        canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
        canvas.drawText("Date", margin + 2f, y, colHeadPaint)
        canvas.drawText("Item", colTitle, y, colHeadPaint)
        canvas.drawText("Type", colType, y, colHeadPaint)
        canvas.drawText("Linked Debt", colDebt, y, colHeadPaint)
        canvas.drawText("Status", colStatus, y, colHeadPaint)
        colHeadPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Amount", colAmt - 2f, y, colHeadPaint)
        colHeadPaint.textAlign = Paint.Align.LEFT
        y += 14f

        if (occurrences.isEmpty()) {
            rowPaint.color = colorSlateMuted
            canvas.drawText("No scheduled bills or income for this month.", margin, y, rowPaint)
            rowPaint.color = colorSlateDark
            y += 18f
        } else {
            for (occ in occurrences) {
                ensureSpace(16f)
                val status = if (occ.isCompleted) (if (occ.item.kind.isIncome) "Received" else "Paid") else "Pending"
                val linkedDebt = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: "—"
                val amtStr = if (occ.item.kind.isIncome) {
                    "+${Formatters.formatCents(occ.amountCents)}"
                } else {
                    "-${Formatters.formatCents(occ.amountCents)}"
                }

                rowPaint.color = colorSlateDark
                canvas.drawText(Formatters.formatMonthDay(occ.date), margin + 2f, y, rowPaint)
                canvas.drawText(truncateText(occ.item.title, rowPaint, 160f), colTitle, y, rowPaint)
                canvas.drawText(occ.item.kind.displayName, colType, y, rowPaint)
                canvas.drawText(truncateText(linkedDebt, rowPaint, 84f), colDebt, y, rowPaint)
                canvas.drawText(status, colStatus, y, rowPaint)

                rowPaint.color = if (occ.item.kind.isIncome) colorIncome else colorExpense
                rowPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(amtStr, colAmt - 2f, y, rowPaint)
                rowPaint.textAlign = Paint.Align.LEFT

                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        // Section 5: Cards & Loans Summary
        y += 18f
        ensureSpace(50f)
        canvas.drawText("Cards & Loans (${Formatters.pluralize(debts.size, "account")})", margin, y, sectionPaint)
        y += 14f

        val dName = margin
        val dBal = margin + 150f
        val dApr = margin + 235f
        val dEstInt = margin + 295f
        val dAuto = margin + 375f
        val dLinked = margin + 445f

        canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
        canvas.drawText("Card / Loan", dName + 2f, y, colHeadPaint)
        canvas.drawText("Balance", dBal, y, colHeadPaint)
        canvas.drawText("APR", dApr, y, colHeadPaint)
        canvas.drawText("Mo. Interest", dEstInt, y, colHeadPaint)
        canvas.drawText("Auto Int.", dAuto, y, colHeadPaint)
        canvas.drawText("Linked Item", dLinked, y, colHeadPaint)
        y += 14f

        if (debts.isEmpty()) {
            rowPaint.color = colorSlateMuted
            canvas.drawText("No cards or loans recorded.", margin, y, rowPaint)
        } else {
            for (debt in debts) {
                ensureSpace(16f)
                val estInt = DebtInterestEngine.calculateDebtMonthlyInterestCents(debt, promosByDebtId[debt.id].orEmpty())
                val linked = itemsByDebtId[debt.id].orEmpty().joinToString(", ") { it.title }.ifEmpty { "—" }

                rowPaint.color = colorSlateDark
                canvas.drawText(truncateText("${debt.name} (${debt.debtType.displayName})", rowPaint, 142f), dName + 2f, y, rowPaint)
                canvas.drawText(Formatters.formatCents(debt.currentBalanceCents), dBal, y, rowPaint)
                canvas.drawText(Formatters.formatApr(debt.aprBasisPoints), dApr, y, rowPaint)
                canvas.drawText(Formatters.formatCents(estInt), dEstInt, y, rowPaint)
                canvas.drawText(if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) "On (${Formatters.ordinalSuffix(debt.interestDayOfMonth)})" else "Off", dAuto, y, rowPaint)
                canvas.drawText(truncateText(linked, rowPaint, PORTRAIT_WIDTH - margin - dLinked), dLinked, y, rowPaint)

                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        val activePromos = debtPromos.filter { it.currentBalanceCents > 0L }
        if (activePromos.isNotEmpty()) {
            y += 16f
            ensureSpace(50f)
            canvas.drawText("Special Financing (0% APR Promos)", margin, y, sectionPaint)
            y += 14f

            val pCard = margin
            val pPromo = margin + 125f
            val pBal = margin + 255f
            val pEnd = margin + 335f
            val pReq = PORTRAIT_WIDTH - margin

            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            canvas.drawText("Card", pCard + 2f, y, colHeadPaint)
            canvas.drawText("Promo Plan", pPromo, y, colHeadPaint)
            canvas.drawText("Balance", pBal, y, colHeadPaint)
            canvas.drawText("Payoff By", pEnd, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Required / Mo", pReq - 2f, y, colHeadPaint)
            colHeadPaint.textAlign = Paint.Align.LEFT
            y += 14f

            for (promo in activePromos) {
                val parent = debtMap[promo.debtId] ?: continue
                val summary = DebtInterestEngine.computePromoSummary(promo, parent, items)
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                canvas.drawText(truncateText(parent.name, rowPaint, 118f), pCard + 2f, y, rowPaint)
                canvas.drawText(truncateText(promo.name, rowPaint, 122f), pPromo, y, rowPaint)
                canvas.drawText(Formatters.formatCents(promo.currentBalanceCents), pBal, y, rowPaint)
                canvas.drawText(Formatters.formatDate(summary.endDate), pEnd, y, rowPaint)
                rowPaint.color = colorPrimary
                rowPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(Formatters.formatCents(summary.requiredMonthlyPaymentCents), pReq - 2f, y, rowPaint)
                rowPaint.textAlign = Paint.Align.LEFT
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        document.finishPage(page)
    }

    private fun truncateText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val available = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(0f)
        val count = paint.breakText(text, true, available, null).coerceAtLeast(1)
        return text.substring(0, count.coerceAtMost(text.length)) + ellipsis
    }
}
