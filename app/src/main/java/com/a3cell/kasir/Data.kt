package com.a3cell.kasir

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class Product(var id: String, var name: String, var category: String, var price: Long, var stock: Int)
data class SaleItem(var productId: String, var name: String, var price: Long, var qty: Int)
data class Sale(
    var code: String, var ts: Long, var customer: String, var items: MutableList<SaleItem>,
    var method: String, var total: Long, var received: Long, var change: Long, var seed: Boolean = false
)
data class ServicePay(var amount: Long, var ts: Long, var method: String, var id: String = "")
data class Service(
    var code: String, var ts: Long, var customer: String, var wa: String, var phone: String,
    var imei4: String, var complaint: String, var estimate: Long, var status: String,
    var payments: MutableList<ServicePay> = mutableListOf(), var seed: Boolean = false,
    var syncId: String = "", var actor: String = ""
) {
    val paid: Long get() = payments.sumOf { it.amount }
    val remaining: Long get() = (estimate - paid).coerceAtLeast(0)
}
data class Settings(
    // Neutral fresh-install defaults (design v2): no dummy address/WA/cashier.
    var storeName: String = "A3 Cell",
    var address: String = "",
    var storeWa: String = "",
    var cashier: String = "",
    var shift: String = "Shift Pagi",
    var lang: String = "id",
    var theme: String = "light", // "light" (Terang) | "dark" (Dark & Gold)
    var sfx: Boolean = true, // Suara Ketuk (tap sounds)
    var printerName: String = "",
    var warranty: String = "Garansi tukar baru 7 hari dengan struk ini. Terima kasih!",
    var qrisActive: Boolean = false,
    var qrisMerchant: String = "",
    var qrisImage: String = ""
)
data class AppData(
    var settings: Settings = Settings(),
    var products: MutableList<Product> = mutableListOf(),
    var sales: MutableList<Sale> = mutableListOf(),
    var services: MutableList<Service> = mutableListOf(),
    var nextInv: Int = 1,
    var nextSrv: Int = 1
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
// Device-coded number for group mode (P2P): SRV-2612-RD-06
fun codePrefixDev(kind: String, devCode: String, n: Int): String {
    val c = Calendar.getInstance()
    return "%s-%02d%02d-%s-%02d".format(kind, c.get(Calendar.YEAR) % 100, c.get(Calendar.MONTH) + 1, devCode, n)
}
fun normalizeWa(raw: String): String {
    var d = digitsOnly(raw)
    if (d.startsWith("0")) d = "62" + d.drop(1)
    return d
}

class Store(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "a3cell.json")
    fun load(): AppData {
        // Fresh install starts EMPTY (Kaii 2026-12-23). Sample data is only
        // loaded explicitly via Pengaturan > Muat Data Contoh. Existing data
        // files load unchanged (no wipe, no re-seed on OTA update).
        return try {
            if (file.exists()) fromJson(JSONObject(file.readText()))
            else AppData().also { save(it) }
        } catch (e: Exception) {
            AppData()
        }
    }
    fun save(d: AppData) {
        try { file.writeText(toJson(d).toString()) } catch (e: Exception) { /* keep in-memory */ }
    }
    fun seedData(): AppData {
        val now = System.currentTimeMillis()
        fun todayAt(h: Int, m: Int): Long {
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
            }
            return if (c.timeInMillis > now) now - (h * 10L + m) * 1000L else c.timeInMillis
        }
        val p1 = Product("p1", "Charger Anker 30W USB-C", "Barang", 195000, 8)
        val p2 = Product("p2", "Kabel Data Type-C Braided", "Barang", 50000, 14)
        val p3 = Product("p3", "Redmi 13C 8/256GB", "Barang", 1799000, 3)
        val p4 = Product("p4", "LCD iPhone 13 OLED", "Sparepart", 1250000, 2)
        val p5 = Product("p5", "Baterai Samsung A54 Ori", "Sparepart", 350000, 1)
        val p6 = Product("p6", "Konektor Cas Redmi Note 12", "Sparepart", 75000, 6)
        val d = AppData(products = mutableListOf(p1, p2, p3, p4, p5, p6))
        d.sales.add(Sale(codePrefix("INV", 19), todayAt(10, 15), "Pelanggan Umum",
            mutableListOf(SaleItem("p1", p1.name, 195000, 1), SaleItem("p2", p2.name, 50000, 1)),
            "Tunai", 245000, 250000, 5000, seed = true))
        d.sales.add(Sale(codePrefix("INV", 18), todayAt(9, 40), "Pelanggan Umum",
            mutableListOf(SaleItem("p3", p3.name, 1799000, 1)),
            "QRIS", 1799000, 1799000, 0, seed = true))
        d.services.add(Service(codePrefix("SRV", 4), todayAt(9, 5), "Budi Santoso", "081234567801",
            "iPhone 13", "4821", "Ganti LCD OLED", 1450000, "Dikerjakan",
            mutableListOf(ServicePay(500000, todayAt(9, 5), "Tunai")), seed = true))
        d.services.add(Service(codePrefix("SRV", 3), todayAt(8, 30), "Andi Wijaya", "081234567802",
            "Redmi Note 12", "9130", "Konektor Cas", 225000, "Selesai",
            mutableListOf(ServicePay(225000, todayAt(8, 30), "Tunai")), seed = true))
        d.services.add(Service(codePrefix("SRV", 5), todayAt(8, 50), "Siti Aminah", "081234567803",
            "Samsung A54", "2274", "Baterai Ori", 450000, "Menunggu",
            mutableListOf(), seed = true))
        return d
    }
    // Merge sample catalog+transactions into existing data (Muat Data Contoh).
    // Seed product ids already present are not duplicated; seed codes that
    // collide with real transactions are renumbered from the live counters.
    fun loadSeedInto(d: AppData) {
        val seed = seedData()
        seed.products.forEach { sp ->
            if (d.products.none { it.id == sp.id }) d.products.add(sp)
        }
        seed.sales.forEach { ss ->
            if (d.sales.any { it.code == ss.code }) ss.code = codePrefix("INV", d.nextInv++)
            d.sales.add(ss)
        }
        seed.services.forEach { ss ->
            if (d.services.any { it.code == ss.code }) ss.code = codePrefix("SRV", d.nextSrv++)
            d.services.add(ss)
        }
        if (d.nextInv < 20) d.nextInv = 20
        if (d.nextSrv < 6) d.nextSrv = 6
    }
    private fun toJson(d: AppData): JSONObject {
        val s = d.settings
        return JSONObject().apply {
            put("settings", JSONObject().apply {
                put("storeName", s.storeName); put("address", s.address); put("storeWa", s.storeWa)
                put("cashier", s.cashier); put("shift", s.shift); put("lang", s.lang); put("theme", s.theme); put("sfx", s.sfx)
                put("printerName", s.printerName); put("warranty", s.warranty)
                put("qrisActive", s.qrisActive); put("qrisMerchant", s.qrisMerchant); put("qrisImage", s.qrisImage)
            })
            put("nextInv", d.nextInv); put("nextSrv", d.nextSrv)
            put("products", JSONArray().apply { d.products.forEach { p -> put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("category", p.category); put("price", p.price); put("stock", p.stock)
            }) } })
            put("sales", JSONArray().apply { d.sales.forEach { x -> put(JSONObject().apply {
                put("code", x.code); put("ts", x.ts); put("customer", x.customer); put("method", x.method)
                put("total", x.total); put("received", x.received); put("change", x.change); put("seed", x.seed)
                put("items", JSONArray().apply { x.items.forEach { i -> put(JSONObject().apply {
                    put("productId", i.productId); put("name", i.name); put("price", i.price); put("qty", i.qty)
                }) } })
            }) } })
            put("services", JSONArray().apply { d.services.forEach { x -> put(JSONObject().apply {
                put("code", x.code); put("ts", x.ts); put("customer", x.customer); put("wa", x.wa)
                put("phone", x.phone); put("imei4", x.imei4); put("complaint", x.complaint)
                put("estimate", x.estimate); put("status", x.status); put("seed", x.seed); put("syncId", x.syncId); put("actor", x.actor)
                put("payments", JSONArray().apply { x.payments.forEach { p -> put(JSONObject().apply {
                    put("amount", p.amount); put("ts", p.ts); put("method", p.method); put("id", p.id)
                }) } })
            }) } })
        }
    }
    private fun fromJson(o: JSONObject): AppData {
        val d = AppData()
        o.optJSONObject("settings")?.let { s ->
            d.settings = Settings(
                storeName = s.optString("storeName", d.settings.storeName),
                address = s.optString("address", d.settings.address),
                storeWa = s.optString("storeWa", d.settings.storeWa),
                cashier = s.optString("cashier", d.settings.cashier),
                shift = s.optString("shift", d.settings.shift),
                lang = s.optString("lang", "id"),
                theme = s.optString("theme", "light"), sfx = s.optBoolean("sfx", true),
                printerName = s.optString("printerName", ""),
                warranty = s.optString("warranty", d.settings.warranty),
                qrisActive = s.optBoolean("qrisActive", false),
                qrisMerchant = s.optString("qrisMerchant", d.settings.qrisMerchant),
                qrisImage = s.optString("qrisImage", "")
            )
        }
        d.nextInv = o.optInt("nextInv", 1); d.nextSrv = o.optInt("nextSrv", 1)
        o.optJSONArray("products")?.let { arr -> for (i in 0 until arr.length()) { val p = arr.getJSONObject(i)
            d.products.add(Product(p.optString("id", UUID.randomUUID().toString()), p.optString("name"),
                p.optString("category", "Barang"), p.optLong("price"), p.optInt("stock"))) } }
        o.optJSONArray("sales")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            val items = mutableListOf<SaleItem>()
            x.optJSONArray("items")?.let { ia -> for (j in 0 until ia.length()) { val it = ia.getJSONObject(j)
                items.add(SaleItem(it.optString("productId"), it.optString("name"), it.optLong("price"), it.optInt("qty", 1))) } }
            d.sales.add(Sale(x.optString("code"), x.optLong("ts"), x.optString("customer"), items,
                x.optString("method", "Tunai"), x.optLong("total"), x.optLong("received"), x.optLong("change"),
                x.optBoolean("seed"))) } }
        o.optJSONArray("services")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            val pays = mutableListOf<ServicePay>()
            x.optJSONArray("payments")?.let { pa -> for (j in 0 until pa.length()) { val p = pa.getJSONObject(j)
                pays.add(ServicePay(p.optLong("amount"), p.optLong("ts"), p.optString("method", "Tunai"), p.optString("id"))) } }
            d.services.add(Service(x.optString("code"), x.optLong("ts"), x.optString("customer"),
                x.optString("wa"), x.optString("phone"), x.optString("imei4"), x.optString("complaint"),
                x.optLong("estimate"), x.optString("status", "Menunggu"), pays, x.optBoolean("seed"))) } }
        return d
    }
}

