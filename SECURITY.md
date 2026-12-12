# Security policy

Relayon handles bank payment messages, so we take security reports seriously.

## Reporting a vulnerability

**Please don't open a public issue.** Use GitHub's private reporting instead:
[**Report a vulnerability**](https://github.com/tsegayegiz/relayon/security/advisories/new)

Include what you found, how to reproduce it, and the impact you expect. We aim to reply within 7 days and to ship a fix as a required in-app update when users are at risk.

## Scope

Especially interesting:
- Ways to make Relayon forward a **fake or outgoing** transaction as a received payment
- Leaks of SMS content, the Telegram bot token, or one-time codes
- Tampering with in-app updates (download, checksum or signature checks)

## Supported versions

Only the [latest release](https://github.com/tsegayegiz/relayon/releases/latest) receives fixes. The app updates itself, so please stay current.
