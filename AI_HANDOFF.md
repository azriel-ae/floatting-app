# AI HANDOFF — Lanjutkan dan Selesaikan DualNet

Dokumen ini adalah instruksi kerja untuk AI/coding assistant berikutnya. Baca seluruh dokumen ini dan periksa seluruh source code sebelum mengubah project.

## 1. Tujuan akhir project

Selesaikan aplikasi Android bernama **DualNet** sampai dapat dibangun menjadi APK dan diuji pada perangkat Android nyata, terutama OPPO Android 10.

DualNet memiliki dua subsistem yang harus tetap terpisah:

1. **Floating Browser**
   - Browser utama menggunakan Wi-Fi.
   - Floating Browser berjalan pada proses Android terpisah (`:floating`) dan mencoba menggunakan Mobile Data.
   - Floating Browser dapat tampil di atas aplikasi lain melalui overlay.
   - Jangan sampai perubahan sistem chat mengubah network binding Floating Browser.
   - Uji perilaku WebView pada perangkat nyata; process binding belum tentu menjamin renderer WebView memakai jaringan yang sama pada semua OEM.

2. **Local Chat Zero-Server P2P**
   - HP ke HP, tanpa HP khusus host permanen.
   - Tidak menggunakan Firebase, Supabase, VPS, backend cloud, database cloud, signaling server, STUN, ataupun TURN.
   - Tidak memerlukan router untuk koneksi jarak dekat; gunakan Wi-Fi Direct.
   - Untuk jarak jauh, upayakan koneksi IP langsung antardevice jika jaringan memungkinkan.
   - Tidak boleh mengklaim jarak jauh pasti berhasil. CGNAT, NAT, firewall, carrier policy, dan tidak tersedianya alamat publik yang dapat dijangkau dapat membuat koneksi langsung mustahil tanpa perantara. Karena pengguna memilih zero-server, jangan diam-diam menambahkan relay/server. Jelaskan batasannya di UI dan dokumentasi.

## 2. Keputusan arsitektur yang sudah ditetapkan pengguna

Keputusan ini tidak boleh diubah tanpa persetujuan pengguna:

- Semua HP setara sebagai peer; tidak ada host aplikasi permanen.
- Mode dekat: Wi-Fi Direct.
- Mode jauh: direct IP connection best-effort, tanpa server perantara.
- Pairing awal boleh melalui QR code yang ditukar langsung antar-pengguna atau media lain di luar aplikasi.
- Setelah pairing, simpan identitas peer secara lokal dan coba reconnect otomatis saat koneksi langsung memungkinkan.
- Akun menggunakan username dan password saja; tidak memerlukan email.
- Tidak ada akun global atau pencarian username global karena tidak ada direktori/server pusat. Username hanya unik secara lokal pada perangkat kecuali ada mekanisme pertukaran identitas antarpeer.
- Pesan dan akun disimpan lokal di perangkat. Tidak ada sinkronisasi cloud.
- Pengguna ingin chat real-time.
- Pengguna ingin UI dark mode, rapi/profesional, warna terkendali, minim shadow dan aksen yang tidak perlu.
- Jangan gunakan emoji di UI maupun dokumentasi antarmuka.
- Pengguna mengembangkan dari VS Code dan mengandalkan GitHub Actions untuk build APK; jangan mensyaratkan Android Studio.
- Target perangkat awal: Android 10, termasuk OPPO.

## 3. Kondisi source saat ini — penting

ZIP ini adalah **prototype/fondasi**, bukan aplikasi final. Jangan menyatakan fitur telah selesai sebelum benar-benar diimplementasikan dan diuji.

File yang sudah ada:
- `app/src/main/java/com/example/dualnet/p2p/WifiDirectManager.kt`
  - Fondasi discovery dan koneksi Wi-Fi Direct.
  - Periksa ulang permission Android 10, runtime permission, receiver lifecycle, dan error handling.
- `app/src/main/java/com/example/dualnet/p2p/DirectSocketTransport.kt`
  - Fondasi socket TCP dan JSON newline framing.
  - Saat ini transport ini **belum terenkripsi dan belum terautentikasi**. Jangan gunakan untuk pesan privat sebelum keamanan ditambahkan.
- `app/src/main/java/com/example/dualnet/p2p/PairingInvite.kt`
  - Model payload undangan pairing. Belum membuat QR, belum scan QR, dan belum membangun protokol pairing aman.