// ---------- i18n ----------
private val ID = mapOf(
    "adminCashier" to "Admin Kasir", "dashboard" to "Dashboard", "record" to "Catat",
    "records" to "Catatan", "settings" to "Pengaturan", "todayRevenue" to "Omzet Hari Ini",
    "transactions" to "Transaksi", "retailSales" to "Penjualan Barang", "serviceIncome" to "Jasa Servis HP",
    "recordSale" to "Catat Jual", "recordService" to "Catat Servis",
    "lowStockTitle" to "Stok Sparepart Menipis", "check" to "Cek", "stockSafe" to "Stok aman, tidak ada yang menipis",
    "serviceQueue" to "Antrean Servis", "seeAll" to "Lihat Semua", "recentActivity" to "Aktivitas Terbaru",
    "history" to "Riwayat", "noQueue" to "Tidak ada antrean servis aktif",
    "noActivity" to "Belum ada transaksi. Catat penjualan atau servis pertama.",
    "seedNote" to "Data contoh dari design — bisa dihapus di Pengaturan",
    "recordTx" to "Catat Transaksi", "recordSub" to "Pilih penjualan barang atau tiket servis HP baru.",
    "sale" to "Penjualan", "service" to "Servis HP", "customerOpt" to "Nama Pelanggan (Opsional)",
    "customerHint" to "Contoh: Pelanggan Umum / Rizky", "items" to "Barang / Aksesoris",
    "addItem" to "+ Tambah Item", "stock" to "Stok", "payMethod" to "Metode Pembayaran",
    "cash" to "Tunai", "transfer" to "Transfer", "totalBill" to "Total Tagihan",
    "cashReceived" to "Uang Diterima", "change" to "Kembali", "saveReceipt" to "Simpan & Buat Struk",
    "nameWa" to "Nama & No. WhatsApp", "customerName" to "Nama Pelanggan", "waNumber" to "No. WhatsApp",
    "phoneType" to "Tipe HP", "imei4" to "IMEI (4 Digit)", "complaint" to "Keluhan & Sparepart",
    "estimate" to "Estimasi Biaya", "downPayment" to "Uang Muka (DP)", "remaining" to "Sisa",
    "saveTicket" to "Simpan Tiket Servis", "salesRecords" to "Catatan Penjualan",
    "searchHint" to "Cari INV, SRV, pelanggan, atau HP...", "all" to "Semua",
    "noResults" to "Tidak ada hasil untuk pencarian/filter ini.",
    "receiptTitle" to "Struk Transaksi", "ticketTitle" to "Tiket Servis",
    "paid" to "Lunas", "receiptNo" to "No. Struk", "ticketNo" to "No. Tiket", "date" to "Tanggal",
    "cashier" to "Kasir", "subtotal" to "Subtotal", "totalPay" to "Total Bayar",
    "print58" to "Cetak 58mm", "sendWa" to "Kirim WA", "status" to "Status",
    "waiting" to "Menunggu", "inProgress" to "Dikerjakan", "done" to "Selesai", "pickedUp" to "Diambil",
    "readyPickup" to "Siap Diambil", "dp" to "DP", "paidAmount" to "Sudah Dibayar",
    "startWork" to "Mulai Dikerjakan", "markDone" to "Tandai Selesai", "handover" to "Serahkan & Pelunasan",
    "finalPay" to "Pelunasan Sisa", "confirm" to "Konfirmasi", "cancel" to "Batal",
    "storeSettings" to "Pengaturan Toko", "language" to "Pengaturan Bahasa",
    "indonesian" to "Indonesia", "english" to "English", "otherFeatures" to "Perangkat & Fitur Lain",
    "printer" to "Printer Thermal 58mm", "printerVia" to "Cetak via sistem Android (PrintManager)",
    "printerName" to "Nama printer (opsional)", "testPrint" to "Tes Cetak",
    "receiptTemplate" to "Template Struk & Garansi", "templateSub" to "Header toko & catatan garansi 7 hari",
    "productList" to "Daftar Barang & Sparepart", "products" to "produk", "lowStockCount" to "stok menipis",
    "qrisStore" to "QRIS Toko A3 Cell", "qrisActive" to "Aktif untuk pembayaran kasir",
    "qrisInactive" to "Nonaktif", "merchantName" to "Nama merchant",
    "pickQrisImage" to "Pilih Gambar QR", "qrisNoImage" to "Belum ada gambar QR — pakai QRIS toko yang sudah ada saat pelanggan membayar.",
    "qrisScan" to "Minta pelanggan scan QRIS toko, lalu konfirmasi pembayaran diterima.",
    "storeName" to "Nama Toko", "address" to "Alamat", "storeWa" to "WA Toko", "shift" to "Shift",
    "save" to "Simpan", "saved" to "Tersimpan", "addProduct" to "Tambah Barang",
    "editProduct" to "Edit Barang", "productName" to "Nama Barang", "category" to "Kategori",
    "goods" to "Barang", "sparepart" to "Sparepart", "price" to "Harga", "delete" to "Hapus",
    "deleteConfirm" to "Hapus barang ini?", "searchProduct" to "Cari barang...",
    "manualItem" to "Item Manual", "manualHint" to "Barang di luar katalog",
    "outOfStock" to "Stok habis", "pickItem" to "Pilih Barang",
    "deleteSeed" to "Hapus Data Contoh", "deleteSeedSub" to "Menghapus transaksi & katalog contoh. Pengaturan tetap.",
    "loadSeed" to "Muat Data Contoh", "loadSeedSub" to "Mengisi katalog & transaksi contoh dari design (berlabel contoh, bisa dihapus).",
    "resetAll" to "Reset Semua Data", "resetAllSub" to "Menghapus semua transaksi & katalog, kembali kosong. Pengaturan tetap.",
    "areYouSure" to "Yakin? Tindakan ini tidak bisa dibatalkan.",
    "errNoItems" to "Tambah minimal 1 item dulu", "errCashLess" to "Uang diterima kurang dari total",
    "errName" to "Nama pelanggan wajib diisi", "errPhone" to "Tipe HP wajib diisi",
    "errImei" to "IMEI harus 4 digit angka", "errComplaint" to "Keluhan wajib diisi",
    "errEstimate" to "Estimasi biaya harus lebih dari 0", "errDp" to "DP tidak boleh melebihi estimasi",
    "errProduct" to "Nama & harga barang wajib valid", "warrantyNote" to "Catatan garansi / footer struk",
    "testReceipt" to "STRUK TES", "version" to "Kasir + Admin",
    "example" to "contoh", "back" to "Kembali", "close" to "Tutup",
    "updates" to "Pembaruan", "checkUpdate" to "Cek Update", "checkingUpdate" to "Mengecek...",
    "currentVersion" to "Versi saat ini", "newVersion" to "Versi baru",
    "updateAvailable" to "Update tersedia", "updateUpToDate" to "Sudah versi terbaru",
    "updateNoRelease" to "Belum ada rilis update di GitHub",
    "updateCheckFailed" to "Tidak bisa cek update (jaringan/server)",
    "updateRateLimit" to "Terlalu sering cek, coba lagi nanti",
    "updateNeverChecked" to "Belum pernah dicek",
    "downloadInstall" to "Unduh & Pasang", "installUpdate" to "Pasang Update",
    "later" to "Nanti", "downloading" to "Mengunduh",
    "updateDownloadFailed" to "Unduhan gagal, coba lagi",
    "updateInstallFailed" to "Tidak bisa membuka pemasang update",
    "updateNeedPermission" to "Izinkan A3 Cell memasang aplikasi di pengaturan yang baru dibuka, lalu tekan Pasang Update lagi.",
    "themeSection" to "Tema Tampilan", "themeLight" to "Terang", "themeDark" to "Dark & Gold",
    "changeTheme" to "Ganti Tema",
    "statTitle" to "Statistik 7 Hari", "statThisWeek" to "mgg ini",
    "statFirstWeek" to "Minggu pertama", "statToday" to "Hari ini",
    "noCatalog" to "Katalog kosong. Tambah barang di Pengaturan, atau pakai item manual di bawah.",
    "tapSounds" to "Suara Ketuk", "tapSoundsSub" to "Bunyi klik lembut saat mengetuk tombol",
    "devices" to "Perangkat Terhubung", "devicesSub" to "Sinkron P2P antar HP toko",
    "myDevice" to "Perangkat saya", "addDevice" to "Tambah Perangkat",
    "joinGroup" to "Gabung Grup Toko", "createGroup" to "Buat Grup Toko",
    "useAlone" to "Pakai Sendiri di HP Ini", "alwaysConnected" to "Selalu Terhubung",
    "alwaysConnectedSub" to "Bunyi ting saat ada data masuk dari anggota lain",
    "online" to "Online", "offline" to "Offline", "lastSync" to "Terakhir sinkron",
    "waitingSend" to "menunggu terkirim", "syncNow" to "Sinkron Sekarang",
    "cannotDirect" to "Tidak bisa terhubung langsung (jaringan operator). Data akan terkirim saat satu WiFi atau koneksi membaik.",
    "serviceIn" to "Servis masuk", "revokeDevice" to "Cabut Perangkat",
    "revokedMsg" to "Perangkat ini dicabut dari grup",
    "scanOwnerQr" to "Pindai QR dari HP owner", "approveDevice" to "Setujui perangkat ini?",
    "deviceName" to "Nama perangkat / orang", "role" to "Peran", "deviceCode" to "Kode perangkat (2 huruf)",
    "owner" to "Owner", "cashierRole" to "Kasir", "technician" to "Teknisi", "adminRole" to "Admin",
    "notInGroup" to "Belum terhubung ke grup toko. Buat grup sebagai owner, atau gabung lewat QR dari HP owner.",
    "inGroupAs" to "Terhubung sebagai", "members" to "Anggota",
    "scanQr" to "Pindai QR", "pickGallery" to "Pilih dari Galeri",
    "noQrFound" to "Tidak ada QR undangan di gambar itu. Coba gambar lain yang lebih jelas.", "pasteInvite" to "Tempel kode undangan", "join" to "Gabung",
    "copyInvite" to "Salin Kode Undangan", "inviteExpires" to "Berlaku 10 menit, sekali pakai",
    "waitingApproval" to "Menunggu persetujuan owner di HP-nya...",
    "joinRequestFrom" to "Permintaan gabung", "approve" to "Setujui", "reject" to "Tolak",
    "leaveGroup" to "Keluar dari Grup", "customTurn" to "TURN Kustom (opsional)",
    "customTurnSub" to "Untuk coturn sendiri nanti. Kosongkan bila tidak punya. Tanpa TURN, sinkron bisa gagal di sebagian jaringan operator.",
    "publicTurn" to "TURN publik demo", "publicTurnSub" to "Relay publik gratis best-effort, tidak dijamin selalu hidup. Relay hanya melihat trafik terenkripsi.",
    "turnUrl" to "URL TURN (turn:host:3478)", "turnUser" to "Username TURN", "turnPass" to "Password TURN",
    "turnActive" to "TURN publik demo aktif (best-effort)", "turnOff" to "Tanpa TURN (langsung/STUN saja)",
    "syncStatus" to "Status sinkron", "neverSynced" to "Belum pernah sinkron",
    "fingerprint" to "Sidik jari perangkat", "confirmCode" to "Kode konfirmasi",
    "compareFingerprint" to "Bandingkan 4 digit ini dengan yang tampil di HP perangkat baru",
    "revokeConfirm" to "Cabut perangkat ini dari grup? Kunci grup akan diganti.",
    "leaveConfirm" to "Keluar dari grup toko? Data lokal tetap ada, sinkron berhenti.",
    "groupCreated" to "Grup toko dibuat", "joinedGroup" to "Berhasil gabung grup toko",
    "invalidInvite" to "Kode undangan tidak valid / kedaluwarsa",
    "notifPermission" to "Izinkan notifikasi agar bunyi ting bisa muncul",
    "p2pNote" to "Data jalan langsung HP ke HP (P2P terenkripsi). Dua HP harus online bersamaan untuk sinkron; sisanya menyusul otomatis.",
    "enteredBy" to "diinput", "statusChanged" to "Status servis berubah",
    "you" to "kamu", "connecting" to "Menghubungkan...",
    "relayConnected" to "Relay terhubung", "relayOff" to "Relay belum terhubung",
)
private val EN = mapOf(
    "adminCashier" to "Cashier Admin", "dashboard" to "Dashboard", "record" to "Record",
    "records" to "Records", "settings" to "Settings", "todayRevenue" to "Today's Revenue",
    "transactions" to "Transactions", "retailSales" to "Retail Sales", "serviceIncome" to "Phone Repair Income",
    "recordSale" to "Record Sale", "recordService" to "Record Repair",
    "lowStockTitle" to "Low Sparepart Stock", "check" to "Check", "stockSafe" to "Stock is fine, nothing running low",
    "serviceQueue" to "Repair Queue", "seeAll" to "See All", "recentActivity" to "Recent Activity",
    "history" to "History", "noQueue" to "No active repair queue",
    "noActivity" to "No transactions yet. Record your first sale or repair.",
    "seedNote" to "Sample data from the design — removable in Settings",
    "recordTx" to "Record Transaction", "recordSub" to "Choose a retail sale or a new repair ticket.",
    "sale" to "Sale", "service" to "Phone Repair", "customerOpt" to "Customer Name (Optional)",
    "customerHint" to "e.g. Walk-in Customer / Rizky", "items" to "Items / Accessories",
    "addItem" to "+ Add Item", "stock" to "Stock", "payMethod" to "Payment Method",
    "cash" to "Cash", "transfer" to "Transfer", "totalBill" to "Total Due",
    "cashReceived" to "Cash Received", "change" to "Change", "saveReceipt" to "Save & Create Receipt",
    "nameWa" to "Name & WhatsApp Number", "customerName" to "Customer Name", "waNumber" to "WhatsApp Number",
    "phoneType" to "Phone Model", "imei4" to "IMEI (4 Digits)", "complaint" to "Issue & Sparepart",
    "estimate" to "Estimated Cost", "downPayment" to "Down Payment (DP)", "remaining" to "Remaining",
    "saveTicket" to "Save Repair Ticket", "salesRecords" to "Sales Records",
    "searchHint" to "Search INV, SRV, customer, or phone...", "all" to "All",
    "noResults" to "No results for this search/filter.",
    "receiptTitle" to "Transaction Receipt", "ticketTitle" to "Repair Ticket",
    "paid" to "Paid", "receiptNo" to "Receipt No.", "ticketNo" to "Ticket No.", "date" to "Date",
    "cashier" to "Cashier", "subtotal" to "Subtotal", "totalPay" to "Total Paid",
    "print58" to "Print 58mm", "sendWa" to "Send WA", "status" to "Status",
    "waiting" to "Waiting", "inProgress" to "In Progress", "done" to "Done", "pickedUp" to "Picked Up",
    "readyPickup" to "Ready for Pickup", "dp" to "DP", "paidAmount" to "Already Paid",
    "startWork" to "Start Repair", "markDone" to "Mark Done", "handover" to "Hand Over & Settle",
    "finalPay" to "Final Payment", "confirm" to "Confirm", "cancel" to "Cancel",
    "storeSettings" to "Store Settings", "language" to "Language Settings",
    "indonesian" to "Indonesia", "english" to "English", "otherFeatures" to "Devices & Other Features",
    "printer" to "58mm Thermal Printer", "printerVia" to "Prints via Android system (PrintManager)",
    "printerName" to "Printer name (optional)", "testPrint" to "Test Print",
    "receiptTemplate" to "Receipt & Warranty Template", "templateSub" to "Store header & 7-day warranty note",
    "productList" to "Items & Spareparts", "products" to "products", "lowStockCount" to "low stock",
    "qrisStore" to "A3 Cell Store QRIS", "qrisActive" to "Active for cashier payments",
    "qrisInactive" to "Inactive", "merchantName" to "Merchant name",
    "pickQrisImage" to "Pick QR Image", "qrisNoImage" to "No QR image yet — use the store's existing QRIS when the customer pays.",
    "qrisScan" to "Ask the customer to scan the store QRIS, then confirm payment received.",
    "storeName" to "Store Name", "address" to "Address", "storeWa" to "Store WA", "shift" to "Shift",
    "save" to "Save", "saved" to "Saved", "addProduct" to "Add Item",
    "editProduct" to "Edit Item", "productName" to "Item Name", "category" to "Category",
    "goods" to "Goods", "sparepart" to "Sparepart", "price" to "Price", "delete" to "Delete",
    "deleteConfirm" to "Delete this item?", "searchProduct" to "Search items...",
    "manualItem" to "Manual Item", "manualHint" to "Item outside the catalog",
    "outOfStock" to "Out of stock", "pickItem" to "Pick Item",
    "deleteSeed" to "Delete Sample Data", "deleteSeedSub" to "Removes sample transactions & catalog. Settings stay.",
    "loadSeed" to "Load Sample Data", "loadSeedSub" to "Fills the design's sample catalog & transactions (labelled sample, removable).",
    "resetAll" to "Reset All Data", "resetAllSub" to "Deletes all transactions & catalog, back to empty. Settings stay.",
    "areYouSure" to "Are you sure? This cannot be undone.",
    "errNoItems" to "Add at least 1 item first", "errCashLess" to "Cash received is less than the total",
    "errName" to "Customer name is required", "errPhone" to "Phone model is required",
    "errImei" to "IMEI must be 4 digits", "errComplaint" to "Issue is required",
    "errEstimate" to "Estimated cost must be more than 0", "errDp" to "DP cannot exceed the estimate",
    "errProduct" to "Item name & price must be valid", "warrantyNote" to "Warranty note / receipt footer",
    "testReceipt" to "TEST RECEIPT", "version" to "Cashier + Admin",
    "example" to "sample", "back" to "Back", "close" to "Close",
    "updates" to "Updates", "checkUpdate" to "Check for Updates", "checkingUpdate" to "Checking...",
    "currentVersion" to "Current version", "newVersion" to "New version",
    "updateAvailable" to "Update available", "updateUpToDate" to "Already up to date",
    "updateNoRelease" to "No update release on GitHub yet",
    "updateCheckFailed" to "Could not check for updates (network/server)",
    "updateRateLimit" to "Checked too often, try again later",
    "updateNeverChecked" to "Never checked yet",
    "downloadInstall" to "Download & Install", "installUpdate" to "Install Update",
    "later" to "Later", "downloading" to "Downloading",
    "updateDownloadFailed" to "Download failed, please retry",
    "updateInstallFailed" to "Could not open the update installer",
    "updateNeedPermission" to "Allow A3 Cell to install apps in the settings screen that just opened, then tap Install Update again.",
    "themeSection" to "Display Theme", "themeLight" to "Light", "themeDark" to "Dark & Gold",
    "changeTheme" to "Change Theme",
    "statTitle" to "7-Day Statistics", "statThisWeek" to "this wk",
    "statFirstWeek" to "First week", "statToday" to "Today",
    "noCatalog" to "Catalog is empty. Add items in Settings, or use a manual item below.",
    "tapSounds" to "Tap Sounds", "tapSoundsSub" to "Soft click sound when tapping buttons",
    "devices" to "Connected Devices", "devicesSub" to "P2P sync between shop phones",
    "myDevice" to "My device", "addDevice" to "Add Device",
    "joinGroup" to "Join Shop Group", "createGroup" to "Create Shop Group",
    "useAlone" to "Use Only on This Phone", "alwaysConnected" to "Always Connected",
    "alwaysConnectedSub" to "Ting sound when data arrives from other members",
    "online" to "Online", "offline" to "Offline", "lastSync" to "Last synced",
    "waitingSend" to "waiting to send", "syncNow" to "Sync Now",
    "cannotDirect" to "Cannot connect directly (carrier network). Data will send on the same Wi-Fi or when the connection improves.",
    "serviceIn" to "Service received", "revokeDevice" to "Revoke Device",
    "revokedMsg" to "This device was removed from the group",
    "scanOwnerQr" to "Scan the QR from the owner's phone", "approveDevice" to "Approve this device?",
    "deviceName" to "Device / person name", "role" to "Role", "deviceCode" to "Device code (2 letters)",
    "owner" to "Owner", "cashierRole" to "Cashier", "technician" to "Technician", "adminRole" to "Admin",
    "notInGroup" to "Not connected to a shop group yet. Create a group as owner, or join via QR from the owner's phone.",
    "inGroupAs" to "Connected as", "members" to "Members",
    "scanQr" to "Scan QR", "pickGallery" to "Pick from Gallery",
    "noQrFound" to "No invite QR found in that image. Try a clearer image.", "pasteInvite" to "Paste invite code", "join" to "Join",
    "copyInvite" to "Copy Invite Code", "inviteExpires" to "Valid 10 minutes, single use",
    "waitingApproval" to "Waiting for the owner to approve on their phone...",
    "joinRequestFrom" to "Join request", "approve" to "Approve", "reject" to "Reject",
    "leaveGroup" to "Leave Group", "customTurn" to "Custom TURN (optional)",
    "customTurnSub" to "For your own coturn later. Leave empty if you have none. Without TURN, sync may fail on some carrier networks.",
    "publicTurn" to "Public demo TURN", "publicTurnSub" to "Free best-effort public relay, not guaranteed to stay up. The relay only sees encrypted traffic.",
    "turnUrl" to "TURN URL (turn:host:3478)", "turnUser" to "TURN username", "turnPass" to "TURN password",
    "turnActive" to "Public demo TURN on (best-effort)", "turnOff" to "No TURN (direct/STUN only)",
    "syncStatus" to "Sync status", "neverSynced" to "Never synced yet",
    "fingerprint" to "Device fingerprint", "confirmCode" to "Confirmation code",
    "compareFingerprint" to "Compare these 4 digits with the ones shown on the new device",
    "revokeConfirm" to "Revoke this device from the group? The group key will rotate.",
    "leaveConfirm" to "Leave the shop group? Local data stays, sync stops.",
    "groupCreated" to "Shop group created", "joinedGroup" to "Joined the shop group",
    "invalidInvite" to "Invalid / expired invite code",
    "notifPermission" to "Allow notifications so the ting sound can appear",
    "p2pNote" to "Data goes phone-to-phone directly (encrypted P2P). Both phones must be online together to sync; the rest catches up automatically.",
    "enteredBy" to "entered by", "statusChanged" to "Service status changed",
    "you" to "you", "connecting" to "Connecting...",
    "relayConnected" to "Relay connected", "relayOff" to "Relay not connected yet",
)
fun tr(lang: String, key: String): String = (if (lang == "en") EN else ID)[key] ?: ID[key] ?: key
fun statusLabel(lang: String, status: String): String = when (status) {
    "Lunas" -> tr(lang, "paid"); "Menunggu" -> tr(lang, "waiting")
    "Dikerjakan" -> tr(lang, "inProgress"); "Selesai" -> tr(lang, "done")
    "Diambil" -> tr(lang, "pickedUp"); else -> status
}
fun methodLabel(lang: String, method: String): String =
    if (method == "Tunai") tr(lang, "cash") else method
