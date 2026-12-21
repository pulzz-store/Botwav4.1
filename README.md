# Asisten JP v4.2 (`id.pulzzstore.asistenjp`)

Versi **Full-Auto 100%** — sekali klik **Mulai**, tinggal, semua chat WhatsApp otomatis diproses sampai selesai.

## Perubahan Utama di v4.2
1. **Fix Error Kompilasi `ProductMatcher.kt:74`:** `.ifBlank { continue }` sudah diganti `if (rawName.isBlank()) continue` (kompatibel penuh dengan Kotlin 1.9.24).
2. **Fix Macet di Layar Teruskan (`Forward Picker`):**
   - `NodeFinder.findTargetContactInPicker` sekarang mengabaikan kolom pencarian (`EditText`) dan mendukung *fallback* klik hasil pencarian teratas jika nama kontak terpotong (`…`).
   - `NodeFinder.findSendButtonWithBounds` sekarang selalu pakai klik node **dan fallback tap koordinat** pada tombol Kirim hijau (termasuk fallback pojok kanan bawah jika node button tidak terbaca).
3. **Tidak Ada Chat yang Dilewatin — Otomatis Kirim `"bantu jp in"`:**
   - Chat buyer atau admin yang tidak punya/tidak open JP **tidak lagi di-skip**. Bot otomatis mengetik dan mengirim teks **`bantu jp in`** (bisa kamu edit langsung di Kartu 2), lalu lanjut ke chat berikutnya.
4. **Mode Simulasi Default = MATI:**
   - Begitu ditekan **Mulai**, bot langsung menggerakkan WhatsApp secara nyata.
