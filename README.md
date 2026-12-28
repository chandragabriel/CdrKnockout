# CdrKnockout

CdrKnockout adalah sistem knockout/revive modular untuk Paper yang dibuat oleh **CADERA / MENKIESTES**.

Versi saat ini: **v1.2.0-RC3 — Vanilla HUD**

Target utama: **Paper 1.21.11 + Java 21**, dengan dukungan Java Edition dan Bedrock melalui Geyser/Floodgate.

## Core flow

```text
lethal damage
  -> KNOCKED
  -> fixed prone pose
  -> revive / self-revive
     atau
  -> bleedout / fatal downed damage / giveup / execution
  -> REAL DEATH
  -> PlayerDeathEvent normal
  -> AxGraves
```

Selama player masih `KNOCKED`, inventory/EXP tidak dipindahkan oleh CdrKnockout dan death event asli belum terjadi.

## Fitur utama

- Lethal-damage interception dan state KNOCKED.
- Fixed prone/crawl-style pose + movement lock.
- Passive proximity revive tanpa klik.
- Requirement engine: item, XP, Vault, AuraSkills, permission; mode ALL/ANY.
- Bleedout, heartbeat, warning, environmental downed damage, `/giveup`.
- Execution system tanpa klik.
- Persistent KO recovery setelah relog/restart.
- AxGraves compatibility dengan no-grave-on-KO + duplicate-grave guard.
- Java/Bedrock client detection dan pose fallback.
- Public API + custom Bukkit events.
- PlaceholderAPI expansion.
- Self-revive, medic role, PDC Medical Kit, distress signal, persistent statistics.
- Mandatory runtime license integrity guard.

## v1.0.2 — Fixed Prone Pose

Versi sebelumnya hanya memakai `Player#setSwimming(true)` untuk mencoba membuat player terlihat tiarap. Pada player yang berada di darat, swimming state tersebut tidak selalu memaksa client menampilkan body pose SWIMMING sehingga korban KO dapat tetap terlihat berdiri.

v1.0.2 memakai native Paper 1.21.11 `Entity#setPose(Pose, boolean)` dengan fixed pose:

```text
KNOCKED + SWIMMING mode
        -> Pose.SWIMMING (fixed)
        -> player terlihat crawl / prone di darat
        -> pose terus dipertahankan selama KO
        -> revive/death/quit
        -> fixed pose dilepas
        -> swimming/sneaking state sebelum KO dipulihkan
```

Pose ini tidak memakai ArmorStand, passenger, mount, atau fake carrier entity. Karena itu pose engine tetap terpisah dari sistem interaksi revive/execution.

Default Java dan Bedrock tetap memakai `SWIMMING`. Jika Geyser build tertentu tidak merender pose tersebut dengan benar, `compatibility.client.pose.bedrock-mode` dapat diganti ke `CROUCH` sebagai fallback.

## Production hardening

v1.0.x memiliki lapisan hardening untuk penggunaan live:

- `knockouts.yml` dan `statistics.yml` ditulis menggunakan temporary file + atomic replace bila filesystem mendukungnya.
- Runtime reload persistence/statistics diperkeras supaya enable/disable tidak meninggalkan state memory yang salah.
- Command recovery milik CdrKnockout tetap dapat dipakai saat KNOCKED walau server masih memakai config lama.
- Namespaced command seperti `/cdrknockout:selfrevive` dinormalisasi saat command restriction aktif.
- Startup/reload production diagnostics.
- `/cdrko doctor` untuk mengecek Java, Minecraft version, data-folder write access, config enum penting, optional dependency, crossplay hook, PlaceholderAPI, AxGraves, persistence, dan statistics.
- CI memakai `mvn clean verify` dan memvalidasi isi/version JAR sebelum artifact di-upload.

Dokumentasi acceptance test: `docs/PRODUCTION-STABLE.md`.

## Runtime License Integrity — v1.0.1+

Pada startup valid pertama, CdrKnockout otomatis membuat:

```text
plugins/CdrKnockout/LICENSE.txt
```

Isi file tersebut adalah **MENKIESTES SOFTWARE LICENSE v1.0** yang dibundel di dalam JAR. Plugin juga membuat installation marker internal di folder `plugins/` untuk membedakan instalasi yang sudah pernah diinisialisasi.

