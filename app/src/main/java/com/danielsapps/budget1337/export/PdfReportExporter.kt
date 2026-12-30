package com.danielsapps.budget1337.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.MonthlyPaycheckPlan
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.ui.i18n.pluralString
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil

/**
 * Generates a vector PDF report featuring:
 * - Page 1 (Landscape): Monthly Calendar View with color-coded Income/Payroll & Bills/Debt items.
 * - Page 2+ (Portrait): Paycheck Allocation Plan (with split bills & "Save for" notes),
 *   Checking & Savings Accounts, Savings Goals, Itemized Schedule, and Debts & APR Overview.
 *
 * Uses [TextPaint] + [StaticLayout.Builder] for single-line rendering so RTL (Arabic, Hebrew,
 * Persian, Urdu), Indic, CJK, and Thai scripts shape cleanly without clipping or crashes.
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

    private fun s(context: Context?, resId: Int, fallback: String, vararg args: Any): String {
        if (context == null) {
            return if (args.isEmpty()) fallback else String.format(Locale.US, fallback, *args)
        }
        return if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
    }

    private fun drawSingleLineText(
        canvas: Canvas,
        text: String,
        x: Float,
        baselineY: Float,
        maxWidth: Float,
        paint: TextPaint,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ) {
        val safeWidth = maxWidth.toInt().coerceAtLeast(1)
        val safeText = text.replace('\n', ' ')
        val layout = StaticLayout.Builder
            .obtain(safeText, 0, safeText.length, paint, safeWidth)
            .setAlignment(alignment)
            .setIncludePad(false)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val lineBaseline = layout.getLineBaseline(0).toFloat()
        canvas.save()
        canvas.translate(x, baselineY - lineBaseline)
        layout.draw(canvas)
        canvas.restore()
    }

    fun exportMonthlyPdf(
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity> = emptyList(),
        paycheckPlan: MonthlyPaycheckPlan? = null,
        debtPromos: List<DebtPromoEntity> = emptyList(),
        context: Context? = null
    ): ByteArray {
        val document = PdfDocument()
        try {
            drawCalendarPage(document, yearMonth, occurrences, context)
            drawDetailsAndDebtsPages(document, yearMonth, occurrences, items, debts, accounts, paycheckPlan, debtPromos, context)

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
        occurrences: List<ScheduledOccurrence>,
        context: Context?
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(LANDSCAPE_WIDTH, LANDSCAPE_HEIGHT, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val margin = 28f
        val contentWidth = LANDSCAPE_WIDTH - margin * 2

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val summaryLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateMuted
            textSize = 9.5f
        }
        val summaryValPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top Header with 1337 brand badge
        val badgeSize = 32f
        val badgeTop = margin + 3f
        drawBrandBadge(canvas, margin, badgeTop, badgeSize)

        val headerTextX = margin + badgeSize + 10f
        val totalIncome = occurrences.filter { it.item.kind.isIncome }.sumOf { it.amountCents }
        val totalExpense = occurrences.filter { it.item.kind.isExpense }.sumOf { it.amountCents }
        val netCents = totalIncome - totalExpense

        val cardGap = 8f
        val cardsStartX = LANDSCAPE_WIDTH - margin - (SUMMARY_CARD_WIDTH * 3 + cardGap * 2)
        val maxHeaderTextWidth = (cardsStartX - headerTextX - 10f).coerceAtLeast(100f)

        drawSingleLineText(
            canvas,
            s(context, R.string.app_name, "1337 Budgeting"),
            headerTextX,
            margin + 13f,
            maxHeaderTextWidth,
            subtitlePaint
        )
        drawSingleLineText(
            canvas,
            s(context, R.string.pdf_calendar_title, "%1\$s — Calendar View", Formatters.formatYearMonth(yearMonth)),
            headerTextX,
            margin + 33f,
            maxHeaderTextWidth,
            titlePaint
        )

        val cardTop = margin + 2f
        drawSummaryBox(
            canvas,
            cardsStartX,
            cardTop,
            s(context, R.string.pdf_summary_income, "INCOME"),
            Formatters.formatCents(totalIncome),
            colorIncome,
            summaryLabelPaint,
            summaryValPaint
        )
        drawSummaryBox(
            canvas,
            cardsStartX + SUMMARY_CARD_WIDTH + cardGap,
            cardTop,
            s(context, R.string.pdf_summary_bills_debts, "BILLS & DEBTS"),
            Formatters.formatCents(totalExpense),
            colorExpense,
            summaryLabelPaint,
            summaryValPaint
        )
        drawSummaryBox(
            canvas,
            cardsStartX + (SUMMARY_CARD_WIDTH + cardGap) * 2,
            cardTop,
            s(context, R.string.pdf_summary_left_over, "LEFT OVER"),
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

        val dayHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val locale = Locale.getDefault()
        val orderedDays = listOf(
            DayOfWeek.SUNDAY,
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY
        )
        orderedDays.forEachIndexed { i, dow ->
            val label = dow.getDisplayName(TextStyle.SHORT, locale).uppercase(locale)
            drawSingleLineText(
                canvas,
                label,
                margin + i * colWidth + 2f,
                gridTop + 13.5f,
                colWidth - 4f,
                dayHeaderPaint,
                Layout.Alignment.ALIGN_CENTER
            )
        }

        val gridLinePaint = Paint().apply {
            color = colorGridLine
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val dayNumPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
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
                    drawSingleLineText(canvas, dayNum.toString(), left + 4f, top + 11f, colWidth - 8f, dayNumPaint)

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
                        drawSingleLineText(
                            canvas,
                            "$checkPrefix${occ.item.title} $amt",
                            left + 4.5f,
                            pillTop + 8.5f,
                            colWidth - 9f,
                            itemTextPaint
                        )
                    }

                    if (dayItems.size > maxPills) {
                        itemTextPaint.color = colorSlateMuted
                        val moreLabel = s(context, R.string.label_more_count, "+%1\$d more", dayItems.size - maxPills)
                        drawSingleLineText(canvas, moreLabel, left + 4.5f, bottom - 3f, colWidth - 9f, itemTextPaint)
                    }
                }
                canvas.drawRect(left, top, right, bottom, gridLinePaint)
            }
        }
        canvas.drawRect(margin, gridTop, margin + contentWidth, bodyTop + rows * rowHeight, gridLinePaint)

        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateMuted
            textSize = 8f
        }
        drawSingleLineText(
            canvas,
            s(
                context,
                R.string.pdf_footer_legend,
                "Generated by 1337 Budgeting  •  Green = Income/Paychecks  •  Red = Bills/Debts  •  ✓ = Paid/Received"
            ),
            margin,
            LANDSCAPE_HEIGHT - 12f,
            contentWidth,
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
        labelPaint: TextPaint,
        valuePaint: TextPaint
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
        drawSingleLineText(canvas, label, x + 7f, y + 13f, SUMMARY_CARD_WIDTH - 14f, labelPaint)
        valuePaint.color = valueColor
        drawSingleLineText(canvas, value, x + 7f, y + 29f, SUMMARY_CARD_WIDTH - 14f, valuePaint)
    }

    private fun drawDetailsAndDebtsPages(
        document: PdfDocument,
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity>,
        paycheckPlan: MonthlyPaycheckPlan?,
        debtPromos: List<DebtPromoEntity>,
        context: Context?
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

        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colHeadPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorSlateDark
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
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
        drawSingleLineText(
            canvas,
            s(context, R.string.pdf_details_title, "1337 Budgeting — %1\$s Details", Formatters.formatYearMonth(yearMonth)),
            margin + 30f,
            y + 14f,
            contentWidth - 30f,
            headerPaint
        )
        y += 30f

        // Section 1: Accounts
        if (accounts.isNotEmpty()) {
            ensureSpace(46f)
            val accCount = if (context != null) {
                pluralString(context, accounts.size, R.string.count_account_one, R.string.count_account_other)
            } else {
                Formatters.pluralize(accounts.size, "account")
            }
            drawSingleLineText(canvas, s(context, R.string.pdf_section_accounts, "Accounts (%1\$s)", accCount), margin, y, contentWidth, sectionPaint)
            y += 14f

            val aType = margin + 220f
            val aBal = PORTRAIT_WIDTH - margin
            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            drawSingleLineText(canvas, s(context, R.string.export_col_account_name, "Account Name"), margin + 2f, y, 212f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_type, "Type"), aType, y, 160f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_current_balance, "Current Balance"), aType + 160f, y, aBal - aType - 162f, colHeadPaint, Layout.Alignment.ALIGN_OPPOSITE)
            y += 14f

            for (acc in accounts) {
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                drawSingleLineText(canvas, acc.name, margin + 2f, y, 210f, rowPaint)
                val typeName = context?.let { acc.type.localizedName(it) } ?: acc.type.displayName
                drawSingleLineText(canvas, typeName, aType, y, 160f, rowPaint)
                rowPaint.color = if (acc.balanceCents >= 0L) colorIncome else colorExpense
                drawSingleLineText(canvas, Formatters.formatCents(acc.balanceCents), aType + 160f, y, aBal - aType - 162f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
            y += 12f
        }

        // Section 2: Paycheck Allocation Plan
        if (paycheckPlan != null && paycheckPlan.buckets.isNotEmpty()) {
            ensureSpace(50f)
            val checkCount = if (context != null) {
                pluralString(context, paycheckPlan.buckets.size, R.string.count_paycheck_one, R.string.count_paycheck_other)
            } else {
                Formatters.pluralize(paycheckPlan.buckets.size, "paycheck")
            }
            drawSingleLineText(canvas, s(context, R.string.pdf_section_paycheck_plan, "Paycheck Plan (%1\$s)", checkCount), margin, y, contentWidth, sectionPaint)
            y += 15f

            val pSplit = margin + 170f
            val pNote = margin + 215f
            val pAmt = PORTRAIT_WIDTH - margin

            for (bucket in paycheckPlan.buckets) {
                ensureSpace(34f)
                canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 6f, bgHeader)
                colHeadPaint.color = colorSlateDark
                val headerLabel = "${Formatters.formatMonthDay(bucket.paycheckOccurrence.date)} — ${bucket.paycheckOccurrence.item.title} (${Formatters.formatCents(bucket.paycheckAmountCents)})"
                drawSingleLineText(canvas, headerLabel, margin + 3f, y + 1f, 360f, colHeadPaint)
                colHeadPaint.color = if (bucket.leftoverAfterGoalsCents >= 0L) colorIncome else colorExpense
                val leftoverText = s(context, R.string.pdf_leftover_value, "Leftover: %1\$s", Formatters.formatSignedCents(bucket.leftoverAfterGoalsCents))
                drawSingleLineText(canvas, leftoverText, margin + 365f, y + 1f, contentWidth - 368f, colHeadPaint, Layout.Alignment.ALIGN_OPPOSITE)
                colHeadPaint.color = colorSlateDark
                y += 16f

                for (alloc in bucket.billAllocations) {
                    ensureSpace(15f)
                    rowPaint.color = colorSlateDark
                    drawSingleLineText(canvas, alloc.billOccurrence.item.title, margin + 4f, y, 162f, rowPaint)
                    rowPaint.color = if (alloc.isSplit) colorAmber else colorSlateMuted
                    val splitText = if (alloc.isSplit) alloc.fractionLabel else s(context, R.string.label_full, "Full")
                    drawSingleLineText(canvas, splitText, pSplit, y, 42f, rowPaint)
                    rowPaint.color = colorSlateMuted
                    val noteText = context?.let { alloc.actionNoteUiText.asString(it) } ?: alloc.actionNote
                    drawSingleLineText(canvas, noteText, pNote, y, pAmt - pNote - 64f, rowPaint)
                    rowPaint.color = colorExpense
                    drawSingleLineText(canvas, "-${Formatters.formatCents(alloc.allocatedAmountCents)}", pAmt - 64f, y, 62f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
                    canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                    y += 14f
                }

                for (goalAlloc in bucket.goalAllocations) {
                    ensureSpace(15f)
                    rowPaint.color = colorPrimary
                    drawSingleLineText(canvas, s(context, R.string.export_goal_prefix, "Goal: %1\$s", goalAlloc.goal.name), margin + 4f, y, 162f, rowPaint)
                    drawSingleLineText(canvas, s(context, R.string.label_goal, "Goal"), pSplit, y, 42f, rowPaint)
                    rowPaint.color = colorSlateMuted
                    val noteText = context?.let { goalAlloc.actionNoteUiText.asString(it) } ?: goalAlloc.actionNote
                    drawSingleLineText(canvas, noteText, pNote, y, pAmt - pNote - 64f, rowPaint)
                    rowPaint.color = colorPrimary
                    drawSingleLineText(canvas, "-${Formatters.formatCents(goalAlloc.suggestedAmountCents)}", pAmt - 64f, y, 62f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
                    canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                    y += 14f
                }

                for (debtAlloc in bucket.priorityDebtAllocations) {
                    ensureSpace(15f)
                    val rankTag = if (debtAlloc.priorityRank > 0) "#${debtAlloc.priorityRank}" else s(context, R.string.label_priority, "Priority")
                    rowPaint.color = colorAmber
                    drawSingleLineText(canvas, s(context, R.string.export_debt_prefix, "Debt: %1\$s", debtAlloc.debt.name), margin + 4f, y, 162f, rowPaint)
                    drawSingleLineText(canvas, rankTag, pSplit, y, 42f, rowPaint)
                    rowPaint.color = colorSlateMuted
                    val noteText = context?.let { debtAlloc.actionNoteUiText.asString(it) } ?: debtAlloc.actionNote
                    drawSingleLineText(canvas, noteText, pNote, y, pAmt - pNote - 64f, rowPaint)
                    rowPaint.color = colorAmber
                    drawSingleLineText(canvas, "-${Formatters.formatCents(debtAlloc.suggestedAmountCents)}", pAmt - 64f, y, 62f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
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
            drawSingleLineText(canvas, s(context, R.string.pdf_section_savings_goals, "Savings Goals (%1\$d)", goalSummaries.size), margin, y, contentWidth, sectionPaint)
            y += 14f

            val gDate = margin + 150f
            val gSaved = margin + 230f
            val gTarget = margin + 310f
            val gChecks = margin + 390f
            val gPerCheck = PORTRAIT_WIDTH - margin

            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            drawSingleLineText(canvas, s(context, R.string.label_goal, "Goal"), margin + 2f, y, 144f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_target_date, "Target Date"), gDate, y, 76f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_saved, "Saved"), gSaved, y, 76f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_target, "Target"), gTarget, y, 76f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_checks, "Checks"), gChecks, y, 54f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_per_check, "Per Check"), gChecks + 54f, y, gPerCheck - gChecks - 56f, colHeadPaint, Layout.Alignment.ALIGN_OPPOSITE)
            y += 14f

            for (gs in goalSummaries) {
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                drawSingleLineText(canvas, gs.goal.name, margin + 2f, y, 142f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatDate(gs.targetDate), gDate, y, 76f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatCents(gs.goal.savedAmountCents), gSaved, y, 76f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatCents(gs.goal.targetAmountCents), gTarget, y, 76f, rowPaint)
                drawSingleLineText(canvas, gs.paychecksUntilGoal.toString(), gChecks, y, 54f, rowPaint)
                rowPaint.color = colorPrimary
                drawSingleLineText(canvas, Formatters.formatCents(gs.suggestedPerCheckCents), gChecks + 54f, y, gPerCheck - gChecks - 56f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
            y += 12f
        }

        // Section 4: Itemized Monthly Schedule
        ensureSpace(46f)
        val entryCount = if (context != null) {
            pluralString(context, occurrences.size, R.string.count_entry_one, R.string.count_entry_other)
        } else {
            Formatters.pluralize(occurrences.size, "entry", "entries")
        }
        drawSingleLineText(canvas, s(context, R.string.pdf_section_itemized_schedule, "Itemized Schedule (%1\$s)", entryCount), margin, y, contentWidth, sectionPaint)
        y += 14f

        val colTitle = margin + 68f
        val colType = margin + 235f
        val colDebt = margin + 325f
        val colStatus = margin + 415f
        val colAmt = PORTRAIT_WIDTH - margin

        canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
        drawSingleLineText(canvas, s(context, R.string.export_col_date, "Date"), margin + 2f, y, 64f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_item, "Item"), colTitle, y, 162f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_type, "Type"), colType, y, 86f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_linked_debt, "Linked Debt"), colDebt, y, 86f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_status, "Status"), colStatus, y, 62f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_amount, "Amount"), colStatus + 62f, y, colAmt - colStatus - 64f, colHeadPaint, Layout.Alignment.ALIGN_OPPOSITE)
        y += 14f

        if (occurrences.isEmpty()) {
            rowPaint.color = colorSlateMuted
            drawSingleLineText(canvas, s(context, R.string.pdf_empty_schedule, "No scheduled bills or income for this month."), margin, y, contentWidth, rowPaint)
            rowPaint.color = colorSlateDark
            y += 18f
        } else {
            for (occ in occurrences) {
                ensureSpace(16f)
                val status = if (occ.isCompleted) {
                    if (occ.item.kind.isIncome) s(context, R.string.label_received, "Received") else s(context, R.string.label_paid, "Paid")
                } else {
                    s(context, R.string.label_pending, "Pending")
                }
                val linkedDebt = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: "—"
                val amtStr = if (occ.item.kind.isIncome) {
                    "+${Formatters.formatCents(occ.amountCents)}"
                } else {
                    "-${Formatters.formatCents(occ.amountCents)}"
                }

                rowPaint.color = colorSlateDark
                drawSingleLineText(canvas, Formatters.formatMonthDay(occ.date), margin + 2f, y, 64f, rowPaint)
                drawSingleLineText(canvas, occ.item.title, colTitle, y, 160f, rowPaint)
                val kindName = context?.let { occ.item.kind.localizedName(it) } ?: occ.item.kind.displayName
                drawSingleLineText(canvas, kindName, colType, y, 86f, rowPaint)
                drawSingleLineText(canvas, linkedDebt, colDebt, y, 84f, rowPaint)
                drawSingleLineText(canvas, status, colStatus, y, 62f, rowPaint)

                rowPaint.color = if (occ.item.kind.isIncome) colorIncome else colorExpense
                drawSingleLineText(canvas, amtStr, colStatus + 62f, y, colAmt - colStatus - 64f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)

                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        // Section 5: Cards & Loans Summary
        y += 18f
        ensureSpace(50f)
        val debtCount = if (context != null) {
            pluralString(context, debts.size, R.string.count_account_one, R.string.count_account_other)
        } else {
            Formatters.pluralize(debts.size, "account")
        }
        drawSingleLineText(canvas, s(context, R.string.pdf_section_cards_loans, "Cards & Loans (%1\$s)", debtCount), margin, y, contentWidth, sectionPaint)
        y += 14f

        val dName = margin
        val dBal = margin + 150f
        val dApr = margin + 235f
        val dEstInt = margin + 295f
        val dAuto = margin + 375f
        val dLinked = margin + 445f

        canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
        drawSingleLineText(canvas, s(context, R.string.export_col_card_loan, "Card / Loan"), dName + 2f, y, 144f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_balance, "Balance"), dBal, y, 82f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_apr, "APR"), dApr, y, 56f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_mo_interest, "Mo. Interest"), dEstInt, y, 76f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_auto_interest, "Auto Int."), dAuto, y, 66f, colHeadPaint)
        drawSingleLineText(canvas, s(context, R.string.export_col_linked_item, "Linked Item"), dLinked, y, PORTRAIT_WIDTH - margin - dLinked, colHeadPaint)
        y += 14f

        if (debts.isEmpty()) {
            rowPaint.color = colorSlateMuted
            drawSingleLineText(canvas, s(context, R.string.pdf_empty_debts, "No cards or loans recorded."), margin, y, contentWidth, rowPaint)
        } else {
            for (debt in debts) {
                ensureSpace(16f)
                val estInt = DebtInterestEngine.calculateDebtMonthlyInterestCents(debt, promosByDebtId[debt.id].orEmpty())
                val linked = itemsByDebtId[debt.id].orEmpty().joinToString(", ") { it.title }.ifEmpty { "—" }
                val debtTypeName = context?.let { debt.debtType.localizedName(it) } ?: debt.debtType.displayName
                val autoStr = if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) {
                    s(context, R.string.label_on_day, "On (%1\$s)", Formatters.ordinalDay(debt.interestDayOfMonth, context))
                } else {
                    s(context, R.string.label_off, "Off")
                }

                rowPaint.color = colorSlateDark
                drawSingleLineText(canvas, "${debt.name} ($debtTypeName)", dName + 2f, y, 142f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatCents(debt.currentBalanceCents), dBal, y, 82f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatApr(debt.aprBasisPoints), dApr, y, 56f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatCents(estInt), dEstInt, y, 76f, rowPaint)
                drawSingleLineText(canvas, autoStr, dAuto, y, 66f, rowPaint)
                drawSingleLineText(canvas, linked, dLinked, y, PORTRAIT_WIDTH - margin - dLinked, rowPaint)

                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        val activePromos = debtPromos.filter { it.currentBalanceCents > 0L }
        if (activePromos.isNotEmpty()) {
            y += 16f
            ensureSpace(50f)
            drawSingleLineText(canvas, s(context, R.string.export_section_special_financing, "Special Financing (0% APR Promos)"), margin, y, contentWidth, sectionPaint)
            y += 14f

            val pCard = margin
            val pPromo = margin + 125f
            val pBal = margin + 255f
            val pEnd = margin + 335f
            val pReq = PORTRAIT_WIDTH - margin

            canvas.drawRect(margin, y - 10f, margin + contentWidth, y + 5f, bgHeader)
            drawSingleLineText(canvas, s(context, R.string.export_col_card, "Card"), pCard + 2f, y, 120f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_promo_plan, "Promo Plan"), pPromo, y, 126f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_balance, "Balance"), pBal, y, 76f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_payoff_by, "Payoff By"), pEnd, y, 92f, colHeadPaint)
            drawSingleLineText(canvas, s(context, R.string.export_col_required_mo, "Required / Mo"), pEnd + 92f, y, pReq - pEnd - 94f, colHeadPaint, Layout.Alignment.ALIGN_OPPOSITE)
            y += 14f

            for (promo in activePromos) {
                val parent = debtMap[promo.debtId] ?: continue
                val summary = DebtInterestEngine.computePromoSummary(promo, parent, items)
                ensureSpace(16f)
                rowPaint.color = colorSlateDark
                drawSingleLineText(canvas, parent.name, pCard + 2f, y, 118f, rowPaint)
                drawSingleLineText(canvas, promo.name, pPromo, y, 122f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatCents(promo.currentBalanceCents), pBal, y, 76f, rowPaint)
                drawSingleLineText(canvas, Formatters.formatDate(summary.endDate), pEnd, y, 92f, rowPaint)
                rowPaint.color = colorPrimary
                drawSingleLineText(canvas, Formatters.formatCents(summary.requiredMonthlyPaymentCents), pEnd + 92f, y, pReq - pEnd - 94f, rowPaint, Layout.Alignment.ALIGN_OPPOSITE)
                canvas.drawLine(margin, y + 4f, margin + contentWidth, y + 4f, linePaint)
                y += 15f
            }
        }

        document.finishPage(page)
    }
}
