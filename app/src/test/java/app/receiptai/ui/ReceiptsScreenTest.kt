package app.receiptai.ui

import app.receiptai.data.Receipt
import app.receiptai.data.Source
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptsScreenTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val photo = receipt(1, "Magnum", "2026-11-30T20:00:00Z", photo = true)
    private val manual = receipt(2, "Магазин у дома", "2026-11-30T18:00:00Z", source = Source.MANUAL)
    private val document = receipt(3, "Магазин у дома", "2026-12-03T12:00:00Z", source = Source.DOCUMENT, currency = "RUB")

    @Test
    fun groupsByLocalMonthWithNewestReceiptsFirst() {
        val groups = groupReceipts(listOf(manual, photo, document), ReceiptFilter.ALL, "", "KZT", zone)
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), groups.map { it.month })
        assertEquals(listOf(3L, 1L), groups.first().receipts.map { it.receipt.id })
        assertEquals(mapOf("RUB" to 300L, "KZT" to 100L), groups.first().totals)
        assertEquals(mapOf("KZT" to 200L), groups.last().totals)
    }

    @Test
    fun combinesMerchantSearchAndSourceFilter() {
        val entries = listOf(photo, manual, document)
        val matches = groupReceipts(entries, ReceiptFilter.MANUAL, "  МАГАЗИН  ", "KZT", zone)
        assertEquals(listOf(manual), matches.single().receipts)
        assertEquals(listOf(photo), groupReceipts(entries, ReceiptFilter.PHOTO, "", "KZT", zone).single().receipts)
        assertTrue(groupReceipts(entries, ReceiptFilter.PHOTO, "магазин", "KZT", zone).isEmpty())
    }

    @Test
    fun usesDefaultCurrencyForLegacyBlankValues() {
        val oldPhoto = photo.copy(receipt = photo.receipt.copy(currency = ""))
        val sameMonth = manual.copy(receipt = manual.receipt.copy(dateMillis = oldPhoto.receipt.dateMillis))
        val group = groupReceipts(listOf(oldPhoto, sameMonth), ReceiptFilter.ALL, "", "KZT", zone).single()
        assertEquals(mapOf("KZT" to 300L), group.totals)
    }

    @Test
    fun usesRussianReceiptPlurals() {
        assertEquals("1 чек", receiptCount(1))
        assertEquals("3 чека", receiptCount(3))
        assertEquals("11 чеков", receiptCount(11))
        assertEquals("24 чека", receiptCount(24))
        assertEquals("114 чеков", receiptCount(114))
    }

    private fun receipt(
        id: Long,
        merchant: String,
        date: String,
        photo: Boolean = false,
        source: String = Source.CAMERA,
        currency: String = "KZT",
    ) = GalleryReceipt(
        Receipt(
            id = id,
            merchant = merchant,
            dateMillis = Instant.parse(date).toEpochMilli(),
            totalCents = id * 100,
            currency = currency,
            source = source,
            rawText = "",
            fileUri = null,
            fingerprint = "",
        ),
        hasPhoto = photo,
    )
}
