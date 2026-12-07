package com.rudnam.wallet.feature.imports

import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.IcCardRead
import com.rudnam.wallet.core.model.ImportAccountGroup
import com.rudnam.wallet.core.model.ImportBalance
import com.rudnam.wallet.core.model.ImportCategoryGroup
import com.rudnam.wallet.core.model.ImportPreview
import com.rudnam.wallet.core.model.ImportRow
import com.rudnam.wallet.core.model.ImportRowStatus
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.core.model.TransactionKind
import java.time.LocalDate

/** Imports like the ones the server answers, for tests and screenshots. */
object SampleImports {
    private fun day(d: Int) = LocalDate.of(2026, 11, d)

    val payPay = ImportPreview(
        source = ImportSource.PayPay,
        records = 14,
        new = 14,
        from = day(1),
        to = day(14),
        accounts = listOf(
            ImportAccountGroup("PayPay残高", 11, 3, "PayPay"),
            ImportAccountGroup("PayPayカード", 3, null, "PayPay Card"),
            ImportAccountGroup("PayPayポイント", 1, null, "PayPay Points", skip = true),
        ),
        categories = listOf(
            ImportCategoryGroup("ドトール", CategoryKind.Expense, 4, 1_920, 13, "", learned = true),
            ImportCategoryGroup("ファミリーマート", CategoryKind.Expense, 3, 1_204, null, "Convenience stores", learned = false),
            ImportCategoryGroup("ライフ", CategoryKind.Expense, 2, 7_630, 11, "", learned = false),
            ImportCategoryGroup("ラーメン太郎", CategoryKind.Expense, 2, 2_560, null, "", learned = false),
            ImportCategoryGroup("PayPayポイント付与", CategoryKind.Income, 1, 120, null, "", learned = false),
        ),
        newCategories = listOf(Category(0, "Convenience stores", CategoryKind.Expense, "shopping", "#2a8a8a")),
        problems = listOf("line 9: no amount"),
    )

    /** The same file as the server previews it now: what importing does, row by row. */
    val payPayCounted = payPay.copy(
        new = 3,
        duplicates = 9,
        matched = 1,
        skipped = 1,
        rows = buildList {
            add(ImportRow(day(14), time = "08:12", text = "ドトール", amount = -480, kind = TransactionKind.Expense, status = ImportRowStatus.New, account = "PayPay"))
            add(ImportRow(day(13), time = "19:40", text = "ラーメン太郎", amount = -1_280, kind = TransactionKind.Expense, status = ImportRowStatus.New, account = "PayPay Card"))
            add(ImportRow(day(12), time = "09:00", text = "PayPay", amount = 3_000, kind = TransactionKind.Transfer, status = ImportRowStatus.New, account = "MUFG", toAccount = "PayPay"))
            add(ImportRow(day(11), time = "12:30", text = "ファミリーマート", amount = -402, kind = TransactionKind.Expense, status = ImportRowStatus.Matched, account = "PayPay"))
            add(ImportRow(day(10), time = "10:00", text = "セブン-イレブン", amount = -120, kind = TransactionKind.Expense, status = ImportRowStatus.Skipped, account = "PayPayポイント"))
            for (d in 1..9) add(ImportRow(day(d), time = "08:0$d", text = "ドトール", amount = -480, kind = TransactionKind.Expense, status = ImportRowStatus.Imported, account = "PayPay"))
        },
    )

    /** A bank's statement read by a guess: day or month first can't be told, and money out and in are apart. */
    val bank = ImportPreview(
        source = ImportSource.Bank,
        records = 3,
        new = 3,
        from = day(3),
        to = day(7),
        accounts = listOf(ImportAccountGroup("file", 3, null, "Bank")),
        categories = listOf(ImportCategoryGroup("CORNER BAKERY", CategoryKind.Expense, 1, 450, null, "", learned = false)),
        newCategories = emptyList(),
        rows = listOf(
            ImportRow(day(3), text = "CORNER BAKERY", amount = 450, kind = TransactionKind.Expense, status = ImportRowStatus.New, account = "Bank"),
            ImportRow(day(5), text = "SALARY ACME", amount = 200_000, kind = TransactionKind.Income, status = ImportRowStatus.New, account = "Bank"),
            ImportRow(day(7), text = "CITY TRANSIT", amount = 280, kind = TransactionKind.Expense, status = ImportRowStatus.New, account = "Bank"),
        ),
        format = com.rudnam.wallet.core.model.BankFormat(0, 0, "dmy", -1, 2, 3, false, 1),
        file = com.rudnam.wallet.core.model.BankFile(
            columns = listOf("Booking date", "Text", "Debit", "Credit", "Balance"),
            sample = listOf(
                listOf("03/11/2026", "CORNER BAKERY", "450", "", "99,550"),
                listOf("05/11/2026", "SALARY ACME", "", "200,000", "299,550"),
                listOf("07/11/2026", "CITY TRANSIT", "280", "", "299,270"),
            ),
            saved = false,
            datesAmbiguous = true,
            oneSign = false,
        ),
    )

    /** An import that added three records, and the one before it, undone. */
    val batches = listOf(
        com.rudnam.wallet.core.model.ImportBatch(
            7, ImportSource.PayPay, "", java.time.Instant.parse("2026-11-01T00:00:00Z"), java.time.Instant.parse("2026-11-14T10:00:00Z"),
            imported = 3, duplicates = 9, matched = 1, skipped = 1, remaining = 3, createdAt = java.time.Instant.parse("2026-11-14T11:00:00Z"), undone = false,
        ),
        com.rudnam.wallet.core.model.ImportBatch(
            6, ImportSource.IcCard, "CDEF", java.time.Instant.parse("2026-11-10T00:00:00Z"), java.time.Instant.parse("2026-11-13T00:00:00Z"),
            imported = 2, duplicates = 1, matched = 0, skipped = 0, remaining = 0, createdAt = java.time.Instant.parse("2026-11-13T09:00:00Z"), undone = true,
        ),
    )

    val card = IcCardRead("0123456789ABCDEF", emptyList())

    val icCard = ImportPreview(
        source = ImportSource.IcCard,
        records = 4,
        new = 3,
        from = day(10),
        to = day(14),
        accounts = listOf(ImportAccountGroup("card", 3, 5, "Suica"), ImportAccountGroup("top-up", 1, 1, "Cash")),
        categories = listOf(ImportCategoryGroup("Train", CategoryKind.Expense, 2, 420, 12, "", learned = true)),
        newCategories = emptyList(),
        rows = listOf(
            ImportRow(day(10), text = "", amount = 0, balance = 1_210, kind = TransactionKind.Expense, status = ImportRowStatus.Start),
            ImportRow(day(12), text = "新宿 → 渋谷", lines = "JR山手線 → JR山手線", amount = -210, balance = 1_000, kind = TransactionKind.Expense, status = ImportRowStatus.Imported),
            ImportRow(day(13), text = "", amount = 3_000, balance = 4_000, kind = TransactionKind.Transfer, status = ImportRowStatus.New),
            ImportRow(day(14), time = "08:10", text = "Shop", amount = -480, balance = 3_520, kind = TransactionKind.Expense, status = ImportRowStatus.New),
        ),
        balance = ImportBalance(5, null, null, actual = 3_520, app = 1_000, difference = 2_520, misplaced = 0, initialBalance = 0, suggestedInitialBalance = 0, adjusted = 0),
        card = "CDEF",
    )
}
