package id.pulzzstore.asistenjp.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("asistenjp_prefs_v4_1", Context.MODE_PRIVATE)

    companion object {
        // --- DEFAULTS KUNCI BAWAAN (semua bisa diedit user & direset) ---
        // Hindari kata tunggal terlalu umum seperti "followers" sendirian agar chat tanya buyer tidak salah lolos!
        const val DEFAULT_BUILTIN_JASUN =
            "jasa suntik sosmed,suntik sosmed,suntik ig,saluran wa,harga mulai dari 5k,mulai dari 5k,pengikut saluran,1.000 followers,1.000 likes,1.000 views"
        const val DEFAULT_BUILTIN_SERBA_3K =
            "apk x jasa logo serba 3k,serba 3k,apk jasun 3k,apk jasun,apk nokos 3k,apk nokos,apk qr no ktp,kamera ip,music no iklan,pixleb premium,jasa bikin logo,logo jb,nonton film luar x indo"
        const val DEFAULT_BUILTIN_STORE_KEYS =
            "pulzzstore,pulzz store,proses super kilat,no password"
        const val DEFAULT_BUILTIN_FORMAT_MARKERS =
            "format jp,jaspost,format sell,jasa jual akun,bukan akun admin,bukan stok,titipan member,mc :,mc / rekber,no penjual,no seller,nomer:,nama seller,wajib rekber,wajib menggunakan mc,gunakan jasa admin,no rekber = auto scam,minat? chat admin"
        const val DEFAULT_BUILTIN_PHONES = "087869293876,0878-6929-3876"
        // TIDAK memuat 'rekber', 'jual', 'akun', 'dana', 'buyer' agar format Keyy/SEN17/Skyzo lolos!
        const val DEFAULT_BUILTIN_HARD_BLOCKED =
            "akun ff,free fire,mobile legends,mlbb,mlm,jual hp,hp second"

        const val DEFAULT_SKIP_CHAT_NAMES =
            "diarsipkan,archived,saluran,channels,status,komunitas,communities,meta ai,whatsapp,chat terkunci,locked chats,siaran baru,grup baru"
        private const val MAX_LOGS = 150
    }

    // --- Operational flags ---
    var isRunning: Boolean
        get() = sp.getBoolean("is_running", false)
        set(v) = sp.edit().putBoolean("is_running", v).apply()

    var simulationMode: Boolean
        get() = sp.getBoolean("simulation_mode", true)
        set(v) = sp.edit().putBoolean("simulation_mode", v).apply()

    var startInArchive: Boolean
        get() = sp.getBoolean("start_in_archive", false)
        set(v) = sp.edit().putBoolean("start_in_archive", v).apply()

    var useCurrentScreen: Boolean
        get() = sp.getBoolean("use_current_screen", false)
        set(v) = sp.edit().putBoolean("use_current_screen", v).apply()

    var skipGroupChats: Boolean
        get() = sp.getBoolean("skip_group_chats", true)
        set(v) = sp.edit().putBoolean("skip_group_chats", v).apply()

    var onlyOutgoingBubbles: Boolean
        get() = sp.getBoolean("only_outgoing_bubbles", true)
        set(v) = sp.edit().putBoolean("only_outgoing_bubbles", v).apply()

    var sendJpPrefix: Boolean
        get() = sp.getBoolean("send_jp_prefix", false)
        set(v) = sp.edit().putBoolean("send_jp_prefix", v).apply()

    var jpPrefixText: String
        get() = sp.getString("jp_prefix_text", "Jp") ?: "Jp"
        set(v) = sp.edit().putString("jp_prefix_text", v.trim().ifBlank { "Jp" }).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keep_screen_on", true)
        set(v) = sp.edit().putBoolean("keep_screen_on", v).apply()

    // --- Toggles Kunci Bawaan vs Kunci Editan Saya (Custom) ---
    var useBuiltinKeys: Boolean
        get() = sp.getBoolean("use_builtin_keys", true)
        set(v) = sp.edit().putBoolean("use_builtin_keys", v).apply()

    var useCustomKeys: Boolean
        get() = sp.getBoolean("use_custom_keys", true)
        set(v) = sp.edit().putBoolean("use_custom_keys", v).apply()

    // DEFAULT FALSE: nomor HP BUKAN kunci wajib!
    var requirePhone: Boolean
        get() = sp.getBoolean("require_phone", false)
        set(v) = sp.edit().putBoolean("require_phone", v).apply()

    // --- KUNCI BAWAAN (editable & resettable) ---
    var builtinJasunCsv: String
        get() = sp.getString("builtin_jasun_csv", DEFAULT_BUILTIN_JASUN) ?: DEFAULT_BUILTIN_JASUN
        set(v) = sp.edit().putString("builtin_jasun_csv", v.trim()).apply()

    var builtinSerba3kCsv: String
        get() = sp.getString("builtin_serba3k_csv", DEFAULT_BUILTIN_SERBA_3K) ?: DEFAULT_BUILTIN_SERBA_3K
        set(v) = sp.edit().putString("builtin_serba3k_csv", v.trim()).apply()

    var builtinStoreKeysCsv: String
        get() = sp.getString("builtin_store_keys_csv", DEFAULT_BUILTIN_STORE_KEYS) ?: DEFAULT_BUILTIN_STORE_KEYS
        set(v) = sp.edit().putString("builtin_store_keys_csv", v.trim()).apply()

    var builtinFormatMarkersCsv: String
        get() = sp.getString("builtin_format_markers_csv", DEFAULT_BUILTIN_FORMAT_MARKERS) ?: DEFAULT_BUILTIN_FORMAT_MARKERS
        set(v) = sp.edit().putString("builtin_format_markers_csv", v.trim()).apply()

    var builtinPhonesCsv: String
        get() = sp.getString("builtin_phones_csv", DEFAULT_BUILTIN_PHONES) ?: DEFAULT_BUILTIN_PHONES
        set(v) = sp.edit().putString("builtin_phones_csv", v.trim()).apply()

    var builtinHardBlockedCsv: String
        get() = sp.getString("builtin_hard_blocked_csv", DEFAULT_BUILTIN_HARD_BLOCKED) ?: DEFAULT_BUILTIN_HARD_BLOCKED
        set(v) = sp.edit().putString("builtin_hard_blocked_csv", v.trim()).apply()

    fun resetBuiltinKeys() {
        sp.edit()
            .putBoolean("use_builtin_keys", true)
            .putBoolean("require_phone", false)
            .putString("builtin_jasun_csv", DEFAULT_BUILTIN_JASUN)
            .putString("builtin_serba3k_csv", DEFAULT_BUILTIN_SERBA_3K)
            .putString("builtin_store_keys_csv", DEFAULT_BUILTIN_STORE_KEYS)
            .putString("builtin_format_markers_csv", DEFAULT_BUILTIN_FORMAT_MARKERS)
            .putString("builtin_phones_csv", DEFAULT_BUILTIN_PHONES)
            .putString("builtin_hard_blocked_csv", DEFAULT_BUILTIN_HARD_BLOCKED)
            .apply()
    }

    // --- KUNCI EDITAN SAYA (Custom) ---
    var customProductRulesText: String
        get() = sp.getString("custom_product_rules", "") ?: ""
        set(v) = sp.edit().putString("custom_product_rules", v.trim()).apply()

    var customContentKeysCsv: String
        get() = sp.getString("custom_content_keys_csv", "") ?: ""
        set(v) = sp.edit().putString("custom_content_keys_csv", v.trim()).apply()

    var customFormatMarkersCsv: String
        get() = sp.getString("custom_format_markers_csv", "") ?: ""
        set(v) = sp.edit().putString("custom_format_markers_csv", v.trim()).apply()

    var customPhonesCsv: String
        get() = sp.getString("custom_phones_csv", "") ?: ""
        set(v) = sp.edit().putString("custom_phones_csv", v.trim()).apply()

    var customHardBlockedCsv: String
        get() = sp.getString("custom_hard_blocked_csv", "") ?: ""
        set(v) = sp.edit().putString("custom_hard_blocked_csv", v.trim()).apply()

    fun clearCustomKeys() {
        sp.edit()
            .putString("custom_product_rules", "")
            .putString("custom_content_keys_csv", "")
            .putString("custom_format_markers_csv", "")
            .putString("custom_phones_csv", "")
            .putString("custom_hard_blocked_csv", "")
            .apply()
    }

    fun buildKeyConfig(): KeyConfig = KeyConfig(
        useBuiltinKeys = useBuiltinKeys,
        useCustomKeys = useCustomKeys,
        requirePhone = requirePhone,
        builtinJasunKeys = csvToList(builtinJasunCsv),
        builtinSerba3kKeys = csvToList(builtinSerba3kCsv),
        builtinStoreKeys = csvToList(builtinStoreKeysCsv),
        builtinFormatMarkers = csvToList(builtinFormatMarkersCsv),
        builtinPhones = csvToList(builtinPhonesCsv),
        builtinHardBlocked = csvToList(builtinHardBlockedCsv),
        customProductRules = ProductMatcher.parseCustomProductRules(customProductRulesText),
        customContentKeys = csvToList(customContentKeysCsv),
        customFormatMarkers = csvToList(customFormatMarkersCsv),
        customPhones = csvToList(customPhonesCsv),
        customHardBlocked = csvToList(customHardBlockedCsv)
    )

    var blacklistCsv: String
        get() = sp.getString("blacklist_csv", "") ?: ""
        set(v) = sp.edit().putString("blacklist_csv", v.trim()).apply()

    // --- Batch & Timing ---
    var batchAdminLimit: Int
        get() = sp.getInt("batch_admin_limit", 40).coerceIn(1, 250)
        set(v) = sp.edit().putInt("batch_admin_limit", v.coerceIn(1, 250)).apply()

    var maxDailyForwards: Int
        get() = sp.getInt("max_daily_forwards", 400).coerceIn(1, 1500)
        set(v) = sp.edit().putInt("max_daily_forwards", v.coerceIn(1, 1500)).apply()

    var minDelaySec: Int
        get() = sp.getInt("min_delay_sec", 8).coerceIn(3, 120)
        set(v) = sp.edit().putInt("min_delay_sec", v.coerceIn(3, 120)).apply()

    var maxDelaySec: Int
        get() = sp.getInt("max_delay_sec", 15).coerceIn(minDelaySec, 180)
        set(v) = sp.edit().putInt("max_delay_sec", v.coerceIn(minDelaySec, 180)).apply()

    var restIntervalMin: Int
        get() = sp.getInt("rest_interval_min", 10).coerceIn(2, 120)
        set(v) = sp.edit().putInt("rest_interval_min", v.coerceIn(2, 120)).apply()

    var restDurationMin: Int
        get() = sp.getInt("rest_duration_min", 3).coerceIn(1, 30)
        set(v) = sp.edit().putInt("rest_duration_min", v.coerceIn(1, 30)).apply()

    var maxScrollUpPerChat: Int
        get() = sp.getInt("max_scroll_up_chat", 6).coerceIn(1, 15)
        set(v) = sp.edit().putInt("max_scroll_up_chat", v.coerceIn(1, 15)).apply()

    var maxScrollDownList: Int
        get() = sp.getInt("max_scroll_down_list", 60).coerceIn(5, 250)
        set(v) = sp.edit().putInt("max_scroll_down_list", v.coerceIn(5, 250)).apply()

    var maxProductsPerAdmin: Int
        get() = sp.getInt("max_products_per_admin", 3).coerceIn(1, 8)
        set(v) = sp.edit().putInt("max_products_per_admin", v.coerceIn(1, 8)).apply()

    var nonAdminCacheDays: Int
        get() = sp.getInt("non_admin_cache_days", 7).coerceIn(0, 30)
        set(v) = sp.edit().putInt("non_admin_cache_days", v.coerceIn(0, 30)).apply()

    fun csvToList(raw: String): List<String> =
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun getSkipChatNames(): Set<String> =
        csvToList(DEFAULT_SKIP_CHAT_NAMES).map { ProductMatcher.normalizeChatKey(it) }.toSet()

    fun isBlacklisted(chatName: String): Boolean {
        val key = ProductMatcher.normalizeChatKey(chatName)
        if (key.isBlank()) return false
        return csvToList(blacklistCsv).any { entry ->
            ProductMatcher.chatNamesMatch(entry, key)
        }
    }

    fun addToBlacklist(chatName: String) {
        val clean = chatName.trim()
        if (clean.isBlank()) return
        if (!isBlacklisted(clean)) {
            val list = csvToList(blacklistCsv).toMutableList()
            list.add(clean)
            blacklistCsv = list.joinToString(", ")
        }
        removeKnownAdmin(clean)
    }

    // --- Date rollover for daily checkpoint ---
    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun ensureToday() {
        val today = todayKey()
        if (sp.getString("checkpoint_day", "") != today) {
            sp.edit()
                .putString("checkpoint_day", today)
                .putInt("today_forwards", 0)
                .putString("done_products_today", "{}")
                .putString("done_admins_today", "[]")
                .putString("jp_sent_today", "[]")
                .apply()
        }
    }

    fun getTodayForwards(): Int {
        ensureToday()
        return sp.getInt("today_forwards", 0)
    }

    fun incrementTodayForwards(): Int {
        ensureToday()
        val next = sp.getInt("today_forwards", 0) + 1
        sp.edit().putInt("today_forwards", next).apply()
        return next
    }

    fun isProductDoneToday(adminKey: String, productKey: String): Boolean {
        ensureToday()
        val obj = runCatching { JSONObject(sp.getString("done_products_today", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        return obj.has("$adminKey|$productKey")
    }

    fun countProductsDoneToday(adminKey: String): Int {
        ensureToday()
        val obj = runCatching { JSONObject(sp.getString("done_products_today", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        var count = 0
        val prefix = "$adminKey|"
        val it = obj.keys()
        while (it.hasNext()) {
            if (it.next().startsWith(prefix)) count++
        }
        return count
    }

    fun markProductDoneToday(adminKey: String, productKey: String) {
        ensureToday()
        val obj = runCatching { JSONObject(sp.getString("done_products_today", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        obj.put("$adminKey|$productKey", System.currentTimeMillis())
        sp.edit().putString("done_products_today", obj.toString()).apply()
    }

    fun isAdminDoneToday(adminKey: String): Boolean {
        ensureToday()
        val arr = runCatching { JSONArray(sp.getString("done_admins_today", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            if (ProductMatcher.chatNamesMatch(arr.optString(i), adminKey)) return true
        }
        return false
    }

    fun markAdminDoneToday(adminKey: String) {
        ensureToday()
        if (isAdminDoneToday(adminKey)) return
        val arr = runCatching { JSONArray(sp.getString("done_admins_today", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        arr.put(adminKey)
        sp.edit().putString("done_admins_today", arr.toString()).apply()
    }

    fun getAdminsDoneTodayCount(): Int {
        ensureToday()
        return runCatching { JSONArray(sp.getString("done_admins_today", "[]") ?: "[]").length() }
            .getOrDefault(0)
    }

    fun hasSentJpToday(adminKey: String): Boolean {
        ensureToday()
        val arr = runCatching { JSONArray(sp.getString("jp_sent_today", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            if (arr.optString(i) == adminKey) return true
        }
        return false
    }

    fun markJpSentToday(adminKey: String) {
        ensureToday()
        if (hasSentJpToday(adminKey)) return
        val arr = runCatching { JSONArray(sp.getString("jp_sent_today", "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        arr.put(adminKey)
        sp.edit().putString("jp_sent_today", arr.toString()).apply()
    }

    fun resetTodayCheckpoint() {
        sp.edit()
            .putString("checkpoint_day", todayKey())
            .putInt("today_forwards", 0)
            .putString("done_products_today", "{}")
            .putString("done_admins_today", "[]")
            .putString("jp_sent_today", "[]")
            .apply()
    }

    // --- Known Admins Auto-Discovery Registry ---
    fun recordKnownAdmin(displayName: String, productKey: String, incrementedForward: Boolean) {
        val key = ProductMatcher.normalizeChatKey(displayName)
        if (key.isBlank()) return
        val obj = runCatching { JSONObject(sp.getString("known_admins_json", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val rec = obj.optJSONObject(key) ?: JSONObject()
        rec.put("name", displayName.trim())
        rec.put("lastSeen", System.currentTimeMillis())
        val prodSet = (rec.optString("products", "").split("|").filter { it.isNotBlank() }).toMutableSet()
        if (productKey.isNotBlank() && productKey != "-") prodSet.add(productKey)
        rec.put("products", prodSet.sorted().joinToString("|"))
        val prev = rec.optInt("totalFwd", 0)
        rec.put("totalFwd", if (incrementedForward) prev + 1 else prev)
        obj.put(key, rec)
        sp.edit().putString("known_admins_json", obj.toString()).apply()
        removeFromNonAdminCache(key)
    }

    fun isKnownAdmin(chatName: String): Boolean {
        val key = ProductMatcher.normalizeChatKey(chatName)
        val obj = runCatching { JSONObject(sp.getString("known_admins_json", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        if (obj.has(key)) return true
        val it = obj.keys()
        while (it.hasNext()) {
            if (ProductMatcher.chatNamesMatch(it.next(), key)) return true
        }
        return false
    }

    fun removeKnownAdmin(chatName: String) {
        val key = ProductMatcher.normalizeChatKey(chatName)
        val obj = runCatching { JSONObject(sp.getString("known_admins_json", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val toRemove = mutableListOf<String>()
        val it = obj.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k == key || ProductMatcher.chatNamesMatch(k, key)) toRemove.add(k)
        }
        toRemove.forEach { obj.remove(it) }
        sp.edit().putString("known_admins_json", obj.toString()).apply()
    }

    fun getKnownAdmins(): List<KnownAdminRecord> {
        val obj = runCatching { JSONObject(sp.getString("known_admins_json", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val out = mutableListOf<KnownAdminRecord>()
        val it = obj.keys()
        while (it.hasNext()) {
            val key = it.next()
            val rec = obj.optJSONObject(key) ?: continue
            val products = rec.optString("products", "").split("|").filter { p -> p.isNotBlank() }.toSet()
            out.add(
                KnownAdminRecord(
                    key = key,
                    displayName = rec.optString("name", key),
                    products = products,
                    lastSeenMs = rec.optLong("lastSeen", 0L),
                    totalForwards = rec.optInt("totalFwd", 0)
                )
            )
        }
        return out.sortedByDescending { it.lastSeenMs }
    }

    // --- Non-admin buyer cache ---
    fun markNonAdmin(chatName: String) {
        if (nonAdminCacheDays <= 0 || isKnownAdmin(chatName)) return
        val key = ProductMatcher.normalizeChatKey(chatName)
        if (key.isBlank()) return
        val obj = runCatching { JSONObject(sp.getString("non_admin_cache", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        obj.put(key, System.currentTimeMillis())
        sp.edit().putString("non_admin_cache", obj.toString()).apply()
    }

    fun isCachedNonAdmin(chatName: String): Boolean {
        if (nonAdminCacheDays <= 0 || isKnownAdmin(chatName)) return false
        val key = ProductMatcher.normalizeChatKey(chatName)
        val obj = runCatching { JSONObject(sp.getString("non_admin_cache", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val ts = obj.optLong(key, 0L)
        if (ts == 0L) return false
        val ttlMs = nonAdminCacheDays * 86_400_000L
        return (System.currentTimeMillis() - ts) < ttlMs
    }

    private fun removeFromNonAdminCache(key: String) {
        val obj = runCatching { JSONObject(sp.getString("non_admin_cache", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        if (obj.has(key)) {
            obj.remove(key)
            sp.edit().putString("non_admin_cache", obj.toString()).apply()
        }
    }

    fun getNonAdminCacheCount(): Int {
        val obj = runCatching { JSONObject(sp.getString("non_admin_cache", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        return obj.length()
    }

    fun clearNonAdminCache() {
        sp.edit().putString("non_admin_cache", "{}").apply()
    }

    // --- Logs ---
    fun appendLog(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$stamp] $message"
        val current = getLogsList().toMutableList()
        current.add(0, line)
        val trimmed = current.take(MAX_LOGS).joinToString(separator = "\n")
        sp.edit().putString("activity_logs", trimmed).apply()
    }

    fun getLogsText(): String {
        val raw = sp.getString("activity_logs", "") ?: ""
        return if (raw.isBlank()) "Belum ada log." else raw
    }

    private fun getLogsList(): List<String> {
        val raw = sp.getString("activity_logs", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    fun clearLogs() {
        sp.edit().remove("activity_logs").apply()
    }
}
