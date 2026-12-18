# Changelog

All notable changes to Relayon. Versions follow `MAJOR.MINOR.PATCH`.

## [1.6.1] - 2026-12-18
### Changed
- Only money received is forwarded to staff and Telegram; bank messages whose direction can't be read stay in Activity ("Not forwarded"), with an optional switch to forward them
- Payer names are tidied ("ABdulmejed" becomes "Abdulmejed")
### Fixed
- Bank of Abyssinia: payer after "credited with … by NAME"
- CBE new style: payer from "from account 1**3931 (NAME)", the shop's own account digits ("to your account"), and the receipt-link code as the payment's ID

## [1.6.0] - 2026-12-14
### Added
- Payment confirmation: the linked phone uploads each real bank payment (amount, payer, reference, account digits, time; never the balance) when switched on
- API: `POST /v1/payments/verify` (customer enters the transaction number) and `POST /v1/payment-requests` (automatic matching by amount plus payer phone or name, or a unique amount), with `payment.received` / `payment.confirmed` / `payment.expired` webhooks
- Dashboard: Payments page (received payments, orders waiting, check a transaction, match by hand) and receiving-account digits in Settings

## [1.5.0] - 2026-12-13
### Added
- SMS gateway mode: link the phone to a Relayon dashboard account (QR code or typed code) and it sends that business's reminders and API messages from its SIM, 8–12 seconds apart, within a daily limit, with delivery reports
- Customer replies and STOP requests are passed to the dashboard (only from numbers the phone messaged)
- Gateway server (`server/`) and dashboard (`web/`) with Docker packaging

## [1.4.1] - 2026-12-13
### Changed
- Home: the top badge matches the real state (red "Off" when nothing is forwarding), problems sit right under the status, one line per missing setup step, and the empty week chart is hidden until the first payment
- Home and Activity: empty screens have a "Send a test payment" button
- Settings: Staff SMS and Telegram are one row each; a switch that is on but not set up shows an amber note
- Activity: the date range is a dropdown and all status chips share one style
- Telegram setup: Paste button for the token; step 2 stays dimmed until step 1 is done
- Staff numbers: example number, a clear Add button and Pick from contacts
- Bottom menu shows labels on every tab; larger buttons and chips everywhere

## [1.4.0] - 2026-12-13
### Added
- End-of-day summary to staff (one SMS) and Telegram at a chosen time
### Fixed
- Awash: payer name ("from NAME on : date") and Txn ID are read
- Dashen: account digits in quotes are read

## [1.3.1] - 2026-12-12
### Changed
- Releases are now built, tested and signed automatically by GitHub Actions

## [1.3.0] - 2026-12-12
### Added
- In-app updates from GitHub Releases: an update card with what's new, a download with progress, and checksum and signature checks
- Settings → About → Check for updates, and a daily background check

## [1.2.0] - 2026-12-09
### Added
- Dedicated readers for real telebirr, CBE (new and older formats), CBE Birr, Hibret, Bank of Abyssinia and M-Pesa wording
- Separate SIM choices: which SIM to watch for bank SMS and which SIM sends to staff
- A more detailed one-part staff SMS (amount, payer and phone, bank and account digits, reference, time, "#n today")
- Live preview of the staff SMS in Settings
- Unit tests built from real bank messages
### Changed
- Fake-payment SMS from normal numbers are never forwarded; they only raise a warning on the phone
### Fixed
- CBE "You have successfully transferred…" messages are recognised as money out
- telebirr airtime, bonus and cancelled messages are no longer treated as payments

## [1.1.0] - 2026-12-09
### Added
- Short staff SMS summary (avoids network filtering), with automatic fallback when the full text is rejected
- SIM choice for sending, test SMS per SIM, clearer error reasons
- Payment-arrived card, 7-day chart, shareable receipts, search and date filters
- Day mode, Amharic, fingerprint unlock

## [1.0.0] - 2026-12-09
### Added
- First release: bank SMS forwarded to staff by SMS and to Telegram, offline-first with retries, duplicate protection and boot recovery

[1.6.1]: https://github.com/tsegayegiz/relayon/releases/tag/v1.6.1
[1.6.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.6.0
[1.5.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.5.0
[1.4.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.4.0
[1.3.1]: https://github.com/tsegayegiz/relayon/releases/tag/v1.3.1
[1.3.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.3.0
