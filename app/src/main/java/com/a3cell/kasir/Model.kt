package com.a3cell.kasir

// Model data A3 Cell (field baru selalu optional, data lama tetap terbuka).

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

// cost = harga modal; 0 means "modal belum diisi" (unknown), never faked.
data class Product(var id: String, var name: String, var category: String, var price: Long, var stock: Int,
                   var cost: Long = 0L, var warrantyDays: Int = 0)
// cost/warrantyDays are snapshots at transaction time.
data class SaleItem(var productId: String, var name: String, var price: Long, var qty: Int,
                    var cost: Long = 0L, var warrantyDays: Int = 0)
data class Customer(var id: String, var name: String, var wa: String, var address: String = "",
                    var note: String = "", var seed: Boolean = false, var createdTs: Long = 0L)
data class Expense(var id: String, var ts: Long, var category: String, var amount: Long,
                   var note: String = "", var method: String = "Tunai", var seed: Boolean = false)
data class CashClosing(var id: String, var dayTs: Long, var expectedCash: Long, var physical: Long,
                       var difference: Long, var note: String = "", var closedAt: Long = 0L,
                       var editedAt: Long = 0L, var reopenReason: String = "",
                       var cashIn: Long = 0L, var cashOut: Long = 0L,
                       var qrisTotal: Long = 0L, var transferTotal: Long = 0L,
                       var seed: Boolean = false)
data class ServicePhoto(var id: String, var fileName: String, var label: String, var ts: Long)
data class RefundEvent(var amount: Long, var ts: Long, var method: String, var reason: String = "")
data class ServicePay(var amount: Long, var ts: Long, var method: String, var id: String = "")
data class Sale(
    var code: String, var ts: Long, var customer: String, var items: MutableList<SaleItem>,
    var method: String, var total: Long, var received: Long, var change: Long, var seed: Boolean = false,
    // Piutang (2026-12-24): payments is the received-money ledger. Legacy
    // sales (hasPayments=false, pre-piutang) were always paid in full.
    var customerWa: String = "", var dueTs: Long = 0L,
    var payments: MutableList<ServicePay> = mutableListOf(), var hasPayments: Boolean = false,
    var customerId: String = "", var voidedAt: Long = 0L, var voidReason: String = "",
    var voidMethod: String = "", var refunds: MutableList<RefundEvent> = mutableListOf()
) {
    val voided: Boolean get() = voidedAt > 0L
    val refundedTotal: Long get() = refunds.sumOf { it.amount }
    // paid = gross received (debt basis; a partial refund does not recreate piutang)
    val paid: Long get() = if (hasPayments) payments.sumOf { it.amount } else total
    val remaining: Long get() = if (voided) 0L else (total - paid).coerceAtLeast(0)
    val debtStatus: String get() = when {
        remaining <= 0L -> "Lunas"; paid > 0L -> "Sebagian"; else -> "Belum Lunas"
    }
    // Effective received events for omzet: legacy sale = one full payment.
    // Voided = excluded entirely; partial refunds net as negative events
    // on the refund date/method (money actually returned that day).
    fun grossEvents(): List<ServicePay> =
        if (hasPayments) payments else listOf(ServicePay(total, ts, method))
    fun receivedEvents(): List<ServicePay> =
        if (voided) emptyList()
        else grossEvents() + refunds.map { ServicePay(-it.amount, it.ts, it.method) }
}
data class Service(
    var code: String, var ts: Long, var customer: String, var wa: String, var phone: String,
    var imei4: String, var complaint: String, var estimate: Long, var status: String,
    var payments: MutableList<ServicePay> = mutableListOf(), var seed: Boolean = false,
    var statusTs: Long = 0L, var lastRemindedTs: Long = 0L, var dueTs: Long = 0L,
    var sparepartId: String = "", var sparepartName: String = "",
    var sparepartCost: Long = 0L, var sparepartQty: Int = 0,
    var customerId: String = "", var warrantyDays: Int = 30,
    var warrantyClaimOf: String = "",
    var photos: MutableList<ServicePhoto> = mutableListOf(),
    var voidedAt: Long = 0L, var voidReason: String = "", var voidMethod: String = ""
) {
    val voided: Boolean get() = voidedAt > 0L
    val paid: Long get() = payments.sumOf { it.amount }
    val remaining: Long get() = if (voided) 0L else (estimate - paid).coerceAtLeast(0)
    fun receivedEvents(): List<ServicePay> = if (voided) emptyList() else payments
    val debtStatus: String get() = when {
        remaining <= 0L -> "Lunas"; paid > 0L -> "Sebagian"; else -> "Belum Lunas"
    }
    fun statusSince(): Long = if (statusTs > 0L) statusTs else ts
}
data class StockIn(
    var id: String, var ts: Long, var productId: String, var productName: String,
    var qty: Int, var unitCost: Long, var supplier: String = "", var note: String = "",
    var seed: Boolean = false
)
const val DEFAULT_WA_SERVICE =
    "Halo kak {nama}, HP {tipe} servis {kode} sudah selesai dan siap diambil di {toko}. Sisa pembayaran {sisa}. Terima kasih!"
