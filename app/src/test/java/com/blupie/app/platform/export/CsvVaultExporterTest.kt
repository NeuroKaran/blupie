package com.blupie.app.platform.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.blupie.app.core.model.Category
import com.blupie.app.core.model.ExpenseIntent
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.ExpenseWithCategory
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.MoneyPaise
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class CsvVaultExporterTest {

    @Test
    fun `buildCsvContent escapes commas quotes and formats amounts cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exporter = CsvVaultExporter(context)
        val row = ExpenseWithCategory(
            expense = ExpenseIntent(
                id = "id-1",
                reason = "Coffee, cake",
                futureMeNote = null,
                categoryId = "food",
                amountPaise = MoneyPaise(25_050L),
                recipientName = "Cafe",
                recipientVpa = "cafe@okaxis",
                state = ExpenseState.CONFIRMED_SUCCESS,
                verificationSource = VerificationSource.USER_CONFIRMED,
                handoffMode = HandoffMode.UPI_CHOOSER_URI,
                upiAppPackage = "system_chooser",
                upiTxnRef = "UTR42",
                spentOn = "Babe",
                savingAlternative = "Made \"coffee\" at home",
                reflectionDelayDays = 7,
                reflectionDueAt = null,
                reflectionVerdict = ReflectionVerdict.WORTH_IT,
                reflectionRespondedAt = null,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_000_000L,
                resolvedAt = 1_700_000_010_000L,
            ),
            category = Category("food", "Food", "utensils", true, 0),
        )

        val csv = exporter.buildCsvContent(listOf(row))
        val lines = csv.trimEnd().lines()
        assertThat(lines).hasSize(2)
        assertThat(lines[0]).contains("id,created_at,resolved_at,state,category,reason,spent_on,saving_alternative,amount_inr,amount_paise")
        assertThat(lines[1]).contains("\"Coffee, cake\"")
        assertThat(lines[1]).contains(",Babe,")
        assertThat(lines[1]).contains("\"Made \"\"coffee\"\" at home\"")
        assertThat(lines[1]).contains(",250.50,25050,")
    }
}