`LICENSE.txt` bersifat wajib. Jika file dihapus atau isinya dimodifikasi:

- saat startup: plugin gagal enable dengan `LICENSE INTEGRITY FAILURE`;
- saat server sedang berjalan: integrity monitor mendeteksi perubahan lalu menonaktifkan CdrKnockout.

Interval pengecekan runtime default 100 ticks dan dapat diubah melalui `production.license-integrity-check-ticks`. Kewajiban license-nya sendiri tidak dapat dimatikan lewat config.

Sistem ini adalah local integrity/tamper guard, bukan online activation/DRM server.

## Vertical Revive HUD (v1.0.5)

Two-line REVIVE + 20-segment progress art at the actionbar position. Custom HUD is Java-only as of v1.0.6; Bedrock uses the ordinary actionbar. Install the Java pack before enabling its flag. See [installation and acceptance tests](docs/REVIVE-HUD.md).

## Carry & Looting (v1.0.7)

Right-click a knocked player with an empty main hand to carry; sneak to release. Sneak + right-click with an empty main hand to search inventory (3 seconds by default). Left-click a slot in the search GUI to take as much of that stack as fits; no deposits, shift-click, cursor transfers or item drops. A victim can have only one active interaction. Bleedout continues. Both features are enabled by default and can be independently disabled or permission-gated. See [carry and looting](docs/CARRY-LOOTING.md) before production deployment.

## Automatic config sync (v1.0.6)

Startup and `/cdrko reload` add missing keys to config.yml and messages.yml without overwriting existing settings, lists, or translations. The reserved config-version advances to 2. Changed existing files are backed up under `config-backups/` before writes; malformed YAML, future schema versions and conflicting section types fail closed. An unchanged config is not rewritten. See [config sync](docs/CONFIG-SYNC.md).

## Clean Revive UI (v1.0.4)

- Automatic knockout, bleedout, recovery, revive, self-revive, and execution lifecycle chat is disabled by default.
- Revive and self-revive actionbars show only `REVIVE` and the green/gray progress bar. The old custom templates are available by setting `revive.display.actionbar.simple: false`.
- The bleedout countdown remains visible while waiting; active channel progress takes priority.
- To opt back into lifecycle chat, set `knockout.display.chat-enabled: true` (and `knockout.bleedout.warnings.chat-enabled: true` for bleedout warnings).
- Command replies, requirement errors, distress messages, actual death announcements, titles and sounds retain their existing behavior. Existing config files are not overwritten.

## Default revive

```text
<= 1 block
+ sneak
+ GOLDEN_APPLE di main hand
+ tahan 8 detik
```

Tidak membutuhkan klik kiri/kanan.

## Default execution

```text
Target KNOCKED
+ executor <= 1 block
+ sneak
+ sword di main hand
+ tahan 3 detik
```

## Gameplay expansion

Self revive default memakai `ENCHANTED_GOLDEN_APPLE`, channel 10 detik dan cooldown 120 detik. Medic menggunakan permission `cdrknockout.medic` dan Medical Kit bertanda PDC. Distress tersedia lewat `/distress`, statistik lewat `/kostats [player]`.

## Commands

```text
/cdrko reload
/cdrko knockout <player>
/cdrko revive <player>
/cdrko kill <player>
/cdrko status <player>
/cdrko compat
/cdrko platform <player>
/cdrko doctor
/giveup
/selfrevive
/distress
/kostats [player]
/medkit <player> [amount]
```

`/cdrko doctor` direkomendasikan dijalankan setelah upgrade config/plugin atau perubahan dependency.

## Optional integrations

- Vault + economy provider
- AuraSkills
- AxGraves
- PlaceholderAPI
- Geyser
- Floodgate

Semua hook dibuat optional; kegagalan hook tidak boleh mematikan core knockout.

## Public API & Events

API tersedia melalui Bukkit `ServicesManager` atau `CdrKnockoutProvider`.

Events:

```text
CdrKnockoutEvent
CdrRevivedEvent
CdrKnockoutDeathEvent
```

## Build

```bash
mvn clean verify
```

Output:

```text
target/CdrKnockout-1.1.0-RC4.jar
```

## Deployment note