const val DEFAULT_WA_SERVICE_EN =
    "Hi {nama}, your {tipe} repair {kode} is done and ready for pickup at {toko}. Remaining balance {sisa}. Thank you!"
const val DEFAULT_WA_DEBT =
    "Halo kak {nama}, mengingatkan sisa pembayaran {kode} di {toko} sebesar {sisa}{jatuh_tempo}. Terima kasih!"
const val DEFAULT_WA_DEBT_EN =
    "Hi {nama}, a reminder about the remaining balance for {kode} at {toko}: {sisa}{jatuh_tempo}. Thank you!"
data class Settings(
    // Neutral fresh-install defaults (design v2): no dummy address/WA/cashier.
    var storeName: String = "A3 Cell",
    var address: String = "",
    var storeWa: String = "",
    var cashier: String = "",
    var lang: String = "id",
    var theme: String = "light", // "light" (Terang) | "dark" (Dark & Gold)
    var sfx: Boolean = true, // Suara Ketuk (tap sounds)
    var printerName: String = "",
    var warranty: String = "Garansi tukar baru 7 hari dengan struk ini. Terima kasih!",
    var qrisActive: Boolean = false,
    var qrisMerchant: String = "",
    var qrisImage: String = "",
    var lastBackupAt: Long = 0L,
    var reminderDays: Int = 3,
    var waServiceTemplate: String = DEFAULT_WA_SERVICE,
    var waDebtTemplate: String = DEFAULT_WA_DEBT,
    var warrantyServiceDays: Int = 30,
    var warrantySaleDays: Int = 7
)
data class AppData(
    var settings: Settings = Settings(),
    var products: MutableList<Product> = mutableListOf(),
    var sales: MutableList<Sale> = mutableListOf(),
    var services: MutableList<Service> = mutableListOf(),
    var nextInv: Int = 1,
    var nextSrv: Int = 1,
    var stockIns: MutableList<StockIn> = mutableListOf(),
    var customers: MutableList<Customer> = mutableListOf(),
    var expenses: MutableList<Expense> = mutableListOf(),
    var closings: MutableList<CashClosing> = mutableListOf()
)

fun rp(v: Long): String {
    val nf = NumberFormat.getInstance(Locale("id", "ID"))
    return "Rp " + nf.format(v)
}
fun digitsOnly(s: String): String = s.filter { it.isDigit() }
fun parseMoney(s: String): Long = digitsOnly(s).toLongOrNull() ?: 0L

val monthId = listOf("Jan","Feb","Mar","Apr","Mei","Jun","Jul","Agu","Sep","Okt","Nov","Des")
val monthEn = listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")
fun fmtDate(ts: Long, lang: String): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    val m = if (lang == "en") monthEn else monthId
    return "%d %s %d".format(c.get(Calendar.DAY_OF_MONTH), m[c.get(Calendar.MONTH)], c.get(Calendar.YEAR))
}
fun fmtTime(ts: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    return "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}
fun fmtDateTime(ts: Long, lang: String) = fmtDate(ts, lang) + ", " + fmtTime(ts)
fun isToday(ts: Long): Boolean {
    val a = Calendar.getInstance().apply { timeInMillis = ts }
    val b = Calendar.getInstance()
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}
fun codePrefix(kind: String, n: Int): String {
    val c = Calendar.getInstance()
    return "%s-%02d%02d-%02d".format(kind, c.get(Calendar.YEAR) % 100, c.get(Calendar.MONTH) + 1, n)
}
fun normalizeWa(raw: String): String {
    var d = digitsOnly(raw)
    if (d.startsWith("0")) d = "62" + d.drop(1)
    return d
}
// Optional date fields are typed DD/MM/YYYY (simple, works offline).
fun parseDateInput(s: String): Long? {
    val parts = s.trim().split("/", "-", ".")
    if (parts.size != 3) return null
    val d = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    var y = parts[2].toIntOrNull() ?: return null
    if (y < 100) y += 2000
    if (d !in 1..31 || m !in 1..12 || y !in 2000..2100) return null
    val c = Calendar.getInstance().apply {
        set(y, m - 1, d, 0, 0, 0); set(Calendar.MILLISECOND, 0)
    }
    if (c.get(Calendar.DAY_OF_MONTH) != d || c.get(Calendar.MONTH) != m - 1) return null
    return c.timeInMillis
}
fun fmtDateInput(ts: Long): String {
    if (ts <= 0L) return ""
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    return "%02d/%02d/%d".format(c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
}
fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis
fun daysBetween(from: Long, to: Long): Long =
    (startOfDay(to) - startOfDay(from)) / 86400000L
