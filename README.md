# Freecam Remote Controller (v0.1, BELUM pernah di-build atau diuji)

## Menjalankan
1. Server: deploy folder `server` ke hosting Node yang menyediakan HTTPS/WSS (`npm install && npm start`).
2. Untuk jaringan berbeda, pasang coturn (`use-auth-secret`), lalu isi env `TURN_URL` (mis. `turns:domain:5349`) dan `TURN_SECRET`.
3. APK: unggah isi folder ini ke repo GitHub, ambil artefak `apk` di tab Actions. Atau buka `android/` di Android Studio.

## Memakai
1. HP 2: aktifkan layanan kontrol (Android 13+: Info aplikasi > menu > Izinkan setelan terbatas).
2. HP 2: isi alamat wss, Buat sesi, pilih bagikan **seluruh layar**.
3. HP 1: pindai QR. HP 2: ketuk Izinkan.
4. Buka game, ketuk `⚙ peta`, geser tiap label ke tombol Freecam game, ketuk `⚙ peta` lagi. Kontrol nonaktif selama peta terbuka.

## Batasan
- Kontrol hanya berupa sentuhan. Game harus punya Freecam dengan kontrol layar sentuh; Freecam bawaan yang butuh keyboard tidak bisa dikendalikan.
- Menyentuh layar HP 2 dapat memutus gesture yang sedang berjalan.
- Penuhi aturan Roblox dan game yang dipakai.

## Belum tersedia
- UI Jetpack Compose, CameraX, dan SensorManager (controller memakai HTML Anda di WebView; QR memakai ZXing; gyro memakai sensor web).
- Invert, slider deadzone, kalibrasi, stabilisasi, akselerasi, rotation speed, pilihan kualitas video.
- Tombol shutter tidak berfungsi. CENTER hanya membuang gerakan tertunda, tidak memutar kamera game ke tengah.
- Pan/tilt/dolly memakai touchpad, joystick, dan tombol sesuai desain HTML, bukan tombol terpisah.
- Statistik hanya tampil di HP 1. Jika signaling putus, sesi berakhir dan perlu QR baru.