- `app/src/main/java/com/example/dualnet/chat/LocalAccountStore.kt`
  - Penyimpanan akun lokal. Audit algoritma hashing, schema, migrasi, dan pengelolaan secret.
- `app/src/main/java/com/example/dualnet/chat/LocalPeerManager.kt`
  - Eksperimen peer lokal/NSD terdahulu. Tentukan apakah masih diperlukan atau hapus setelah migrasi dengan hati-hati.
- `app/src/main/java/com/example/dualnet/floating/FloatingBrowserService.kt`
  - Prototype Floating Browser. Audit foreground service, notification, overlay permission, hide/show/reopen, lifecycle, dan network binding.
- `.github/workflows/android.yml`
  - Workflow build awal. Jalankan dan perbaiki berdasarkan log nyata.

## 4. Pekerjaan wajib sampai selesai

Kerjakan secara bertahap, jangan berhenti hanya setelah menambah class kosong atau dokumentasi.

### Tahap A — Audit dan build dasar
1. Baca seluruh source, Gradle files, manifest, dan workflow.
2. Perbaiki error compile dan dependency yang tidak kompatibel.
3. Pastikan package name, minSdk, targetSdk, compileSdk, AGP, Kotlin, Gradle, dan JDK konsisten.
4. Tambahkan Gradle Wrapper yang valid bila belum tersedia; workflow harus memakai wrapper project.
5. Jalankan build debug di GitHub Actions dan perbaiki semua error sampai workflow sukses. Jangan mengklaim sukses tanpa hasil run yang sukses.
6. Pastikan APK artifact dapat diunduh.

### Tahap B — Chat UI dan akun
1. Buat UI dark mode yang konsisten: layar login/register, halaman chat, daftar peer/teman, percakapan, detail koneksi, dan pengaturan.
2. Username + password saja. Password tidak boleh disimpan plaintext.
3. Gunakan algoritma password hashing modern yang tersedia dan terpelihara; gunakan salt unik per akun. Pertimbangkan PBKDF2-HMAC-SHA256 dengan parameter kuat jika dependency Argon2 yang tepercaya tidak praktis.
4. Buat identitas perangkat berbasis kunci kriptografi yang disimpan aman melalui Android Keystore.
5. Jangan menganggap username sebagai identitas global.
6. Pesan lokal harus mempunyai ID unik, timestamp, status pending/sent/delivered/read jika status itu benar-benar dapat diketahui.
7. Buat migrasi database lokal dan penanganan kerusakan/upgrade schema.

### Tahap C — Koneksi dekat Wi-Fi Direct
1. Lengkapi flow izin Android 10 dan versi Android lebih baru.
2. Implementasikan discovery, daftar peer, connect, disconnect, status koneksi, dan reconnect yang aman.
3. Tangani Group Owner sebagai detail transport Wi-Fi Direct saja. Jangan mengubahnya menjadi host permanen DualNet.
4. Setelah group terbentuk, ambil alamat interface/group owner yang benar dan bangun transport dua arah. Kedua peer harus dapat mengirim dan menerima.
5. Buat protokol framing yang tahan pesan terpotong/tergabung, batas ukuran, timeout, dan reconnect.
6. Uji minimal dua perangkat fisik pada Wi-Fi Direct tanpa internet.

### Tahap D — Pairing QR dan direct connection jarak jauh
1. Implementasikan QR generator dan QR scanner yang terpelihara, dengan izin kamera dan fallback input manual.
2. Payload pairing harus memiliki versi, identitas publik peer, alamat/endpoint kandidat, masa berlaku, nonce, dan bukti kepemilikan private key.
3. Jangan memasukkan password pengguna ke QR.
4. QR hanya out-of-band exchange; jangan mengklaim QR mengatasi NAT.
5. Implementasikan direct IP best-effort, misalnya IPv6 global yang reachable atau IPv4 publik/port forwarding yang memang tersedia. Jangan menganggap alamat IP privat HP dapat dijangkau dari internet.
6. Buat halaman diagnostik yang menjelaskan mengapa direct connection gagal tanpa mengarang penyebab.
7. Tanpa STUN/TURN/signaling/relay, beberapa kombinasi operator seluler dan Wi-Fi memang tidak dapat terhubung. Tampilkan keterbatasan ini dengan jelas.
8. Jangan melakukan port scanning atau mencoba mengakses perangkat lain tanpa persetujuan pengguna.

