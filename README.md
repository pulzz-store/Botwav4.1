# Asisten JP v4.1 (`id.pulzzstore.asistenjp`)

Aplikasi Android native (Kotlin, **100% offline tanpa izin `INTERNET`**) untuk auto-scan & reforward JP di WhatsApp (skala 100–200 admin).

## Yang Diperbarui di v4.1
1. **Nomor HP BUKAN lagi kunci wajib!**
   - Admin yang melarang mencantumkan nomor tetap **LOLOS** otomatis selama cocok **kunci konten/produk** atau **penanda format admin**.
   - Nomor HP hanya dipakai sebagai **sinyal tambahan (opsional)** — ada toggle *"Wajibkan nomor penjual"* yang default-nya **MATI**.
2. **Dua Bagian Kunci Terpisah — Keduanya Bisa Diedit Bebas:**
   - **Kartu 4 — Kunci Bawaan:** kunci produk `JASUN`, `SERBA_3K`, kunci merek toko, penanda format admin (tanpa blokir `rekber`), nomor opsional, dan blokir keras. Semuanya bisa diedit langsung, dimatikan dengan 1 centang, atau dikembalikan ke default lewat tombol **Reset**.
   - **Kartu 5 — Kunci Editan Saya (Custom):** tambahkan produk custom (`NAMA=kata1, kata2` per baris), kunci konten umum, penanda format unik, nomor tambahan opsional, dan blokir keras custom tanpa perlu build ulang APK.
3. **Anti Salah Deteksi Buyer:**
   - Opsi *"Hanya ambil bubble kirimanku (kanan/hijau) saat scan WA"* aktif secara default agar tidak salah menangkap pesan pertanyaan masuk dari buyer/admin.
   - Kata umum tunggal seperti `followers` saja dihapus dari kunci bawaan agar pertanyaan buyer (`"500 followers berapa?"`) tetap di-skip.
4. **Uji Deteksi Langsung (Kartu 6):**
   - Tombol **Uji** langsung membaca isi kolom Kunci Bawaan & Custom yang sedang kamu ketik (bahkan sebelum menekan Simpan), dilengkapi tombol preset **`Tanpa No`**, **`3K No-Telp`**, **`SEN17`**, dan **`Buyer`**.

## Build APK dari HP (tanpa PC)
1. Push isi `AsistenJP-Android-v4.1.zip` ke repositori GitHub (`pulzz-store/Botwav2` atau `pulzz-store/botwa`).
2. Jalankan workflow **Build Asisten JP v4.1 APK** di tab **Actions**.
3. Unduh artefak **`AsistenJP-v4.1-debug-apk`** (`AsistenJP-v4.1-debug.apk`).
4. Jika saat memasang muncul bentrok tanda tangan dengan `v4.0` lama (karena debug keystore GitHub Actions baru tiap build), hapus `Asisten JP v4` lama dulu lalu pasang `v4.1`, kemudian aktifkan lagi Aksesibilitas (*Izinkan setelan terbatas*).
