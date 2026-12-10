<p align="center">
  <img src="docs/branding/readme/header.svg" alt="WargaKITA — Neighborhood, connected" width="100%" />
</p>

<p align="center">
  <strong>Platform digital terpadu untuk administrasi warga, iuran, kas RT, kegiatan lingkungan, dan asisten cerdas NawakAI.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Version-1.17.9%20%7C%20VC%2039-0D6B65?style=for-the-badge" alt="Version 1.17.9 (VC 39)" />
  <img src="https://img.shields.io/badge/Android-17%20%7C%20Material%203%20Expressive-315C75?style=for-the-badge" alt="Android 17 Material 3 Expressive" />
  <img src="https://img.shields.io/badge/Platform-Android%20%2B%20Web%20PWA-3E806F?style=for-the-badge" alt="Android and Web PWA" />
  <img src="https://img.shields.io/badge/Languages-ID%20%C2%B7%20EN%20%C2%B7%20JV-7565A8?style=for-the-badge" alt="Indonesian English Javanese" />
</p>

> **RT 17 / RW 03 Kebonagung, Pakisaji, Malang**
>
> WargaKITA membantu pengurus dan warga mengelola informasi lingkungan dalam satu tempat: data keluarga, kalender kegiatan, iuran tahunan, kas RT, laporan, notifikasi real-time, dan NawakAI.

### Satu aplikasi, banyak kebutuhan lingkungan

| 🏘️ Administrasi warga | 💬 NawakAI | 💳 Iuran & kas | 🔔 Informasi real-time |
| :---: | :---: | :---: | :---: |
| Direktori KK dan warga | Asisten operasional RT | Pembayaran dan laporan | Agenda dan notifikasi |

---

**Sorotan rilis v1.17.9 (Version Code: 39)**

- **Pusat Notifikasi Android 17 & Carry-Over Saldo:** Notifikasi Material 3 Expressive, swipe untuk menghapus, serta saldo awal kas otomatis lintas bulan.
- **Keamanan WebView, WebSocket & SQL:** Trusted origin melalui WebViewAssetLoader, protokol WKNative, autentikasi WebSocket, dan migrasi hardening SQL 015.
- **Pembaruan APK dalam aplikasi:** Unduh dengan progres persentase dan ukuran real-time, deteksi build melalui versionCode, serta alur pemasangan Android.
- **Ekosistem Material You:** Lima tab, Desktop Navigation Rail, empat palet tema, dark mode, NawakAI + OCR lokal, laporan multi-format, dan 14 hak akses granular.

---

## Daftar Isi (Menu, Sub-Menu & Kegunaan)

<details open>
<summary><strong>Navigasi Lengkap Menu & Sub-Menu WargaKITA v1.17.9 (VC 39)</strong></summary>