### Tahap E — Keamanan
1. Hapus penggunaan plain TCP untuk pesan produksi.
2. Tambahkan mutual peer authentication dan key exchange yang teruji; gunakan library kriptografi yang tepercaya, jangan merancang algoritma sendiri.
3. Gunakan end-to-end authenticated encryption, nonce unik, proteksi replay, dan verifikasi identitas peer/fingerprint.
4. Tampilkan konfirmasi fingerprint saat pairing pertama dan simpan kepercayaan peer setelah pengguna menyetujui.
5. Lindungi local database dan private keys. Jangan log password, token, atau isi pesan.
6. Tambahkan rate limit, validasi payload, batas ukuran, serta error handling.
7. Jelaskan dengan jujur model ancaman dan keterbatasan.

### Tahap F — Riwayat, retry, dan lifecycle
1. Simpan pesan lokal.
2. Pesan yang belum terkirim masuk antrean lokal dan dicoba ulang saat peer kembali reachable.
3. Jangan menjanjikan pengiriman saat penerima offline jika tidak ada peer/relay yang selalu online.
4. Tangani aplikasi di background, Doze, battery optimization, service lifecycle, perubahan jaringan, dan force-stop.
5. Implementasikan status online hanya untuk koneksi yang benar-benar terdeteksi; jangan membuat status palsu.
6. Pastikan setiap peer dapat mengirim pesan tanpa ketergantungan pada satu perangkat host.

### Tahap G — Floating Browser
1. Pertahankan proses terpisah dan network binding yang sudah dirancang.
2. Floating bubble dapat digeser, dibuka, disembunyikan sepenuhnya, lalu dipulihkan melalui notification atau app icon.
3. Jangan membuat overlay transparan yang menangkap sentuhan saat bubble disembunyikan.
4. Minta overlay permission dengan penjelasan yang jelas.
5. Uji Mobile Data saat Wi-Fi aktif pada perangkat target. Jika Android/OEM tidak mengizinkan cellular request, tampilkan status yang jujur.
6. Jangan mengklaim berhasil hanya dari compile test.

### Tahap H — Pengujian dan dokumentasi
1. Buat unit tests untuk parser, pairing payload, message IDs, penyimpanan, dan state machine.
2. Buat checklist pengujian manual dua perangkat.
3. Uji minimal:
   - dua HP Android 10 melalui Wi-Fi Direct tanpa internet;
   - pesan dua arah real-time;
   - reconnect setelah putus;
   - aplikasi ditutup/dibuka kembali;
   - Floating Browser dan browser utama pada jalur jaringan yang dimaksud;
   - build GitHub Actions.
4. Catat perangkat, versi OS, kondisi jaringan, hasil, dan keterbatasan.
5. Perbarui README dan dokumentasi sesuai implementasi aktual.
6. Jangan menghapus fitur yang sudah bekerja tanpa alasan dan tanpa mencatat perubahan.

## 5. Definisi selesai (Definition of Done)

Project hanya boleh disebut selesai jika:
- GitHub Actions build berhasil dan artifact APK tersedia.
- Tidak ada dependency ke Firebase/Supabase/backend cloud/VPS/signaling/STUN/TURN/relay.
- UI akun dan chat dapat digunakan.
- Dua HP fisik dapat pairing dan bertukar pesan dua arah melalui Wi-Fi Direct tanpa internet.
- Pesan tersimpan lokal dan antrean retry bekerja sesuai batasan.
- Koneksi jarak jauh diuji pada jaringan yang memang mendukung inbound direct connectivity; hasil dan batasannya didokumentasikan.
- Keamanan pesan dan identitas peer sudah diimplementasikan; plain TCP tidak dipakai untuk pesan privat.
- Floating Browser diuji terpisah pada perangkat target.
- README menyebutkan fitur yang sudah selesai, yang belum selesai, dan keterbatasan sebenarnya.

## 6. Aturan kerja untuk AI berikutnya

### Milestone tercatat — Tahap A fondasi build

- Gradle Wrapper 8.9 telah ditambahkan (`gradlew`, `gradle/wrapper/*`).
- Workflow GitHub Actions kini memanggil `./gradlew --no-daemon --stacktrace clean assembleDebug` dan memverifikasi wrapper dengan `./gradlew --version`.
- `./gradlew --no-daemon --stacktrace clean assembleDebug` telah dijalankan; wrapper berhasil, tetapi build terhenti sebelum kompilasi karena sandbox ini tidak memiliki Android SDK (`SDK location not found`). Jangan mengklaim APK lokal atau GitHub Actions sukses sebelum ada hasil run yang nyata.
- Source masih prototype sesuai bagian kondisi source saat ini. Jangan menyatakan chat, keamanan, pairing, reconnect, atau pengujian perangkat fisik telah selesai.