Saat upgrade dari v1.0.1, cukup ganti JAR. `LICENSE.txt`, marker lisensi, config, statistics, dan persisted knockout data tetap dipertahankan. Untuk pengujian pose, gunakan `/cdrko knockout <player>` lalu lihat player tersebut dari client lain agar visual third-person benar-benar terverifikasi.

## Carry System

Milestone v0.5.0 Carry System sengaja di-skip agar pose KO tidak bergantung pada passenger/ArmorStand mechanics.

## License

CdrKnockout menggunakan **MENKIESTES SOFTWARE LICENSE v1.0**. Implementasi dibuat sebagai kode baru/clean-room.

## RC1 security qualification

See [security hardening](docs/SECURITY-RC1.md). RC1 is a test candidate, not production-certified. Default region policy blocks carry and looting inside named WorldGuard regions or GriefPrevention claims. Custom PDC items are protected by default.

## RC2 performance and recovery

See [recovery procedure and limitations](docs/RECOVERY-RC2.md). Unresolved loot journals block looting across restarts; no automatic replay. Passive channel scans are limited to active KO targets and nearby players. RC2 remains a release candidate.

## RC3 qualification

CI verifies regression and injected transaction failure cases, with test evidence artifacts. Live Paper/third-party/crash/load tests remain a separate release gate; [qualification checklist](docs/PRODUCTION-QUALIFICATION.md). No Stable claim until live evidence exists.

## External carry contract

PlayerCarry 1.5-vephilim uses the optional Bukkit service capability `isExternalCarryAllowed(Player)`; see [contract](docs/CARRY-COMPATIBILITY.md). Versions need not match; restart after JAR replacement. RC4 also blocks unauthorized player-to-player mounts at the event boundary. Live combined-plugin qualification remains pending.

## RC5 — Vephilim

- `knockout.worlds.excluded: [lobby]` berlaku sebelum mode ALL/WHITELIST/BLACKLIST. Admin force KO masih bisa melewati filter world.
- `stability.persistence.gateway-worlds: [worldrp]` menjaga sesi KO gateway sampai player masuk kembali ke world yang sama. Lokasi mengikuti hasil teleport Skript, termasuk setelah batas resume 1 jam. Gunakan [] bila server tidak memakai gateway. World biasa tetap memakai restore-anchor-on-join.
- `stability.persistence.wait-for-authme: true` menunggu AuthMe bila terpasang. API tidak tersedia saat plugin terpasang menyebabkan pemulihan dan carry tertunda. Session login tertunda diperiksa setiap 20 tick. Tidak perlu AuthMe untuk server standalone.
- Timer mengikuti offline-time-counts termasuk selama di Lobby. Jika kedaluwarsa, kematian diproses saat sesi dipulihkan. Jangan hapus folder data. Backup lalu restart server setelah mengganti JAR.

Live test masih diperlukan di Paper dengan AuthMe, CdrVpRTP dan PlayerCarry. Coba relog KO sebelum/sesudah timer, login lambat, mati di lobby, masuk RP lewat resume/RTP, restart saat menunggu, carry sebelum/sesudah login, disconnect ketika digendong dan cek inventory serta grave tepat satu kali.

## RC6 — World rules & damage processing

Gunakan `/cdrko reload` setelah mengubah daftar world, gateway, gamemode, penyebab damage dan ambang peringatan. Aturan baru berlaku untuk KO berikutnya dan pemulihan berikutnya. Sesi aktif tetap berjalan hingga selesai. Pengecualian world selalu didahulukan untuk KO normal.

Pemeriksaan damage ringan pada manager melewati AuthMe, inventory, dan filter world. Tes integrasi menjalankan manager dengan YAML asli dan mock Paper. Simulasi 100 pemain × 20 hit menguji jumlah panggilan pada jalur ini saja. Pengukuran TPS dan pengujian langsung AuthMe, PlayerCarry, serta Skript masih diperlukan.

## 1.2.0-RC1 — Medis

Backup folder plugin sebelum upgrade. ConfigSync menambahkan pengaturan baru dan menaikkan config-version ke 5. Untuk rollback gunakan backup config versi 4 bersama JAR RC6.

