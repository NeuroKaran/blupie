package com.blupie.app.platform.export

import android.content.Context
import android.net.Uri
import com.blupie.app.core.model.ExpenseWithCategory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CsvVaultExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val timestampFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    fun buildCsvContent(items: List<ExpenseWithCategory>): String {
        val sb = StringBuilder()
        sb.appendLine(
            "id,created_at,resolved_at,state,category,reason,spent_on,saving_alternative," +
                "amount_inr,amount_paise,recipient_name,recipient_vpa," +
                "verification_source,handoff_mode,upi_txn_ref",
        )
        items.forEach { row ->
            val e = row.expense
            val fields = listOf(
                e.id,
                formatEpoch(e.createdAt),
                e.resolvedAt?.let(::formatEpoch).orEmpty(),
                e.state.name,
                row.category.name,
                e.reason,
                e.spentOn.orEmpty(),
                e.savingAlternative.orEmpty(),
                e.amountPaise.toUpiAmountParam(),
                e.amountPaise.value.toString(),
                e.recipientName.orEmpty(),
                e.recipientVpa.orEmpty(),
                e.verificationSource.name,
                e.handoffMode.name,
                e.upiTxnRef.orEmpty(),
            )
            sb.appendLine(fields.joinToString(",") { escapeCsv(it) })
        }
        return sb.toString()
    }

    fun writeCsvToUri(uri: Uri, items: List<ExpenseWithCategory>): Result<Int> = runCatching {
        val csv = buildCsvContent(items)
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Unable to open destination file for export")
        out.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(csv)
        }
        items.size
    }

    private fun formatEpoch(epochMillis: Long): String =
        timestampFormatter.format(Instant.ofEpochMilli(epochMillis))

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') ||
            value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }
}

