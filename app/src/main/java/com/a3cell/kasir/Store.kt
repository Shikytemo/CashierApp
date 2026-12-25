package com.a3cell.kasir

// Penyimpanan lokal JSON + data contoh (seed) + snapshot otomatis.

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class Store(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "a3cell.json")
    fun load(): AppData {
        // P2P removed 2026-12-24 (offline-only): drop orphaned sync state.
        try { File(ctx.filesDir, "p2p-state.enc").delete() } catch (e: Exception) { }
        // Fresh install starts EMPTY (Kaii 2026-12-23). Sample data is only
        // loaded explicitly via Pengaturan > Muat Data Contoh. Existing data
        // files load unchanged (no wipe, no re-seed on OTA update).
        maybeAutoSnapshot()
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
    val dataFile: File get() = file
    val qrisFile: File get() = File(ctx.filesDir, "qris_image")
    private val autoDir get() = File(ctx.filesDir, "auto-backups")
    fun autoSnapshots(): List<File> =
        (autoDir.listFiles { f -> f.name.startsWith("auto-") && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList())
    // Internal safety snapshot, at most once per 24h, keep last 3.
    // Clearly labelled in Pengaturan as cadangan otomatis (bukan cloud).
    private fun maybeAutoSnapshot() {
        try {
            if (!file.exists() || file.length() == 0L) return
            val newest = autoSnapshots().firstOrNull()
            if (newest != null && System.currentTimeMillis() - newest.lastModified() < 24L * 3600 * 1000) return
            // Only snapshot parseable data.
            val d = fromJson(JSONObject(file.readText()))
            autoDir.mkdirs()
            val name = "auto-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(java.util.Date()) + ".json"
            File(autoDir, name).writeText(buildBackupJson(d, qrisBytes(), this).toString())
            autoSnapshots().drop(3).forEach { it.delete() }
        } catch (e: Exception) { /* snapshot is best-effort, never block load */ }
    }
    fun qrisBytes(): ByteArray? = try {
        if (qrisFile.exists() && qrisFile.length() > 0) qrisFile.readBytes() else null
    } catch (e: Exception) { null }
    fun seedData(): AppData {
        val now = System.currentTimeMillis()
        fun todayAt(h: Int, m: Int): Long {
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
            }
            return if (c.timeInMillis > now) now - (h * 10L + m) * 1000L else c.timeInMillis
        }
        val p1 = Product("p1", "Charger Anker 30W USB-C", "Barang", 195000, 8, 120000, 30)
        val p2 = Product("p2", "Kabel Data Type-C Braided", "Barang", 50000, 14, 25000)
        val p3 = Product("p3", "Redmi 13C 8/256GB", "Barang", 1799000, 3, 1550000, 365)
        val p4 = Product("p4", "LCD iPhone 13 OLED", "Sparepart", 1250000, 2, 850000, 30)
        val p5 = Product("p5", "Baterai Samsung A54 Ori", "Sparepart", 350000, 1, 220000)
        val p6 = Product("p6", "Konektor Cas Redmi Note 12", "Sparepart", 75000, 6, 35000)
        val d = AppData(products = mutableListOf(p1, p2, p3, p4, p5, p6))
        // Seed stock-in history reconciles with stock + sold/used units.
        listOf(p1 to 9, p2 to 15, p3 to 4, p4 to 3, p5 to 1, p6 to 7).forEachIndexed { i, (p, q) ->
            d.stockIns.add(StockIn("seed-in-${p.id}", todayAt(7, 30) - (6 - i) * 86400000L,
                p.id, p.name, q, p.cost, "Supplier Contoh", "", seed = true))
        }
        d.sales.add(Sale(codePrefix("INV", 19), todayAt(10, 15), "Pelanggan Umum",
            mutableListOf(SaleItem("p1", p1.name, 195000, 1, 120000, 30), SaleItem("p2", p2.name, 50000, 1, 25000, 7)),
            "Tunai", 245000, 250000, 5000, seed = true,
            payments = mutableListOf(ServicePay(245000, todayAt(10, 15), "Tunai")), hasPayments = true))
        d.sales.add(Sale(codePrefix("INV", 18), todayAt(9, 40), "Pelanggan Umum",
            mutableListOf(SaleItem("p3", p3.name, 1799000, 1, 1550000, 365)),
            "QRIS", 1799000, 1799000, 0, seed = true,
            payments = mutableListOf(ServicePay(1799000, todayAt(9, 40), "QRIS")), hasPayments = true))
        d.services.add(Service(codePrefix("SRV", 4), todayAt(9, 5), "Budi Santoso", "081234567801",
            "iPhone 13", "4821", "Ganti LCD OLED", 1450000, "Dikerjakan",
            mutableListOf(ServicePay(500000, todayAt(9, 5), "Tunai")), seed = true,
            statusTs = todayAt(9, 5), sparepartId = "p4", sparepartName = p4.name,
            sparepartCost = 850000, sparepartQty = 1))
        d.services.add(Service(codePrefix("SRV", 3), todayAt(8, 30), "Andi Wijaya", "081234567802",
            "Redmi Note 12", "9130", "Konektor Cas", 225000, "Selesai",
            mutableListOf(ServicePay(225000, todayAt(8, 30), "Tunai")), seed = true,
            statusTs = todayAt(8, 30), sparepartId = "p6", sparepartName = p6.name,
            sparepartCost = 35000, sparepartQty = 1))
        d.services.add(Service(codePrefix("SRV", 5), todayAt(8, 50), "Siti Aminah", "081234567803",
            "Samsung A54", "2274", "Baterai Ori", 450000, "Menunggu",
            mutableListOf(), seed = true, statusTs = todayAt(8, 50)))
        // Seed customers linked to the seed services; no seed photos (honest empty).
        val seedCust = listOf(
            Customer("seed-cust-budi", "Budi Santoso", "081234567801", "", "", seed = true, createdTs = todayAt(9, 5)),
            Customer("seed-cust-andi", "Andi Wijaya", "081234567802", "", "", seed = true, createdTs = todayAt(8, 30)),
            Customer("seed-cust-siti", "Siti Aminah", "081234567803", "", "", seed = true, createdTs = todayAt(8, 50)))
        d.customers.addAll(seedCust)
        d.services.forEach { svc ->
            svc.customerId = seedCust.firstOrNull { normalizeWa(it.wa) == normalizeWa(svc.wa) }?.id ?: ""
        }
        d.expenses.add(Expense("seed-exp-listrik", todayAt(7, 45), "Listrik", 150000,
            "Token listrik (contoh)", "Tunai", seed = true))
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
        seed.customers.forEach { sc ->
            if (d.customers.none { it.id == sc.id }) d.customers.add(sc)
        }
        seed.expenses.forEach { se ->
            if (d.expenses.none { it.id == se.id }) d.expenses.add(se)
        }
        seed.stockIns.forEach { si ->
            if (d.stockIns.none { it.id == si.id }) d.stockIns.add(si)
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
    fun toJson(d: AppData): JSONObject {
        val s = d.settings
        return JSONObject().apply {
            put("settings", JSONObject().apply {
                put("storeName", s.storeName); put("address", s.address); put("storeWa", s.storeWa)
                put("cashier", s.cashier); put("lang", s.lang); put("theme", s.theme); put("sfx", s.sfx)
                put("printerName", s.printerName); put("warranty", s.warranty)
                put("qrisActive", s.qrisActive); put("qrisMerchant", s.qrisMerchant); put("qrisImage", s.qrisImage)
                put("lastBackupAt", s.lastBackupAt)
                put("reminderDays", s.reminderDays)
                put("waServiceTemplate", s.waServiceTemplate); put("waDebtTemplate", s.waDebtTemplate)
                put("warrantyServiceDays", s.warrantyServiceDays); put("warrantySaleDays", s.warrantySaleDays)
            })
            put("nextInv", d.nextInv); put("nextSrv", d.nextSrv)
            put("products", JSONArray().apply { d.products.forEach { p -> put(JSONObject().apply {
                put("id", p.id); put("name", p.name); put("category", p.category); put("price", p.price); put("stock", p.stock); put("cost", p.cost); put("warrantyDays", p.warrantyDays)
            }) } })
            put("sales", JSONArray().apply { d.sales.forEach { x -> put(JSONObject().apply {
                put("code", x.code); put("ts", x.ts); put("customer", x.customer); put("method", x.method)
                put("total", x.total); put("received", x.received); put("change", x.change); put("seed", x.seed)
                put("customerWa", x.customerWa); put("dueTs", x.dueTs); put("hasPayments", x.hasPayments)
                put("customerId", x.customerId); put("voidedAt", x.voidedAt)
                put("voidReason", x.voidReason); put("voidMethod", x.voidMethod)
                put("refunds", JSONArray().apply { x.refunds.forEach { r -> put(JSONObject().apply {
                    put("amount", r.amount); put("ts", r.ts); put("method", r.method); put("reason", r.reason)
                }) } })
                put("payments", JSONArray().apply { x.payments.forEach { p -> put(JSONObject().apply {
                    put("amount", p.amount); put("ts", p.ts); put("method", p.method); put("id", p.id)
                }) } })
                put("items", JSONArray().apply { x.items.forEach { i -> put(JSONObject().apply {
                    put("productId", i.productId); put("name", i.name); put("price", i.price); put("qty", i.qty); put("cost", i.cost); put("warrantyDays", i.warrantyDays)
                }) } })
            }) } })
            put("services", JSONArray().apply { d.services.forEach { x -> put(JSONObject().apply {
                put("code", x.code); put("ts", x.ts); put("customer", x.customer); put("wa", x.wa)
                put("phone", x.phone); put("imei4", x.imei4); put("complaint", x.complaint)
                put("estimate", x.estimate); put("status", x.status); put("seed", x.seed)
                put("statusTs", x.statusTs); put("lastRemindedTs", x.lastRemindedTs); put("dueTs", x.dueTs)
                put("sparepartId", x.sparepartId); put("sparepartName", x.sparepartName)
                put("sparepartCost", x.sparepartCost); put("sparepartQty", x.sparepartQty)
                put("customerId", x.customerId); put("warrantyDays", x.warrantyDays)
                put("warrantyClaimOf", x.warrantyClaimOf)
                put("voidedAt", x.voidedAt); put("voidReason", x.voidReason); put("voidMethod", x.voidMethod)
                put("photos", JSONArray().apply { x.photos.forEach { ph -> put(JSONObject().apply {
                    put("id", ph.id); put("fileName", ph.fileName); put("label", ph.label); put("ts", ph.ts)
                }) } })
                put("payments", JSONArray().apply { x.payments.forEach { p -> put(JSONObject().apply {
                    put("amount", p.amount); put("ts", p.ts); put("method", p.method); put("id", p.id)
                }) } })
            }) } })
            put("stockIns", JSONArray().apply { d.stockIns.forEach { x -> put(JSONObject().apply {
                put("id", x.id); put("ts", x.ts); put("productId", x.productId); put("productName", x.productName)
                put("qty", x.qty); put("unitCost", x.unitCost); put("supplier", x.supplier)
                put("note", x.note); put("seed", x.seed)
            }) } })
            put("customers", JSONArray().apply { d.customers.forEach { x -> put(JSONObject().apply {
                put("id", x.id); put("name", x.name); put("wa", x.wa); put("address", x.address)
                put("note", x.note); put("seed", x.seed); put("createdTs", x.createdTs)
            }) } })
            put("expenses", JSONArray().apply { d.expenses.forEach { x -> put(JSONObject().apply {
                put("id", x.id); put("ts", x.ts); put("category", x.category); put("amount", x.amount)
                put("note", x.note); put("method", x.method); put("seed", x.seed)
            }) } })
            put("closings", JSONArray().apply { d.closings.forEach { x -> put(JSONObject().apply {
                put("id", x.id); put("dayTs", x.dayTs); put("expectedCash", x.expectedCash)
                put("physical", x.physical); put("difference", x.difference); put("note", x.note)
                put("closedAt", x.closedAt); put("editedAt", x.editedAt); put("reopenReason", x.reopenReason)
                put("cashIn", x.cashIn); put("cashOut", x.cashOut)
                put("qrisTotal", x.qrisTotal); put("transferTotal", x.transferTotal); put("seed", x.seed)
            }) } })
        }
    }
    fun fromJson(o: JSONObject): AppData {
        val d = AppData()
        o.optJSONObject("settings")?.let { s ->
            d.settings = Settings(
                storeName = s.optString("storeName", d.settings.storeName),
                address = s.optString("address", d.settings.address),
                storeWa = s.optString("storeWa", d.settings.storeWa),
                cashier = s.optString("cashier", d.settings.cashier),
                lang = s.optString("lang", "id"),
                theme = s.optString("theme", "light"), sfx = s.optBoolean("sfx", true),
                printerName = s.optString("printerName", ""),
                warranty = s.optString("warranty", d.settings.warranty),
                qrisActive = s.optBoolean("qrisActive", false),
                qrisMerchant = s.optString("qrisMerchant", d.settings.qrisMerchant),
                qrisImage = s.optString("qrisImage", ""),
                lastBackupAt = s.optLong("lastBackupAt", 0L),
                reminderDays = s.optInt("reminderDays", 3).coerceIn(0, 365),
                waServiceTemplate = s.optString("waServiceTemplate", DEFAULT_WA_SERVICE)
                    .ifBlank { DEFAULT_WA_SERVICE },
                waDebtTemplate = s.optString("waDebtTemplate", DEFAULT_WA_DEBT)
                    .ifBlank { DEFAULT_WA_DEBT },
                warrantyServiceDays = s.optInt("warrantyServiceDays", 30).coerceIn(0, 3650),
                warrantySaleDays = s.optInt("warrantySaleDays", 7).coerceIn(0, 3650)
            )
        }
        d.nextInv = o.optInt("nextInv", 1); d.nextSrv = o.optInt("nextSrv", 1)
        o.optJSONArray("products")?.let { arr -> for (i in 0 until arr.length()) { val p = arr.getJSONObject(i)
            d.products.add(Product(p.optString("id", UUID.randomUUID().toString()), p.optString("name"),
                p.optString("category", "Barang"), p.optLong("price"), p.optInt("stock"),
                p.optLong("cost", 0L), p.optInt("warrantyDays", 0).coerceIn(0, 3650))) } }
        o.optJSONArray("sales")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            val items = mutableListOf<SaleItem>()
            x.optJSONArray("items")?.let { ia -> for (j in 0 until ia.length()) { val it = ia.getJSONObject(j)
                items.add(SaleItem(it.optString("productId"), it.optString("name"), it.optLong("price"),
                    it.optInt("qty", 1), it.optLong("cost", 0L),
                    it.optInt("warrantyDays", 0).coerceIn(0, 3650))) } }
            val pays = mutableListOf<ServicePay>()
            x.optJSONArray("payments")?.let { pa -> for (j in 0 until pa.length()) { val p = pa.getJSONObject(j)
                pays.add(ServicePay(p.optLong("amount"), p.optLong("ts"), p.optString("method", "Tunai"), p.optString("id"))) } }
            val refunds = mutableListOf<RefundEvent>()
            x.optJSONArray("refunds")?.let { ra -> for (j in 0 until ra.length()) { val r = ra.getJSONObject(j)
                refunds.add(RefundEvent(r.optLong("amount"), r.optLong("ts"),
                    r.optString("method", "Tunai"), r.optString("reason"))) } }
            d.sales.add(Sale(x.optString("code"), x.optLong("ts"), x.optString("customer"), items,
                x.optString("method", "Tunai"), x.optLong("total"), x.optLong("received"), x.optLong("change"),
                x.optBoolean("seed"), x.optString("customerWa"), x.optLong("dueTs", 0L),
                pays, x.optBoolean("hasPayments", false), x.optString("customerId"),
                x.optLong("voidedAt", 0L), x.optString("voidReason"), x.optString("voidMethod"),
                refunds)) } }
        o.optJSONArray("services")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            val pays = mutableListOf<ServicePay>()
            x.optJSONArray("payments")?.let { pa -> for (j in 0 until pa.length()) { val p = pa.getJSONObject(j)
                pays.add(ServicePay(p.optLong("amount"), p.optLong("ts"), p.optString("method", "Tunai"), p.optString("id"))) } }
            val photos = mutableListOf<ServicePhoto>()
            x.optJSONArray("photos")?.let { pha -> for (j in 0 until pha.length()) { val ph = pha.getJSONObject(j)
                val fn = ph.optString("fileName")
                // Only plain internal filenames; never a path from a backup file.
                if (fn.isNotBlank() && !fn.contains("/") && !fn.contains("\\") && !fn.contains(".."))
                    photos.add(ServicePhoto(ph.optString("id", UUID.randomUUID().toString()), fn,
                        if (ph.optString("label") == "selesai") "selesai" else "masuk",
                        ph.optLong("ts"))) } }
            d.services.add(Service(x.optString("code"), x.optLong("ts"), x.optString("customer"),
                x.optString("wa"), x.optString("phone"), x.optString("imei4"), x.optString("complaint"),
                x.optLong("estimate"), x.optString("status", "Menunggu"), pays, x.optBoolean("seed"),
                x.optLong("statusTs", 0L), x.optLong("lastRemindedTs", 0L), x.optLong("dueTs", 0L),
                x.optString("sparepartId"), x.optString("sparepartName"),
                x.optLong("sparepartCost", 0L), x.optInt("sparepartQty", 0),
                x.optString("customerId"), x.optInt("warrantyDays", 30).coerceIn(0, 3650),
                x.optString("warrantyClaimOf"), photos,
                x.optLong("voidedAt", 0L), x.optString("voidReason"), x.optString("voidMethod"))) } }
        o.optJSONArray("stockIns")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            d.stockIns.add(StockIn(x.optString("id", UUID.randomUUID().toString()), x.optLong("ts"),
                x.optString("productId"), x.optString("productName"), x.optInt("qty"),
                x.optLong("unitCost"), x.optString("supplier"), x.optString("note"),
                x.optBoolean("seed"))) } }
        o.optJSONArray("customers")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            d.customers.add(Customer(x.optString("id", UUID.randomUUID().toString()), x.optString("name"),
                x.optString("wa"), x.optString("address"), x.optString("note"),
                x.optBoolean("seed"), x.optLong("createdTs", 0L))) } }
        o.optJSONArray("expenses")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            d.expenses.add(Expense(x.optString("id", UUID.randomUUID().toString()), x.optLong("ts"),
                x.optString("category", "Lainnya"), x.optLong("amount"), x.optString("note"),
                x.optString("method", "Tunai"), x.optBoolean("seed"))) } }
        o.optJSONArray("closings")?.let { arr -> for (i in 0 until arr.length()) { val x = arr.getJSONObject(i)
            d.closings.add(CashClosing(x.optString("id", UUID.randomUUID().toString()), x.optLong("dayTs"),
                x.optLong("expectedCash"), x.optLong("physical"), x.optLong("difference"),
                x.optString("note"), x.optLong("closedAt", 0L), x.optLong("editedAt", 0L),
                x.optString("reopenReason"), x.optLong("cashIn", 0L), x.optLong("cashOut", 0L),
                x.optLong("qrisTotal", 0L), x.optLong("transferTotal", 0L),
                x.optBoolean("seed"))) } }
        return d
    }
}
