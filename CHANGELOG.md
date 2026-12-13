# Changelog

All notable changes to Relayon. Versions follow `MAJOR.MINOR.PATCH`.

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

[1.4.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.4.0
[1.3.1]: https://github.com/tsegayegiz/relayon/releases/tag/v1.3.1
[1.3.0]: https://github.com/tsegayegiz/relayon/releases/tag/v1.3.0
