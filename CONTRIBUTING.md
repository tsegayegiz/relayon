# Contributing to Relayon

Thanks for helping. Relayon is used at shop counters where a missed or wrong payment alert costs real money, so we value care over speed.

## The most useful contributions

1. **Bank SMS samples.** Did a payment message from your bank show up as "Bank message, please check"? [Open a bank format issue](https://github.com/tsegayegiz/relayon/issues/new?template=bank_sms_format.yml) with the text. Replace names, account and phone digits with `X`, but keep every other word, space and symbol exactly as it is.
2. **Translations.** Improve the Amharic in [`I18n.kt`](android/app/src/main/java/com/relayon/app/ui/I18n.kt), or add Afaan Oromo or Tigrinya.
3. **Bug reports** with your phone brand, Android version and what you expected.

## Changing code

```bash
cd android
./gradlew testReleaseUnitTest assembleDebug
```

- **Bank readers** live in [`SmsParser.kt`](android/app/src/main/java/com/relayon/app/core/SmsParser.kt). Every format change needs a test in [`SmsParserTest.kt`](android/app/src/test/java/com/relayon/app/core/SmsParserTest.kt) using the real (masked) message.
- **Money out must never look like money in.** If a rule is uncertain, prefer forwarding as "Bank message, please check" over calling it a payment.
- Keep the staff SMS **plain ASCII and one SMS long** (the tests check this).
- Match the surrounding code style. Write comments that explain *why*, not *what*.
- One topic per pull request. Describe how you tested it on a real phone if you could.

## Releases (maintainers)

1. Bump `versionCode` / `versionName` in `android/app/build.gradle.kts`.
2. Add `android/release-notes/<version>.json` (English and Amharic notes; `"required": true` forces the update).
3. Update [CHANGELOG.md](CHANGELOG.md), commit, then tag: `git tag v<version> && git push --tags`.

GitHub Actions builds, signs and publishes the release. Installed apps pick it up from `update.json`.

By contributing you agree that your work is licensed under the [AGPL-3.0](LICENSE), and that you'll follow our [Code of Conduct](CODE_OF_CONDUCT.md).
