<div align="center">

<img src="docs/assets/banner.svg" alt="Relayon. Every payment, relayed." width="100%">

<br>

[![Latest release](https://img.shields.io/github/v/release/tsegayegiz/relayon?style=flat-square&color=000000&labelColor=000000&label=release)](https://github.com/tsegayegiz/relayon/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/tsegayegiz/relayon/ci.yml?branch=main&style=flat-square&labelColor=000000&label=build)](https://github.com/tsegayegiz/relayon/actions/workflows/ci.yml)
[![License: AGPL v3](https://img.shields.io/badge/license-AGPL--3.0-000000?style=flat-square&labelColor=000000)](LICENSE)
![Android 8+](https://img.shields.io/badge/android-8.0%2B-000000?style=flat-square&labelColor=000000&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/kotlin-2.2-000000?style=flat-square&labelColor=000000&logo=kotlin&logoColor=white)

**Relayon turns a shop's Android phone into a payment relay.**<br>
When a customer pays by bank transfer or telebirr, the bank texts the shop phone. Relayon forwards it to the staff within seconds,<br>
by **SMS from the phone's own SIM** and to a **private Telegram group**. The screen can be off and the app closed.

[**Download the latest APK →**](https://github.com/tsegayegiz/relayon/releases/latest)

</div>

---

## Why Relayon

In Ethiopian shops the payment SMS lands on the owner's phone, but the person at the counter needs to see it. Relayon closes that gap without a server, a subscription or a Play Store account. Everything runs on the shop phone.

<table>
<tr>
<td width="50%" valign="top">

### 📲 Instant, even offline
Staff SMS goes straight out of the phone's SIM. No internet needed. Telegram posts follow as soon as the connection is back.

### 🔁 Never lost, never doubled
Every message is saved before it's sent and retried until it's delivered. This holds through reboots, app updates and dead zones. Duplicate bank messages are recognised and dropped.

### 🏦 Reads real bank wording
There are dedicated readers for **telebirr, CBE, CBE Birr, Hibret, Bank of Abyssinia and M-Pesa**, plus careful general rules for other banks. Amount, payer, phone, reference and account digits are extracted.

</td>
<td width="50%" valign="top">

### 🛡️ Built for the counter
Fake "payment" texts from normal numbers are **never forwarded** and raise a warning instead. One-time codes, airtime, bonuses and the owner's own outgoing transfers never leave the phone.

### 📶 Dual-SIM aware
Choose which SIM to **watch** for bank SMS and which SIM **sends** to staff. You can test each SIM from the app.

### ✨ Calm, black-and-white UI
A live status dashboard, 7-day chart, searchable history, shareable receipts, day mode, **Amharic**, a PIN or fingerprint lock, and in-app updates.

</td>
</tr>
</table>

## How it works

```mermaid
flowchart LR
    A[🏦 Bank / telebirr] -- payment SMS --> B
    subgraph B[Shop phone · Relayon]
      direction TB
      R[SMS receiver<br/><sub>woken by Android</sub>] --> P[Bank reader<br/><sub>in / out / ignore</sub>]
      P --> D[(Room database<br/><sub>save first</sub>)]
      D --> W[WorkManager<br/><sub>send · retry · reboot-safe</sub>]
    end
    W -- 1-part SMS<br/>from own SIM --> S[👥 Staff phones]
    W -- Bot API --> T[💬 Telegram group]
```

The staff SMS always fits in **one SMS**, never shows the account balance, and is deliberately not worded like a bank alert, because networks filter those:

```text
Relayon - Payment received
Amount: 1,350.00 ETB
From: Natnael Yirga (2519****0217)
Via: telebirr
Ref: DJJ928K0V3
Time: 19 Oct, 15:54
#3 today
```

## Get started

1. **Download** the APK from the [latest release](https://github.com/tsegayegiz/relayon/releases/latest) onto the shop phone and open it.
2. If **Play Protect** blocks the install, choose *Install anyway* or pause Play Protect for the install, then turn it back on.
3. Follow the setup. If Android greys out the SMS permission, open **App info → ⋮ → Allow restricted settings**. Apps installed from a file need this once.
4. Add staff numbers, connect your Telegram bot (from [@BotFather](https://t.me/BotFather)) and group, then tap **Send a test payment**.

After that, Relayon updates itself. New versions show up inside the app.

<details>
<summary><b>Supported banks and wallets</b></summary>

| Institution | Sender ID | Reader |
|---|---|---|
| telebirr | `127`, `Ethio telecom` | dedicated (name, phone, transaction number) |
| Commercial Bank of Ethiopia | `CBE` | dedicated (new and older formats, FT reference, transfers out) |
| CBE Birr | `CBEBirr` | dedicated (Afaan Oromo) |
| Hibret Bank | `HibretBank` | dedicated (in / out, IPS, telebirr transfers) |
| Bank of Abyssinia | `BOA` | dedicated |
| M-Pesa | `MPESA` | dedicated (Amharic) |
| Awash, Dashen, Coopbank, Wegagen, Zemen, Nib, Abay, Amhara, Enat, Siinqee, Bunna, Oromia | various | general rules: amount, bank and time, plus a "please check" note |

Your bank isn't read well? [Share a masked sample](https://github.com/tsegayegiz/relayon/issues/new?template=bank_sms_format.yml). It takes two minutes and helps every shop that uses that bank.

</details>

<details>
<summary><b>Privacy and security</b></summary>

- **No server.** Bank messages stay on the phone. The only outside connection is the shop's own Telegram bot, reached directly over HTTPS.
- **Personal SMS are never read into the app.** Only senders on the bank list are processed.
- The Telegram bot token is encrypted with a key that never leaves the **Android Keystore**.
- Nothing appears on the lock screen. App backups exclude the database and settings.
- History is deleted automatically after 90 days.
- Updates are accepted only when the **SHA-256 matches** and Android confirms the APK is **signed with the same key**.

See [SECURITY.md](SECURITY.md) to report a vulnerability.

</details>

## Build from source

```bash
git clone https://github.com/tsegayegiz/relayon.git
cd relayon/android
./gradlew testReleaseUnitTest   # bank-reader tests built from real SMS wording
./gradlew assembleDebug
```

Requires JDK 17+ and the Android SDK (API 36). Release builds are signed and published by [GitHub Actions](.github/workflows/release.yml) when a `v*` tag is pushed.

<details>
<summary><b>Project layout</b></summary>

```text
android/
  app/src/main/java/com/relayon/app/
    core/    bank catalogue, SMS readers, SIMs, notifications, updater
    relay/   SMS receiver, relay engine, SMS + Telegram senders, workers
    data/    Room database, settings, Keystore encryption
    ui/      Jetpack Compose screens (home, activity, settings, onboarding)
  app/src/test/   parser tests from real bank SMS
  release-notes/  what's new per version (English + Amharic)
  scripts/        release packaging (update.json)
server/ web/      SMS gateway and dashboard (in development)
```

**Stack:** Kotlin · Jetpack Compose · Material 3 · Room · WorkManager · DataStore · AndroidX Biometric

</details>

## Roadmap

- [x] Bank SMS → staff SMS and Telegram, offline-first
- [x] Readers for real bank wording, dual-SIM control, fake-SMS protection
- [x] Amharic, day mode, receipts, in-app updates
- [ ] **SMS gateway**: businesses send reminders through their own SIM via an API and dashboard
- [ ] **Payment confirmation webhooks**: online shops mark orders paid automatically
- [ ] Hosted plan with subscriptions

## Contributing

Bank SMS samples, translations and bug reports are the most valuable help. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Relayon is free software under the [GNU Affero General Public License v3.0](LICENSE).
It bundles the [Inter](https://rsms.me/inter/) and [JetBrains Mono](https://www.jetbrains.com/lp/mono/) fonts (SIL Open Font License 1.1).

<div align="center">
<br>
<img src="docs/assets/mark.svg" width="44" alt="">
<br>
<sub>Made in Ethiopia · Every payment, relayed.</sub>
</div>
