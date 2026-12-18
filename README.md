<div align="center">

<img src="docs/assets/banner.svg" alt="Relayon. Every payment, relayed." width="100%">

<br>

[![Latest release](https://img.shields.io/github/v/release/tsegayegiz/relayon?style=flat-square&color=000000&labelColor=000000&label=app)](https://github.com/tsegayegiz/relayon/releases/latest)
[![App build](https://img.shields.io/github/actions/workflow/status/tsegayegiz/relayon/ci.yml?branch=main&style=flat-square&labelColor=000000&label=app%20build)](https://github.com/tsegayegiz/relayon/actions/workflows/ci.yml)
[![Gateway build](https://img.shields.io/github/actions/workflow/status/tsegayegiz/relayon/server.yml?branch=main&style=flat-square&labelColor=000000&label=gateway%20build)](https://github.com/tsegayegiz/relayon/actions/workflows/server.yml)
[![License: AGPL v3](https://img.shields.io/badge/license-AGPL--3.0-000000?style=flat-square&labelColor=000000)](LICENSE)
![Android 8+](https://img.shields.io/badge/android-8.0%2B-000000?style=flat-square&labelColor=000000&logo=android&logoColor=white)

**Relayon turns an ordinary Android phone into a business messaging and payment relay.**<br>
It forwards bank payment SMS to staff, sends a business's reminders from its own SIM,<br>
and confirms online orders from the bank's payment SMS. No SMS provider and no payment gateway needed.

[**Download the app →**](https://github.com/tsegayegiz/relayon/releases/latest/download/Relayon.apk) &nbsp;·&nbsp; [All releases](https://github.com/tsegayegiz/relayon/releases)

</div>

---

## Three things in one

<table>
<tr>
<td width="33%" valign="top">

### 🏦 Payment forwarder
When a customer pays by bank transfer or telebirr, the bank texts the shop phone. Relayon forwards it to staff **by SMS** and to a **Telegram group** within seconds, even with the screen off and the app closed.

</td>
<td width="33%" valign="top">

### 📤 SMS gateway
Businesses such as salons, booking apps and TV-subscription sellers send reminders from **their own SIM**. Use the dashboard (contacts, Excel import, templates, schedules) or the **API**.

</td>
<td width="33%" valign="top">

### ✅ Payment confirmation
A website confirms orders from the bank SMS on the shop phone, either when the customer **types the transaction number** or **fully automatically**, matched by amount and payer.

</td>
</tr>
</table>

## How it works

```mermaid
flowchart LR
    Bank[🏦 Bank / telebirr] -- payment SMS --> Phone
    subgraph Phone[Shop phone · Relayon app]
      direction TB
      R[Bank SMS reader] --> Q[(Saved first,<br/>retried until delivered)]
      G[Gateway sender<br/><sub>8–12 s apart, daily limit</sub>]
    end
    Q -- SMS --> Staff[👥 Staff]
    Q -- Bot API --> TG[💬 Telegram group]
    Q -- payments --> Server
    Server[Relayon server<br/><sub>dashboard · API · webhooks</sub>] -- jobs --> G
    G -- SMS from own SIM --> Customers[📱 Customers]
    Site[🛒 Business website] -- API --> Server
    Server -- payment.confirmed --> Site
```

- **The forwarder never depends on the server.** It works offline, straight from the phone.
- Every message is **saved before it is sent** and retried until delivered, through reboots and dead zones. Duplicates are dropped.
- **Fake "payment" texts** from normal numbers are never forwarded. One-time codes, airtime, bonuses and the owner's own outgoing transfers never leave the phone.

## The app

| | |
|---|---|
| **Bank readers** | Real wording for telebirr, CBE (new and older formats), CBE Birr, Awash, Dashen, Hibret, Bank of Abyssinia and M-Pesa, plus careful general rules for other banks. Every reader is tested against real (masked) messages. |
| **Staff SMS** | One plain SMS with amount, payer, bank, reference, time and "#n today". It never shows the balance and isn't worded like a bank alert, so networks don't filter it. |
| **Dual SIM** | Choose which SIM to watch for bank SMS and which SIM sends. |
| **Daily summary** | Payments and total at a time you choose, by SMS and Telegram. |
| **Comfort** | Black-and-white design, day mode, Amharic, receipts you can share, a 7-day chart, search, a PIN or fingerprint lock, and in-app updates. |

**Install:** download the APK from the [latest release](https://github.com/tsegayegiz/relayon/releases/latest) onto an Android 8+ phone. If Android greys out the SMS permission, open **App info → ⋮ → Allow restricted settings**. If Play Protect blocks the install, pause it for the install, then turn it back on.

## The gateway API

Create an API key in the dashboard (**Developers**), then:

```bash
# Send an SMS from your linked phone
curl https://relayon.et/v1/messages \
  -H "Authorization: Bearer rly_your_key" -H "Content-Type: application/json" \
  -d '{ "to": "0911223344", "text": "Your appointment is tomorrow at 10:00", "idempotencyKey": "booking-1042" }'

# Way 1: the customer typed a transaction number
curl https://relayon.et/v1/payments/verify -H "Authorization: Bearer rly_your_key" -H "Content-Type: application/json" \
  -d '{ "reference": "DJJ928K0V3", "amount": 500, "orderId": "A-1042" }'
# → "paid" | "pending" (confirms itself when the SMS arrives) | "used" | "amount_too_low"

# Way 2: expect a payment and get it confirmed automatically
curl https://relayon.et/v1/payment-requests -H "Authorization: Bearer rly_your_key" -H "Content-Type: application/json" \
  -d '{ "amount": 500, "payerPhone": "0911223344", "orderId": "A-1042", "uniqueAmount": true }'
```

| Endpoint | |
|---|---|
| `POST /v1/messages` | Send to one number or up to 100. Optional `sendAt` and `idempotencyKey`. |
| `GET /v1/messages/:id`, `DELETE /v1/messages/:id` | Status: queued → assigned → sent → delivered, or failed / blocked (opted out). Cancel before it's sent. |
| `POST /v1/payments/verify` | Confirm by transaction number. A payment can never confirm two orders. |
| `POST /v1/payment-requests`, `GET …/:id` | Automatic matching by amount plus payer phone or name, or a unique amount (e.g. pay 501 instead of 500). |
| `GET /v1/payments`, `GET /v1/account` | Payments received; plan and usage. |

**Webhooks** (signed with `X-Relayon-Signature: sha256=HMAC(secret, body)`): `message.status`, `message.received`, `payment.received`, `payment.confirmed`, `payment.expired`.

**Built in for every business:** quiet hours (nothing at night), a daily limit per phone, human-like spacing, automatic STOP / አቁም handling, and 90-day history.

## Run your own server

The gateway server and dashboard ship as one Docker image with its own Postgres.

```bash
cp server/.env.example .env      # set POSTGRES_PASSWORD, PUBLIC_URL, ADMIN_EMAILS
docker compose up -d --build     # app on :8080, put it behind HTTPS
```

About 250 MB of memory in use. Database migrations run on start. Subscriptions can be paid by telebirr when a payment-check service is configured.

## Privacy and security

- **The forwarder has no server.** The only outside connection is the shop's own Telegram bot, over HTTPS.
- **Personal SMS are never read into the app.** Only senders on the bank list are processed. Gateway replies are passed on only from numbers the phone messaged.
- **Payment confirmation shares only** the amount, payer, reference, account digits and time, never the balance or the full SMS, and only when switched on.
- Tokens and API keys are stored hashed on the server and encrypted with the **Android Keystore** on the phone.
- App updates are installed only when the **SHA-256 matches** and the APK is **signed with the same key**.

See [SECURITY.md](SECURITY.md) to report a vulnerability.

## Build from source

```bash
git clone https://github.com/tsegayegiz/relayon.git
cd relayon
(cd android && ./gradlew testReleaseUnitTest assembleDebug)   # app + bank-reader tests
(cd server && npm ci && npm test)                              # API (set DATABASE_URL for the full flow test)
(cd web && npm ci && npm run build)                            # dashboard
```

<details>
<summary><b>Project layout</b></summary>

```text
android/   Relayon app (Kotlin, Jetpack Compose, Room, WorkManager, OkHttp)
  core/      bank catalogue, SMS readers, SIMs, notifications, updater
  relay/     payment forwarder: receiver, engine, SMS + Telegram senders
  gateway/   SMS gateway: live connection, paced sender, reports, payment upload
  ui/        screens
server/    gateway API (TypeScript, Fastify, Postgres): accounts, phones, queue,
           automations, payment matching, telebirr subscriptions, webhooks
web/       dashboard (React, Vite)
```

</details>

Releases are built, tested and signed by [GitHub Actions](.github/workflows/release.yml) when a `v*` tag is pushed.

## Contributing

Bank SMS samples, translations and bug reports help the most. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Relayon is free software under the [GNU Affero General Public License v3.0](LICENSE).
It bundles the [Inter](https://rsms.me/inter/) and [JetBrains Mono](https://www.jetbrains.com/lp/mono/) fonts (SIL Open Font License 1.1).

<div align="center">
<br>
<img src="docs/assets/mark.svg" width="44" alt="">
<br>
<sub>Made in Ethiopia · Every payment, relayed.</sub>
</div>
