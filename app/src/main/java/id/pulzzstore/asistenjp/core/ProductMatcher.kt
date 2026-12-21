package id.pulzzstore.asistenjp.core

import java.security.MessageDigest
import java.util.Locale

object ProductMatcher {

    // Raw triple-quoted Kotlin regex strings: zero illegal escape risk
    private val whitespaceRegex = Regex("""\s+""")
    private val nonDigitRegex = Regex("""\D+""")
    private val zeroWidthRegex = Regex("[\u200B-\u200D\uFEFF]")
    private val punctuationCleanRegex = Regex("""[^\p{L}\p{N}\s:/._-]""")
    private val productKeySanitizeRegex = Regex("""[^A-Z0-9_]+""")

    fun normalizeChatKey(name: String): String {
        return name
            .replace(zeroWidthRegex, "")
            .replace("…", "")
            .replace("...", "")
            .lowercase(Locale.ROOT)
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun chatNamesMatch(expectedName: String, candidateName: String): Boolean {
        val exp = normalizeChatKey(expectedName)
        val cand = normalizeChatKey(candidateName)
        if (exp.isBlank() || cand.isBlank()) return false
        if (exp == cand) return true
        val expTrimmed = exp.take(18).trim()
        val candTrimmed = cand.take(18).trim()
        return (exp.length >= 6 && cand.startsWith(exp)) ||
            (cand.length >= 6 && exp.startsWith(cand)) ||
            (expTrimmed.length >= 10 && candTrimmed == expTrimmed)
    }

    fun normalizePhoneVariants(phones: List<String>): List<String> {
        val variants = mutableSetOf<String>()
        for (raw in phones) {
            val digits = raw.replace(nonDigitRegex, "")
            if (digits.length < 8) continue
            variants.add(digits)
            if (digits.startsWith("0") && digits.length >= 9) {
                variants.add(digits.substring(1))
                variants.add("62" + digits.substring(1))
            } else if (digits.startsWith("62") && digits.length >= 10) {
                val tail = digits.substring(2)
                variants.add(tail)
                variants.add("0$tail")
            }
        }
        return variants.toList()
    }

    fun normalizeText(raw: String): String {
        return raw
            .replace(zeroWidthRegex, "")
            .lowercase(Locale.ROOT)
            .replace(punctuationCleanRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun parseCustomProductRules(rawLines: String): Map<String, List<String>> {
        val map = linkedMapOf<String, MutableList<String>>()
        for (line in rawLines.split("\n")) {
            val trimmed = line.trim()
            if (trimmed.isBlank()) continue
            val sepIdx = trimmed.indexOf('=').takeIf { it > 0 } ?: continue
            val rawName = trimmed.substring(0, sepIdx).trim()
                .uppercase(Locale.ROOT)
                .replace(whitespaceRegex, "_")
                .replace(productKeySanitizeRegex, "")
            if (rawName.isBlank()) continue
            val keys = trimmed.substring(sepIdx + 1)
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (keys.isEmpty()) continue
            val bucket = map.getOrPut(rawName) { mutableListOf() }
            bucket.addAll(keys)
        }
        return map
    }

    private fun countNonOverlapping(rawKeys: List<String>): Int {
        val sorted = rawKeys.map { normalizeText(it) }.filter { it.isNotBlank() }.distinct()
            .sortedByDescending { it.length }
        val kept = mutableListOf<String>()
        for (k in sorted) {
            if (kept.none { it.contains(k) }) kept.add(k)
        }
        return kept.size
    }

    private fun matchPhrase(clean: String, cleanCompact: String, rawKey: String): Boolean {
        val norm = normalizeText(rawKey)
        if (norm.isBlank()) return false
        return if (norm.contains(" ") || norm.contains(":") || norm.contains("/") || norm.contains(".")) {
            val normCompact = norm.replace(whitespaceRegex, "")
            clean.contains(norm) || (norm.contains(":") && cleanCompact.contains(normCompact))
        } else {
            Regex("""\b""" + Regex.escape(norm) + """\b""").containsMatchIn(clean)
        }
    }

    /**
     * Evaluasi pesan JP dengan nomor HP OPSIONAL (bukan syarat wajib!).
     * Menggabungkan Kunci Bawaan + Kunci Editan Saya (Custom) sesuai toggle user.
     */
    fun evaluate(rawText: String, cfg: KeyConfig): MatchResult {
        val clean = normalizeText(rawText)
        val cleanCompact = clean.replace(whitespaceRegex, "")

        if (clean.length < 15) {
            return MatchResult(
                matched = false,
                productKey = "-",
                matchedSource = "-",
                matchedPhone = "",
                matchedContentKeys = emptyList(),
                matchedMarkers = emptyList(),
                contentHash = "",
                reason = "Teks terlalu pendek"
            )
        }

        if (!cfg.useBuiltinKeys && !cfg.useCustomKeys) {
            return MatchResult(
                matched = false,
                productKey = "-",
                matchedSource = "-",
                matchedPhone = "",
                matchedContentKeys = emptyList(),
                matchedMarkers = emptyList(),
                contentHash = "",
                reason = "Kunci Bawaan & Kunci Custom sama-sama nonaktif"
            )
        }

        // 1. Blokir keras (gabungan bawaan + custom sesuai toggle)
        val hardBlocked = buildList {
            if (cfg.useBuiltinKeys) addAll(cfg.builtinHardBlocked)
            if (cfg.useCustomKeys) addAll(cfg.customHardBlocked)
        }
        for (blocked in hardBlocked) {
            val b = normalizeText(blocked)
            if (b.isBlank()) continue
            val hit = if (b.contains(" ")) {
                clean.contains(b)
            } else {
                Regex("""\b""" + Regex.escape(b) + """\b""").containsMatchIn(clean)
            }
            if (hit) {
                return MatchResult(
                    matched = false,
                    productKey = "-",
                    matchedSource = "-",
                    matchedPhone = "",
                    matchedContentKeys = emptyList(),
                    matchedMarkers = emptyList(),
                    contentHash = "",
                    reason = "Ditolak (blokir keras: $b)"
                )
            }
        }

        // 2. Cek nomor penjual (OPSIONAL — hanya wajib jika user mencentang 'Wajibkan nomor penjual')
        val activePhones = buildList {
            if (cfg.useBuiltinKeys) addAll(cfg.builtinPhones)
            if (cfg.useCustomKeys) addAll(cfg.customPhones)
        }
        val digitsOnly = rawText.replace(nonDigitRegex, "")
        val phoneVariants = normalizePhoneVariants(activePhones)
        val matchedPhone = phoneVariants.firstOrNull { digitsOnly.contains(it) }.orEmpty()

        if (cfg.requirePhone && matchedPhone.isEmpty()) {
            return MatchResult(
                matched = false,
                productKey = "-",
                matchedSource = "-",
                matchedPhone = "",
                matchedContentKeys = emptyList(),
                matchedMarkers = emptyList(),
                contentHash = "",
                reason = "Opsi 'Wajib Nomor' aktif, nomor penjual tidak ada"
            )
        }

        // 3. Cek penanda format admin (bawaan & custom)
        val builtinMarkersHit = if (cfg.useBuiltinKeys) {
            cfg.builtinFormatMarkers.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()
        val customMarkersHit = if (cfg.useCustomKeys) {
            cfg.customFormatMarkers.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()
        val allMarkersHit = (builtinMarkersHit + customMarkersHit).distinctBy { normalizeText(it) }

        // 4. Cek kunci konten/produk (Custom Produk, Custom Umum, Bawaan JASUN, Bawaan SERBA_3K, Merek Toko)
        val customProductHits = linkedMapOf<String, List<String>>()
        if (cfg.useCustomKeys) {
            for ((prodName, keys) in cfg.customProductRules) {
                val hits = keys.filter { matchPhrase(clean, cleanCompact, it) }
                if (hits.isNotEmpty()) customProductHits[prodName] = hits
            }
        }
        val customContentHits = if (cfg.useCustomKeys) {
            cfg.customContentKeys.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()

        val jasunHits = if (cfg.useBuiltinKeys) {
            cfg.builtinJasunKeys.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()
        val serbaHits = if (cfg.useBuiltinKeys) {
            cfg.builtinSerba3kKeys.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()
        val storeHits = if (cfg.useBuiltinKeys) {
            cfg.builtinStoreKeys.filter { matchPhrase(clean, cleanCompact, it) }
        } else emptyList()

        val allCustomContentList = customProductHits.values.flatten() + customContentHits
        val allBuiltinContentList = jasunHits + serbaHits + storeHits
        val allCustomContentCount = countNonOverlapping(allCustomContentList)
        val allBuiltinContentCount = countNonOverlapping(allBuiltinContentList)
        val totalContentCount = countNonOverlapping(allCustomContentList + allBuiltinContentList)
        val hasPhone = matchedPhone.isNotEmpty()
        val isQuestionLike = (
            allMarkersHit.isEmpty() && !hasPhone && totalContentCount < 2 && (
                rawText.contains("?") ||
                    clean.startsWith("bang ") ||
                    clean.startsWith("min ") ||
                    clean.startsWith("gan ") ||
                    clean.startsWith("kak ") ||
                    clean.startsWith("halo ")
                )
            )

        // 5. Aturan lolos TANPA mewajibkan nomor HP:
        //    A. Format admin + (kunci konten ATAU nomor penjual)
        //    B. >= 2 penanda format admin (contoh format baru tanpa nomor & belum ada kunci produknya)
        //    C. Kunci Custom user (langsung dipercaya, kecuali pertanyaan masuk 1-baris dari buyer)
        //    D. >= 2 kunci konten bawaan (contoh caption produk murni tanpa header admin & tanpa nomor)
        //    E. >= 1 kunci konten/toko bawaan + nomor penjual (opsional bonus)
        //    F. >= 1 frasa panjang kunci bawaan (>= 3 kata atau >= 14 huruf) pada caption panjang (>= 60 karakter, bukan pertanyaan)
        val hasStrongMultiWordBuiltin = (jasunHits + serbaHits + storeHits).any {
            val norm = normalizeText(it)
            val w = norm.split(" ").filter { tok -> tok.isNotBlank() }
            w.size >= 3 || norm.length >= 14
        }

        val ruleA = allMarkersHit.isNotEmpty() && (totalContentCount >= 1 || hasPhone)
        val ruleB = allMarkersHit.size >= 2 && clean.length >= 25
        val ruleC = allCustomContentCount >= 1 && !isQuestionLike
        val ruleD = allBuiltinContentCount >= 2 && !isQuestionLike
        val ruleE = allBuiltinContentCount >= 1 && hasPhone
        val ruleF = hasStrongMultiWordBuiltin && clean.length >= 60 && !rawText.contains("?") && !isQuestionLike

        if (!(ruleA || ruleB || ruleC || ruleD || ruleE || ruleF)) {
            val why = when {
                hasPhone && allMarkersHit.isEmpty() && totalContentCount == 0 ->
                    "Ada nomor, tapi tidak ada kunci konten/format JP"
                isQuestionLike ->
                    "Terdeteksi seperti pertanyaan pendek buyer"
                else ->
                    "Tidak cocok kunci produk maupun format JP"
            }
            return MatchResult(
                matched = false,
                productKey = "-",
                matchedSource = "-",
                matchedPhone = matchedPhone,
                matchedContentKeys = (customContentHits + jasunHits + serbaHits + storeHits).take(4),
                matchedMarkers = allMarkersHit.take(4),
                contentHash = "",
                reason = why
            )
        }

        // 6. Tentukan nama kunci produk (prioritaskan Custom Produk -> Bawaan SERBA_3K / JASUN -> Custom Umum -> Fallback JP_XXXXXX)
        val customTopProduct = customProductHits.maxByOrNull { it.value.size }?.key
        val productKey = when {
            customTopProduct != null -> customTopProduct
            serbaHits.size >= 2 && serbaHits.size >= jasunHits.size -> "SERBA_3K"
            jasunHits.isNotEmpty() && jasunHits.size >= serbaHits.size -> "JASUN"
            serbaHits.isNotEmpty() -> "SERBA_3K"
            customContentHits.isNotEmpty() -> "CUSTOM_${sha256Short(normalizeText(customContentHits.first())).take(5).uppercase(Locale.ROOT)}"
            else -> {
                val sig = clean.split(" ").filter { it.length >= 4 }.take(6).joinToString("-")
                "JP_${sha256Short(sig).take(6).uppercase(Locale.ROOT)}"
            }
        }

        val usedCustom = allCustomContentCount > 0 || customMarkersHit.isNotEmpty()
        val usedBuiltin = allBuiltinContentCount > 0 || builtinMarkersHit.isNotEmpty()
        val sourceLabel = when {
            usedCustom && usedBuiltin -> "Custom + Bawaan"
            usedCustom -> "Custom"
            usedBuiltin -> "Bawaan"
            else -> "Nomor"
        }

        val contentSummary = buildList {
            customProductHits[customTopProduct]?.let { addAll(it) }
            addAll(customContentHits)
            if (productKey == "SERBA_3K") addAll(serbaHits) else addAll(jasunHits)
            addAll(storeHits)
        }.distinct().take(4)

        val contentHash = sha256Short("$productKey|${clean.take(180)}")
        val phoneNote = if (hasPhone) "no: ok" else "tanpa no"
        val detail = when {
            contentSummary.isNotEmpty() -> "kunci: ${contentSummary.take(2).joinToString(", ")}"
            allMarkersHit.isNotEmpty() -> "format: ${allMarkersHit.take(2).joinToString(", ")}"
            else -> "cocok"
        }

        return MatchResult(
            matched = true,
            productKey = productKey,
            matchedSource = sourceLabel,
            matchedPhone = matchedPhone,
            matchedContentKeys = contentSummary,
            matchedMarkers = allMarkersHit.take(4),
            contentHash = contentHash,
            reason = "LOLOS [$productKey] · $sourceLabel · $phoneNote · $detail"
        )
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