### Perbaikan CI berikutnya

- GitHub Actions run `46653685380` berhasil melewati setup Android SDK, instalasi paket, dan verifikasi toolchain setelah workflow dipindahkan ke `android-actions/setup-android@v4` dengan instalasi paket eksplisit.
- Run tersebut menemukan error Kotlin nyata di `DirectSocketTransport.read`: ekspresi `Result` bocor sebagai return type karena penggunaan expression body. Fungsi telah diubah menjadi block body eksplisit dengan `fold`, lalu harus divalidasi ulang melalui Actions.

### Milestone UI dan isolasi browser

- Main Browser kini memakai tema gelap DualNet, status koneksi yang lebih jelas, kontrol URL dan tombol aksi dengan styling konsisten.
- Floating Browser kini memakai overlay gelap yang dapat digeser, kontrol teks yang jelas, custom launcher icon, dan icon notification sendiri.
- WebView Main dan Floating memakai data-directory suffix eksplisit `main` dan `floating` serta tetap berada di proses Android yang berbeda. Ini memisahkan cookie, local storage, cache, dan data browsing lokal.
- Isolasi profil bukan jaminan anti-deteksi website. User-agent tidak dipalsukan dan website tetap dapat melakukan fingerprinting biasa atau melihat karakteristik jaringan.

### Milestone Tahap B — akun lokal dan chat shell

- `LocalAccountStore` kini memakai schema version 3 dengan migrasi eksplisit, hashing PBKDF2-HMAC-SHA256 210.000 iterasi, validasi input, CRUD riwayat pesan, status delivery, dan metadata retry.
- `DeviceIdentityStore` membuat kunci EC P-256 di Android Keystore dan menyediakan public-key fingerprint serta signature tanpa mengekspor private key.
- `ChatActivity` kini terhubung dari MainActivity dan menyediakan register/login lokal, fingerprint perangkat, serta penyimpanan/penampilan riwayat lokal.
- Chat jaringan belum dinyatakan selesai: transport yang ada masih belum terautentikasi/terenkripsi dan belum boleh dipakai untuk pesan privat sampai tahap keamanan berikutnya selesai.
- `DirectSocketTransport` kini memakai bounded newline framing, validasi ukuran sebelum kirim, dan connect timeout. Ini mengurangi risiko input/connection abuse, tetapi tidak menggantikan mutual authentication atau encryption.
- `PairingInvite` kini mendukung versi 2 yang memuat public key, nonce, fingerprint-based device ID, dan signature proof-of-ownership. Parser memverifikasi signature untuk v2; invite v1 tetap hanya legacy/out-of-band dan tidak boleh menjadi dasar trust otomatis.
- `LocalAccountStore` kini memiliki tabel `trusted_peers`; `PairingActivity` menyediakan input manual, menampilkan fingerprint, menolak invite legacy, dan menyimpan peer hanya setelah approval pengguna. QR generator/scanner dan authenticated message session masih belum selesai.

- Mulai dengan audit seluruh project dan laporkan temuan teknis singkat.
- Setelah itu langsung implementasikan, jangan hanya memberikan saran atau pseudocode.
- Pertahankan pilihan zero-server pengguna. Jangan mengganti dengan arsitektur server/client atau layanan cloud.
- Jika ada kebutuhan yang secara teknis mustahil tanpa server/perantara, jelaskan secara eksplisit dan berikan opsi yang tetap menghormati keputusan pengguna.
- Jangan membuat klaim build/test berhasil sebelum benar-benar menjalankannya.
- Jangan menghapus file atau fitur lama tanpa memahami dependensinya.
- Hindari placeholder, TODO kosong, tombol yang tidak berfungsi, dan class yang tidak terintegrasi.
- Setelah setiap tahap, jalankan build/test yang relevan dan perbaiki error sebelum melanjutkan.
- Prioritaskan kompatibilitas Android 10 dan workflow GitHub Actions dari VS Code.
- Berikan hasil akhir berupa source ZIP lengkap, ringkasan perubahan, status build, dan langkah uji dua HP.

**Instruksi utama:** lanjutkan project ini sampai DualNet benar-benar sesuai kebutuhan pengguna sejauh yang secara teknis mungkin. Jangan berhenti pada prototype fondasi yang ada sekarang.