- Setelah revive, kecepatan jalan berkurang 15% selama 90 detik. Waktu tetap berjalan saat offline. Modifier terpisah dari carry dan tidak aktif di world yang dikecualikan.
- `/medis status` menampilkan status sendiri. Dokter dengan izin `cdrknockout.medic` dapat memakai `/medis periksa <nama>` dan `/medis rawat <nama>`. Jarak default 4 blok dan pasien harus terlihat. Rawat menghapus cedera setelah revive tanpa menambah HP atau memakai item. Medkit revive tetap terpisah.
- Admin dengan `cdrknockout.hospital.admin` berdiri di lantai blok penuh dengan dua blok udara dan menjalankan `/medis setrs`. Satu titik per UUID world tersimpan di hospitals.yml. Gunakan `/medis hapusrs` untuk menghapus titik di world saat ini.
- Hanya kematian karena waktu KO habis yang diarahkan ke RS saat respawn. Giveup, kematian biasa dan eksekusi tetap mengikuti aturan respawn server. Tanpa titik valid atau jika autentikasi belum selesai, lokasi respawn semula dipertahankan. Tidak mengubah drops atau inventory.
- Atur `gameplay.medical.injury.enabled`, `examination.enabled`, dan `hospital.enabled` di bagian yang sama lalu `/cdrko reload`. Modul memakai role-permission dan require-role-permission dari gameplay.medical. Uji dengan dua pemain dan item percobaan sebelum membuka ke publik.

## 1.2.0-RC2 — Menu inventory

Menu chest vanilla, tanpa dependensi GUI, profesi atau resource pack. Pakai klik kiri biasa. Ikon kompas memperbarui daftar, buku di detail memperbarui waktu. Data ditampilkan saat halaman dibuka.

- Dokter memakai `/medis` dengan `cdrknockout.medic` sesuai role-permission lama. Daftar menampilkan pasien KO dan cedera yang terlihat dalam jangkauan, kondisi, serta jumlah Medical Kit. Rawat hanya untuk cedera setelah revive. Pemain umum tetap mendapat status sendiri. Perintah RC1 tetap berlaku.
- `/cdrko admin` memerlukan `cdrknockout.command.admin` dan akses perintah dasar `cdrknockout.command`. Izin admin memberi akses dasar sebagai child. Izin tindakan tetap terpisah, termasuk `cdrknockout.command.knockout`, `cdrknockout.command.revive`, `cdrknockout.command.reload` dan `cdrknockout.hospital.admin`.
- `cdrknockout.admin.settings` mengizinkan perubahan durasi, fitur dan world. Simpan memuat ulang konfigurasi, menutup menu dan menghentikan carry serta pencarian aktif. Hindari mengaktifkan KO di lobby. Gateway RTP tetap di config. Durasi baru berlaku untuk sesi berikutnya.
- Uji dua pemain di Paper. Periksa jarak dan izin dokter setelah menu dibuka, klik ganda, shift, drag, tombol angka, pemain logout, izin ditarik, reload dan restart. Simpan backup folder sebelum ganti JAR.

## 1.2.0-RC3 — HUD vanilla

Actionbar bawaan menampilkan KO dan waktu m:ss, KRITIS saat mencapai ambang heartbeat, serta sisa cedera. Saat waktu KO tak terbatas, indikator ∞ diperbarui berkala. Template KO khusus tetap berlaku dan mendukung %clock%. Revive sederhana menampilkan bar dan persen. Tidak memerlukan ItemsAdder atau pack. Pengaturan custom HUD lama tetap opsional.

- gameplay.medical.injury.treatment-seconds bernilai 3 secara default (0 instan, maksimum 30). Gunakan tombol Rawat atau /medis rawat <nama>. Dokter dan pasien harus tetap saling terjangkau. Damage positif pada salah satu pihak, pindah world, putus koneksi, hilang izin, jarak, penghalang dan reload membatalkan proses. Rawat tetap tanpa konsumsi kit.
- gameplay.medical.injury.actionbar mengatur indikator cedera. Indikator menunggu 2 detik setelah revive dan mengalah pada interaksi aktif CdrKnockout. Actionbar bersama plugin lain perlu diuji langsung.
- knockout.bleedout.heartbeat.accelerate mempercepat detak pada separuh akhir ambang kritis. Nonaktifkan untuk interval tetap.
- GUI RC2 dan izin lama tetap berlaku. Backup folder, hentikan server, ganti JAR dan mulai kembali.