1. [**Tab 1 — Dashboard & Pusat Kendali**](#1-tab-1--dashboard--pusat-kendali)
   - **1.1 Ringkasan KPI & Grafik Tren 6 Bulan:** Pantau total KK aktif, warga aktif, saldo kas approved, piutang iuran, dan grafik batang pemasukan 6 bulan (Desktop Navigation Rail & Mobile).
   - **1.2 Kalender Kegiatan Warga & Jadwal Ronda:** Lihat kalender bulanan, Agenda Resmi RT, jadwal ronda malam, dan sinkronisasi ke Kalender Android.
   - **1.3 Daftar Ulang Tahun & Kartu Ucapan Ulang Tahun:** Cetak/kirim kartu ucapan 3 tema visual + 6 template sesuai usia ke WhatsApp (edit kartu khusus *Developer, Pak RT, Wakil RT*).
   - **1.4 Pusat Notifikasi & Siaran Info Warga Real-Time:** Pemisahan tab *Info Warga* vs *Approval Kas* serta formulir *Siarkan Info Baru* langsung ke seluruh perangkat aktif via WebSocket.
2. [**Asisten Cerdas — NawakAI (Panduan Khusus & Fitur Lengkap)**](#2-asisten-cerdas--nawak-ai-panduan-khusus--fitur-lengkap)
   - **2.1 Beranda Cepat & Antarmuka Gemini (Terang & Gelap OLED):** Tombol mengambang *draggable* dengan 6 ekspresi maskot dan akses 1 ketuk ke perintah populer.
   - **2.2 Eksekusi Perintah Data RT Real-Time (Kas, Tunggakan, Janda, Ronda, Briefing & Draft WA):** Tanya-jawab bahasa Indonesia, singkatan WA, hingga dialek Jawa-Malangan (*NLU 5 lapis anti-typo*).
   - **2.3 Menu Lampiran `+` (Foto, Kamera, File Dokumen, Google Drive) & OCR Lokal:** Baca gambar nota/KTP/KK, PDF, Excel, dan Word langsung untuk dirangkum atau diimpor ke database.
   - **2.4 Voice Input Inline, Suara TTS Offline & Export Data Warga 4 Format:** Perintah suara 14-bar waveform, pembacaan suara lokal, filter status warga, dan export **PNG, Excel, Word `.docx`, & PDF**.
3. [**Tab 2 — Data Warga**](#3-tab-2--data-warga)
   - **3.1 Direktori Terurut Baku & Mode Sortir Ganda:** Tampilan *Urut KK & Tgl Lahir* (`Kepala → Istri → Anak → dst`) atau *Urut Abjad A–Z*.
   - **3.2 Pencarian Instan & Filter Status/Agama:** Filter *Permanen, Kontrak, Kost, Tidak Aktif, Pindah Domisili, Meninggal Dunia* serta agama.
   - **3.3 Tambah Warga Baru (1 KK) & Tambah Warga Lama (KK Ada):** Input keluarga baru lengkap atau penambahan anggota pada KK terdaftar.
   - **3.4 Tinjau, Edit Data Warga & Sensor NIK Otomatis:** Pembaruan profil, status *Meninggal Dunia*, sinkronisasi alamat ke tabel `households`, dan proteksi NIK.
4. [**Tab 3 — Data KK & Iuran Tahunan**](#4-tab-3--data-kk--iuran-tahunan)
   - **4.1 Navigasi Periode Lintas Tahun & 4 Kartu Filter Cepat:** Pergantian bulan/tahun (`2026 ↔ 2027`), progres kepatuhan, dan filter *Wajib Penuh, Janda Rukem, Kost Bebas, Menunggak*.
   - **4.2 Detail KK, Urutan Anggota & Pengaturan Tunggakan Manual Beda Tahun:** Rincian piutang lintas tahun, tombol *Ingatkan WhatsApp*, dan modal koreksi tunggakan historis (`>= 2020`).
   - **4.3 Catat Pembayaran Iuran, Cicilan FIFO & QRIS Layar Penuh:** Pembayaran cicilan lintas bulan, pelunasan otomatis tahun terlama (*FIFO*), bukti wajib foto, serta **QRIS Layar Penuh DANA** dengan kecerahan layar otomatis 100%.
5. [**Tab 4 — Cash RT & Pelaporan Petugas**](#5-tab-4--cash-rt--pelaporan-petugas)
   - **5.1 Kartu Saldo, KPI & Edit Saldo Awal:** Pemantauan Saldo Approved, Pemasukan, Pengeluaran, Saldo Awal, dan Tunggakan.
   - **5.2 Grafik Donat Pemasukan Material You:** Distribusi seluruh kategori pemasukan dengan tooltip tepi luar dan palet warna sesuai tema aktif.
   - **5.3 Laporan Kas Bulanan & Per Petugas (PDF):** Perbandingan *Month-over-Month (MoM)*, cakupan otomatis sesuai Bendahara login, daftar pembayar, dan cetak PDF.
   - **5.4 Riwayat Transaksi Detail, Catat Kas (10 Kategori) & Approval Kas:** Pencarian anti-loncat scroll, paginasi 10 item, foto nota, dan konfirmasi *ACC / Tolak* berlatar blur.
6. [**Tab 5 — Lainnya, Tema Material You & Update In-App**](#6-tab-5--lainnya-tema-material-you--update-in-app)
   - **6.1 Profil Akun, Edit Profil & Ganti Password:** Pengelolaan nama tampilan, nomor HP/WA, jabatan, dan foto profil per pengguna.
   - **6.2 Laporan Keuangan 1 Bulan (Multi-PNG & PDF) & Rekap Kas Tahunan:** Rincian saldo, daftar lengkap KK belum lunas, dan *highlight* Bulan Aktif di rekap 12 bulan.
   - **6.3 Import & Export Excel Database Warga + Riwayat Aktivitas:** Template Excel terformat, Export Global, Import massal anti-duplikat, dan log audit berpaginasi.
   - **6.4 Tema Dinamis Material You (4 Palet & Mode Terang/Gelap/Otomatis) + Bahasa:** Pratinjau langsung *Samudra RT 17, Zamrud Asri, Violet Senja, Koral Hangat* dan bahasa `ID / EN / JV`.
   - **6.5 Info Aplikasi & Pengunduh APK Dalam Aplikasi (`v1.17.9`):** Unduhan APK native dengan *progress bar* langsung di aplikasi, deteksi pembaruan pada versi yang sama, dan pemicu pemasang Android.
7. [**Panel Khusus Developer & 14 Hak Akses Granular**](#7-panel-khusus-developer--14-hak-akses-granular)
   - **7.1 Kelola User Login & 14 Centang Izin Granular (`custom_permissions`):** Manajemen akun penuh yang tersinkron langsung ke PostgreSQL RLS.
   - **7.2 Ubah Password User & Reset Data Periode Berjalan:** Pemulihan akses akun pengurus dan utilitas pembersihan periode pengujian.
8. [**Matriks Hak Akses & Arsitektur Sistem**](#8-matriks-hak-akses--arsitektur-sistem)

</details>

---

## 1. Tab 1 — Dashboard & Pusat Kendali

<p align="center"><img src="docs/branding/readme/section-01-dashboard.svg" alt="01 — Dashboard & Pusat Kendali" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/dash_desktop.jpg" width="680" alt="Desktop Navigation Rail & Dashboard Dark Mode Samudra RT 17" />
</p>
<p align="center">
  <img src="docs/screenshots/dash_1.jpg" width="165" alt="Dashboard KPI & Grafik 6 Bulan (Terang - Samudra)" />
  <img src="docs/screenshots/dash_2.jpg" width="165" alt="Kalender Kegiatan Warga & Ulang Tahun" />
  <img src="docs/screenshots/dash_3.jpg" width="165" alt="Kartu Ucapan Ulang Tahun 3 Tema" />
  <img src="docs/screenshots/dash_4.jpg" width="165" alt="Pusat Notifikasi Info Warga & Approval" />
  <img src="docs/screenshots/dash_5.jpg" width="165" alt="Siarkan Info Warga Real-Time WebSocket" />
</p>

Tab **Dashboard** adalah pusat kendali utama bagi pengurus dan warga untuk memantau ringkasan operasional RT 17 secara *real-time*:

- **1.1 Ringkasan KPI & Grafik Tren 6 Bulan (`dash_desktop.jpg`, `dash_1.jpg`):**
  - Responsif otomatis antara **Bottom Navigation Bar** di ponsel dan **Desktop Navigation Rail** di tablet/desktop lengkap dengan indikator **Live WS**.
  - Menampilkan 4 kartu KPI utama (**Total KK Aktif**, **Total Warga Aktif**, **Saldo Kas RT Approved**, **Tunggakan Iuran**) dan grafik batang kapsul 6 bulan terakhir yang menyesuaikan warna tema Material You aktif.
- **1.2 Kalender Kegiatan Warga & Jadwal Ronda (`dash_2.jpg`):**
  - Memisahkan **Agenda Resmi RT** (termasuk jadwal ronda malam terjadwal) dari **Ulang Tahun Warga Permanen**, dilengkapi tombol **`+ Kegiatan`** (`canEditCalendar`) dan sinkronisasi otomatis ke aplikasi Kalender Android.
- **1.3 Kartu Ucapan Ulang Tahun (`dash_3.jpg`):**
  - Menampilkan pemilih Kepala Keluarga, **6 template ucapan otomatis sesuai usia** (*Resmi, Hormat Sesepuh ≥55 Th, Santai, Lucu Malangan, Awet Muda, Islami*), **3 tema kartu visual** (*Biru RT 17, Navy Emas, Hijau Segar*), serta tombol **Unduh Gambar PNG** dan **Kirim Langsung ke WhatsApp Warga**. Hak sunting kartu dibatasi khusus **Developer, Pak RT, dan Wakil RT**.
- **1.4 Pusat Notifikasi & Siaran Info Warga Real-Time (`dash_4.jpg`, `dash_5.jpg`):**
  - Memisahkan tab **Info Warga** (*Info Ronda, Kerja Bakti, Pengumuman RT, Agenda Warga, Pembayaran*) dari tab **Approval Kas** agar informasi warga tidak tenggelam oleh antrean transaksi.
  - Tombol **Siarkan Info Baru** (`canBroadcastInfo`) khusus **Developer, Pak RT, dan Wakil RT** menyediakan 4 template otomatis siap sunting yang disiarkan seketika via WebSocket & Supabase Realtime ke semua HP aktif.

---

## 2. Asisten Cerdas — NawakAI (Panduan Khusus & Fitur Lengkap)

<p align="center"><img src="docs/branding/readme/section-02-nawakai.svg" alt="02 — NawakAI" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/nawak_1.jpg" width="170" alt="Beranda Cepat NawakAI & 6 Ekspresi" />
  <img src="docs/screenshots/nawak_2.jpg" width="170" alt="Perintah Langsung: Ringkasan Kas RT" />
  <img src="docs/screenshots/nawak_3.jpg" width="170" alt="Perintah Langsung: Cek Tunggakan & Rincian Iuran" />
  <img src="docs/screenshots/nawak_4.jpg" width="170" alt="Perintah Langsung: Data Janda RT 17" />
  <img src="docs/screenshots/nawak_5.jpg" width="170" alt="Perintah Langsung: Jadwal Ronda Malam" />
</p>
<p align="center">
  <img src="docs/screenshots/nawak_6.jpg" width="185" alt="Menu Lampiran + (Foto, Kamera, File, Google Drive)" />
  <img src="docs/screenshots/nawak_7.jpg" width="185" alt="Export Data Warga 4 Format & Filter Status" />
  <img src="docs/screenshots/nawak_8.jpg" width="185" alt="Mode Gelap OLED: Briefing Harian Cerdas RT 17" />
  <img src="docs/screenshots/nawak_9.jpg" width="185" alt="Mode Gelap OLED: Generator Draft Pengumuman WA" />
</p>

**NawakAI** adalah asisten AI interaktif RT 17 berikon **Wajik Biru** mengambang (*draggable*, posisi tersimpan di memori perangkat) dengan antarmuka **bergaya Gemini** yang beradaptasi penuh antara mode Terang dan Gelap OLED:

### Sub-Menu & Kemampuan Operasional NawakAI

| Sub-Fitur NawakAI | Contoh Perintah / Aksi Nyata | Fungsi & Kegunaan Utama |
| :--- | :--- | :--- |
| **2.1 Beranda Cepat & Tombol Aksi** (`nawak_1.jpg`) | Ketuk kartu *Ringkasan Kas*, *Cek Tunggakan*, *Data Janda*, *Export Warga*, atau chip *Briefing Hari Ini*, *Kartu Ultah*, *Pengumuman WA* | Jalan pintas 1 ketuk untuk memantau data RT terpenting tanpa mengetik dari awal, disertai tombol reset percakapan dan sakelar suara TTS (`🔊/🔇`). |
| **2.2 Analitik Kas & Tunggakan Real-Time** (`nawak_2.jpg`, `nawak_3.jpg`) | `"Ringkasan kas & pemasukan RT bulan ini"`, `"Siapa saja KK yang belum lunas bulan ini?"` | Menghitung otomatis Saldo Awal, Pemasukan/Pengeluaran Approved, Pending Approval, serta mengelompokkan KK status **Lunas**, **Sebagian** (lengkap dengan sisa kurang bayar), dan **Belum Bayar**. |
| **2.3 Direktori Khusus & Jadwal Ronda** (`nawak_4.jpg`, `nawak_5.jpg`) | `"Ada berapa janda di RT 17?"`, `"Jadwal ronda malam regu 1"` | Menyaring daftar KK Janda (*Wajib Rukem* vs *Bayar Penuh*), menampilkan daftar personel regu ronda + personel Kost tambahan lengkap beserta jam wajib jaga. |
| **2.4 Briefing Harian & Audit Data** (`nawak_8.jpg`) | `"Briefing hari ini"`, `"Audit kebersihan NIK & data warga"` | Merangkum kondisi kas, transaksi menunggu ACC, tingkat kepatuhan iuran, jadwal ronda terdekat, daftar ulang tahun hari ini, hingga deteksi data warga tanpa NIK 16 digit. |
| **2.5 Pembuat Draft Pengumuman WA & Surat** (`nawak_9.jpg`) | `"Buatkan draft pengumuman WA kerja bakti Minggu pagi"`, `"Buat surat pengantar domisili"` | Menyusun teks pengumuman WhatsApp terstruktur (*Acara, Kerja Bakti, Tahlil, Berita Duka/Lelayu, Iuran*) maupun draf surat pengantar RT 17 dengan memori revisi multi-turn. |
| **2.6 Pembaca Lampiran `+` & OCR Lokal** (`nawak_6.jpg`) | Lampirkan lewat *Foto, Kamera, File, Google Drive* | Membaca struk belanja/nota, gambar KTP/KK, PDF hingga 10 halaman (*Tesseract.js OCR*), Excel/CSV/ODS, dan Word `.docx` untuk diringkas, dicatat ke kas, atau diimpor anti-duplikat. |
| **2.7 Export Data Warga 4 Format & Filter** (`nawak_7.jpg`) | `"Export warga ke PDF/Excel"`, centang kolom & status | Memilih kolom spesifik (*No, Alamat, No. KK, NIK, Hubungan, Tgl Lahir, No. HP, Status*) dan filter 6 status warga (*Permanen, Kontrak, Kost, Janda, Pindah, Meninggal*) ke **PNG, Excel, Word `.docx`, dan PDF**. |
| **2.8 NLU 5 Lapis, Voice Input & Eksekusi Aksi** | Bahasa gaul/dialek Malangan (`"kas saiki"`, `"sopo drg byr"`), perintah suara | Koreksi typo *Damerau-Levenshtein (≤ 2)*, disambiguasi nama ganda, perekam suara *14-bar waveform* inline, 7 audio ElevenLabs *offline*, serta tombol aksi pelunasan FIFO & *batch approval* khusus pengurus berwenang. |

---

## 3. Tab 2 — Data Warga

<p align="center"><img src="docs/branding/readme/section-03-data-warga.svg" alt="03 — Data Warga" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/warga_1.jpg" width="165" alt="Direktori Data Warga Terurut KK (Palet Zamrud Asri)" />
  <img src="docs/screenshots/warga_2.jpg" width="165" alt="Filter Status Kependudukan & Agama" />
  <img src="docs/screenshots/warga_3.jpg" width="165" alt="Form Tambah Warga Baru (1 KK)" />
  <img src="docs/screenshots/warga_4.jpg" width="165" alt="Form Tambah Warga Lama (KK Terdaftar)" />
  <img src="docs/screenshots/warga_5.jpg" width="165" alt="Modal Tinjau & Edit Data Warga" />
  <img src="docs/screenshots/warga_6.jpg" width="165" alt="Filter Warga Berstatus Meninggal Dunia" />
</p>

*(Ditampilkan dalam palet **Zamrud Asri** — Tema Terang)*

- **3.1 Direktori Terurut Baku & Mode Sortir (`warga_1.jpg`):** Seluruh anggota dalam 1 KK tersusun konsisten mengikuti standar **`Kepala Keluarga → Istri/Suami → Anak → Menantu → Cucu → Orang Tua → Mertua → Famili Lain → Lainnya`** dari tanggal lahir tertua ke termuda (`sortKKMembers` & view database `v_residents_kk_ordered` berkeamanan `security_invoker = true`), dengan opsi beralih ke **Urut Abjad A–Z**.
- **3.2 Pencarian & Filter Multi-Kategori (`warga_2.jpg`, `warga_6.jpg`):** Pencarian nama, NIK, No. KK, alamat, dan nomor HP dipadukan dengan dropdown **Agama** dan **Status** (*Semua, Permanen, Kontrak, Kost, Tidak Aktif di RT 17, Pindah Domisili, Meninggal Dunia*).
- **3.3 Pendaftaran Warga Baru & Tambah Anggota KK (`warga_3.jpg`, `warga_4.jpg`):** Memisahkan alur pembuatan KK baru beserta anggotanya dari penambahan anggota baru pada KK yang sudah tercatat.
- **3.4 Tinjau, Sunting & Sensor NIK Otomatis (`warga_5.jpg`):** Pembaruan alamat otomatis tersinkron ke tabel `households`; tampilan nomor NIK otomatis disensor (`••••0004`) bagi akun yang tidak memegang izin `canUnmaskNik`.

---

## 4. Tab 3 — Data KK & Iuran Tahunan

<p align="center"><img src="docs/branding/readme/section-04-iuran.svg" alt="04 — Data KK & Iuran Tahunan" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/kk_1.jpg" width="170" alt="Daftar KK & Progres Iuran Tahunan (Palet Koral Hangat)" />
  <img src="docs/screenshots/kk_2.jpg" width="170" alt="Filter Cepat Menunggak & Piutang Lintas Tahun" />
  <img src="docs/screenshots/kk_3.jpg" width="170" alt="Detail KK & Susunan Anggota Baku" />
  <img src="docs/screenshots/kk_4.jpg" width="170" alt="Atur Tunggakan Manual Beda Tahun (2020+)" />
</p>
<p align="center">
  <img src="docs/screenshots/kk_5.jpg" width="190" alt="Modal Catat Pembayaran & Cicilan FIFO" />
  <img src="docs/screenshots/kk_6.jpg" width="190" alt="QRIS Layar Penuh DANA Kecerahan 100%" />
  <img src="docs/screenshots/kk_7.jpg" width="190" alt="Filter Kategori Khusus Janda (Wajib Rukem)" />
</p>

*(Ditampilkan dalam palet **Koral Hangat** — Tema Terang)*

- **4.1 Navigasi Periode Lintas Tahun & 4 Kartu Filter Cepat (`kk_1.jpg`, `kk_2.jpg`, `kk_7.jpg`):**
  - Menampilkan bar progres kepatuhan bayar, tombol pindah periode **`‹` / `›`** yang otomatis berganti tahun (`2026 ↔ 2027`), serta 4 filter cepat (**Wajib Penuh** `Rp 138.000/thn`, **Janda Rukem** `Rp 42.000/thn`, **Kost Bebas**, dan **Menunggak**).
  - Status kartu membedakan **`LUNAS <Tahun>`**, **`SEBAGIAN`**, dan **`BELUM BAYAR`** lengkap dengan lencana akumulasi tunggakan lintas tahun.
- **4.2 Detail KK, Pengingat WA & Tunggakan Manual Beda Tahun (`kk_3.jpg`, `kk_4.jpg`):**
  - Menampilkan susunan anggota keluarga terurut baku, tombol **Edit No. KK**, **Rincian Piutang per Tahun & Kategori**, serta tombol **Ingatkan WhatsApp** santun otomatis.
  - Petugas berizin `canManageManualArrears` dapat membuka **Atur Tunggakan Manual** untuk mencatat atau mengoreksi kewajiban historis tahun sebelumnya (`>= 2020`).
- **4.3 Pembayaran Cicilan FIFO & QRIS Layar Penuh (`kk_5.jpg`, `kk_6.jpg`):**
  - Menggunakan sistem **1 tagihan per tahun per kategori (`010_annual_dues_and_manual_arrears.sql`)**: pembayaran parsial/cicilan di bulan mana pun otomatis mengurangi saldo tahun berjalan atau tahun terlama lebih dulu (*FIFO*), mewajibkan lampiran foto bukti pembayaran, serta menyediakan **QRIS Layar Penuh DANA** yang menaikkan kecerahan layar HP ke 100% secara otomatis.

---

## 5. Tab 4 — Cash RT & Pelaporan Petugas

<p align="center"><img src="docs/branding/readme/section-05-cash-rt.svg" alt="05 — Cash RT & Pelaporan" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/cash_1.jpg" width="170" alt="Saldo Kas Approved & KPI (Palet Violet Senja)" />
  <img src="docs/screenshots/cash_2.jpg" width="170" alt="Grafik Donat Material You & Filter Riwayat" />
  <img src="docs/screenshots/cash_3.jpg" width="170" alt="Laporan Kas Bulanan & Per Petugas (PDF)" />
  <img src="docs/screenshots/cash_4.jpg" width="170" alt="Riwayat Transaksi Detail & Paginasi 10 Item" />
</p>
<p align="center">
  <img src="docs/screenshots/cash_5.jpg" width="190" alt="Detail Transaksi & Foto Bukti Nota" />
  <img src="docs/screenshots/cash_6.jpg" width="190" alt="Catat Pemasukan Kas (10 Kategori)" />
  <img src="docs/screenshots/cash_7.jpg" width="190" alt="Catat Pengeluaran Kas & Lampiran Nota" />
</p>

*(Ditampilkan dalam palet **Violet Senja** — Tema Terang)*

- **5.1 Kartu Saldo & Edit Saldo Awal (`cash_1.jpg`):** Memantau **Saldo Kas Saat Ini (Approved)**, **Pemasukan**, **Pengeluaran**, **Saldo Awal** (dengan tombol *Edit* khusus izin `canEditOpening`), dan **Tunggakan**.
- **5.2 Grafik Donat Material You (`cash_2.jpg`):** Menampilkan seluruh kategori pemasukan beserta persentasenya dengan *tooltip* luar agar angka total di tengah tetap bersih terbaca.
- **5.3 Laporan Kas Bulanan & Per Petugas PDF (`cash_3.jpg`):** Menyajikan perbandingan **Month-over-Month (MoM)**, rincian pemasukan/pengeluaran per kategori, rekap tugas **4 Bendahara RT** & pengurus (otomatis memilih cakupan sesuai akun login), serta ekspor **PDF siap cetak**.
- **5.4 Riwayat Transaksi, Catat Kas & Approval (`cash_4.jpg` – `cash_7.jpg`):** Pencarian teks anti-loncat scroll, filter status (**Semua, Pending, Approved, Rejected**), tipe, dan petugas berpaginasi 10 item; pencatatan **10 kategori pemasukan tambahan** atau pengeluaran; serta peninjauan foto nota dengan dialog konfirmasi *ACC / Tolak*.

---

## 6. Tab 5 — Lainnya, Tema Material You & Update In-App

<p align="center"><img src="docs/branding/readme/section-06-pengaturan.svg" alt="06 — Pengaturan & Pengalaman" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/lain_1.jpg" width="170" alt="Edit Profil Akun Pengguna" />
  <img src="docs/screenshots/lain_2.jpg" width="170" alt="Preview & Share Laporan Multi-PNG 1 Bulan" />
  <img src="docs/screenshots/lain_3.jpg" width="170" alt="Rekap Kas Tahunan, Import/Export Excel & Audit" />
  <img src="docs/screenshots/lain_8.jpg" width="170" alt="Kartu Info Aplikasi & Update Dalam Aplikasi" />
</p>
<p align="center">
  <img src="docs/screenshots/lain_4.jpg" width="190" alt="Tema Terang — Palet Samudra RT 17" />
  <img src="docs/screenshots/lain_5.jpg" width="190" alt="Tema Gelap — Palet Zamrud Asri" />
  <img src="docs/screenshots/lain_6.jpg" width="190" alt="Tema Gelap — Palet Violet Senja" />
  <img src="docs/screenshots/lain_7.jpg" width="190" alt="Tema Terang — Palet Koral Hangat" />
</p>

- **6.1 Profil Akun & Pengaturan Sandi (`lain_1.jpg`):** Pembaruan nama tampilan, nomor WhatsApp, jabatan, foto avatar, dan penggantian kata sandi mandiri.
- **6.2 Laporan Keuangan 1 Bulan & Rekap Kas Tahunan (`lain_2.jpg`, `lain_3.jpg`):** Preview dan ekspor laporan kas bulanan menjadi **Multi-PNG tajam (16 KK/halaman)** maupun **PDF A4 multi-halaman**, lengkap dengan daftar KK belum lunas, disertai Rekap Kas Tahunan 12 bulan yang menyorot **Bulan Aktif** di posisi teratas.
- **6.3 Import/Export Excel & Log Aktivitas (`lain_3.jpg`):** Unduh template Excel resmi, Export Global data warga terurut baku, Import massal `.xlsx/.csv` anti-duplikat, serta riwayat aktivitas audit berpaginasi.
- **6.4 Tema Material You: 4 Palet Warna & Mode Terang/Gelap (`lain_4.jpg` – `lain_7.jpg`):**
  - Mendukung 3 mode (**Terang**, **Gelap**, **Otomatis Sistem**) serta 4 palet warna (*Samudra RT 17*, *Zamrud Asri*, *Violet Senja*, *Koral Hangat*) + 3 pilihan bahasa (`ID / EN / JV`) dan pengaman dropdown anti-salah pencet saat *scroll*.
- **6.5 Info Aplikasi & Pengunduh APK Dalam Aplikasi (`lain_8.jpg`):**
  - Menekan **Unduh APK Terbaru** atau **Cek Update Aplikasi** mengunduh file `.apk` terbaru **langsung di dalam aplikasi** dengan *progress bar* persentase & ukuran MB hingga pemasangan otomatis (`PackageInstaller`) tanpa mengalihkan pengguna keluar ke browser, serta mendeteksi pembaruan build baru meski masih menggunakan nomor versi utama yang sama melalui perbandingan `Version Code`.

---

## 7. Panel Khusus Developer & 14 Hak Akses Granular

<p align="center"><img src="docs/branding/readme/section-07-developer.svg" alt="07 — Panel Developer" width="100%" /></p>

<p align="center">
  <img src="docs/screenshots/dev_1.jpg" width="170" alt="Panel Khusus Developer SUPERUSER" />
  <img src="docs/screenshots/dev_2.jpg" width="170" alt="Daftar Akun User Login & Status Izin" />
  <img src="docs/screenshots/dev_3.jpg" width="170" alt="Form Tambah Akun User Baru" />
  <img src="docs/screenshots/dev_4.jpg" width="170" alt="14 Centang Hak Akses Granular" />
  <img src="docs/screenshots/dev_5.jpg" width="170" alt="Modal Ubah Password User" />
  <img src="docs/screenshots/dev_6.jpg" width="170" alt="Reset Data Periode Berjalan" />
</p>

Khusus akun dengan peran **Developer Admin (`SUPERUSER`)**, tersedia **Panel Khusus Developer**:

- **7.1 Kelola User Login & 14 Centang Izin Granular (`dev_1.jpg` – `dev_4.jpg`):**
  - Pembuatan, penyuntingan, dan penghapusan akun aman lintas tabel (`developer_list_users`, `developer_create_user`, `developer_update_user`, `developer_delete_user`).
  - Pengaturan **14 centang izin per akun (`custom_permissions`)** yang langsung ditegakkan hingga level PostgreSQL RLS (`public.user_has_permission()`):
    1. Lihat Data Warga & KK (`canViewWarga`)
    2. Tambah Warga Baru (`canAddWarga`)
    3. Edit Data Warga & Alamat (`canEditWarga`)
    4. Hapus Data Warga (`canDeleteWarga`)
    5. Catat Pembayaran Iuran (`canPay`)
    6. Catat Transaksi Kas RT (`canCash`)
    7. Approval Kas / ACC & Tolak (`canApprove`)
    8. Edit Saldo Awal Kas (`canEditOpening`)
    9. Kelola Agenda Resmi RT (`canEditCalendar`)
    10. Siarkan Info Warga Real-Time (`canBroadcastInfo`)
    11. Edit Kartu Ucapan Ulang Tahun (`canEditBirthdayCard`)
    12. Atur Tunggakan Manual Beda Tahun (`canManageManualArrears`)
    13. Unduh Laporan PDF / PNG / Excel (`canExportReports`)
    14. Lihat NIK Penuh Tanpa Sensor (`canUnmaskNik`)
- **7.2 Ubah Password User & Reset Periode (`dev_5.jpg`, `dev_6.jpg`):** Fitur pemulihan sandi darurat akun lain dan reset data transaksi periode berjalan untuk keperluan uji coba sistem.

---

## 8. Matriks Hak Akses & Arsitektur Sistem

<p align="center"><img src="docs/branding/readme/section-08-arsitektur.svg" alt="08 — Arsitektur & Keamanan" width="100%" /></p>

| Role Database | Cakupan Akun | Warga (Lihat/Tambah/Edit/Hapus) | Bayar Iuran & Kas RT | Approval Kas | Tunggakan Manual | Siaran Info & Edit Ultah | Agenda & Saldo Awal | Unduh Laporan | Lihat NIK Penuh | Panel Developer |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **Developer Admin** | Akun developer berwenang | Penuh | Auto-Approved | Ya | Ya | Ya | Penuh | Ya | Ya | Ya |
| **Pak RT** | Akun Ketua RT | Penuh | Auto-Approved | Ya | Ya | Ya | Penuh | Ya | Ya | Tidak |
| **Wakil RT** | Akun Wakil RT | Lihat, Tambah, Hapus | Tidak | Ya | Ya | Ya | Agenda saja | Ya | Tidak | Tidak |
| **Bendahara RT** | Akun petugas bendahara | Lihat saja | Pending Approval | Tidak | Ya | Tidak | Tidak | Ya | Tidak | Tidak |
| **Sekretaris RT** | Akun sekretaris | Lihat & Tambah | Tidak | Tidak | Tidak | Tidak | Tidak | Ya | Ya | Tidak |

*(Seluruh izin bawaan di atas dapat dikustomisasi per akun oleh **Developer Admin** melalui **14 centang `custom_permissions`** di menu **Kelola User Login**).*

### Arsitektur Teknis
1. **Autentikasi, RLS & Migrasi Terstruktur (`supabase/005`–`015`):** Login Supabase Auth + proteksi *Row Level Security (RLS)* melalui `user_has_permission()`, view berkeamanan `security_invoker = true` (`v_residents_kk_ordered`), konsolidasi tagihan tahunan (`ensure_period_dues`, `upsert_manual_household_due`), serta hardening `FOR UPDATE`, validasi duplikasi batch, dan hak `EXECUTE` RPC (`015`).
2. **Backend Express & WebSocket (`server.ts` + Supabase Realtime):** Kanal WebSocket `/ws` dan endpoint `/api/notifications/*` + saluran `wk_realtime_dashboard_v1` untuk siaran info lingkungan serta sinyal pembaruan APK ke perangkat aktif.
3. **WebView Origin Bridge & Updater APK Native (`MainActivity.kt` & `UpdateCheckReceiver.kt`):** Penyajian aset terisolasi melalui `WebViewAssetLoader` (`https://appassets.androidplatform.net`) dengan jembatan pesan terketik `WKNative` (`WebMessageCompat`), pengunduhan APK `HttpURLConnection` + pelaporan progres *real-time* + instalasi via `FileProvider` & `REQUEST_INSTALL_PACKAGES`, serta bundel dependensi vendor lokal terverifikasi SHA-256.
4. **Asisten AI Hibrida & Offline Assets:** Supabase Edge Function `nawak-ai` + *silent fallback* NLU 5 lapis lokal + OCR & pembaca dokumen lokal (`Tesseract.js`, `PDF.js`, `Mammoth.js`, `SheetJS`, `jsPDF`) + 7 audio ElevenLabs MP3 *offline*.
5. **Build, Pengujian & Rilis APK Otomatis:** GitHub Actions (`.github/workflows/android-feature-validation.yml`, `android-webview-vendor.yml`, dan `build-apk.yml`) memvalidasi unit test, uji instrumentasi emulator Android, integritas aset vendor, serta membangun APK Android (`versionCode = 39`, `versionName = "1.17.9"`) untuk dipublikasikan ke **GitHub Releases**.

---

## Riwayat Perubahan
Lihat rincian lengkap pembaruan fitur, antarmuka, skema SQL, dan perbaikan bug pada [CHANGELOG.md](CHANGELOG.md).


---

## Lisensi & Hak Penggunaan

WargaKITA-17 berstatus **Proprietary / All Rights Reserved**. Source code, desain, dokumentasi, branding, dan materi orisinal yang dimiliki pemegang hak cipta tidak diberikan sebagai lisensi open-source. Penggunaan ulang, modifikasi, distribusi, atau pembuatan karya turunan memerlukan izin tertulis terlebih dahulu.

Pemberitahuan ini **tidak mencakup** materi pihak ketiga yang tunduk pada lisensi masing-masing maupun data pribadi, data warga, dan informasi rahasia. Data pribadi bukan aset berlisensi dan tidak boleh diekstrak, dipublikasikan, atau digunakan ulang tanpa dasar hukum dan otorisasi yang sesuai.

Baca [LICENSE](LICENSE) untuk ketentuan lengkap.
