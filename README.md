# Masroofy — Android MVP scaffold

A local-first Android starter app that requests SMS permissions, imports SMS inbox messages, listens for incoming SMS, and stores parsed transactions in SQLite on-device.

## Open
1. Install Android Studio (current stable).
2. Open this folder as a project.
3. Allow Gradle sync to download Android dependencies.
4. Run on a real Android phone. SMS permissions and incoming SMS broadcasts cannot be fully tested in the emulator without a configured SMS environment.

## Important limitations
- The parser is a generic first pass. Bank SMS formats vary; test with redacted samples and add bank-specific rules. It may miss messages or misclassify some amounts.
- Balance is calculated from a user-entered opening balance plus parsed transactions; SMS alone cannot know the true current account balance.
- Transfers between your own accounts need paired account tracking to avoid counting them as spending. This MVP currently tags transfers but does not yet pair accounts.
- No SMS body is uploaded. Data is stored in the app's local SQLite database.
- Do not use this app to collect OTPs or banking credentials. OTP/security SMS are excluded by the parser.
- Google Play lists SMS-based money management as a potentially eligible use case, subject to review, declaration, and all user-data requirements. Do not assume approval; review the current policy before publishing. See https://support.google.com/googleplay/android-developer/answer/10208820.

## Next step
Use anonymized SMS examples from your bank (remove name, phone, account/card numbers, balance identifiers, and any codes) to tune the parser. Do not send OTPs or full account details.


## Cloud build (no laptop required)

This repository includes a GitHub Actions workflow at
`.github/workflows/android-apk.yml`. It builds a debug APK in the cloud.

1. On your phone, create a GitHub repository and choose **Add file → Upload files**.
2. Upload the contents of this `Masroofy` project folder (not the ZIP file itself),
   including the hidden `.github` folder and its workflow file.
3. Commit to the `main` branch. Open the repository's **Actions** tab.
4. Open **Build Masroofy APK** and wait for the run to finish successfully.
5. Download the `Masroofy-debug-apk` artifact, extract it, and install `app-debug.apk`.

Note: GitHub requires you to sign in and authorize the repository workflow. This
archive prepares the cloud build; it cannot start a build in your GitHub account
without repository access. The APK is a debug build for personal testing.

## v0.2.0 — Transaction source filter
- Multi-select filter by SMS sender (e.g. NBE + CIB, Vodafone Cash alone, or any combination). No selection = all sources.
- Optional start/end date range.
- "التقرير الناتج" card shows total expenses, total income, and transaction count for the selected sources and period.
- Sources are detected automatically from the SMS senders already parsed on the device.

## Build fixes included (all verified against the real GitHub Actions errors)
1. `setup-android@v3` -> `@v4` with `packages: 'platform-tools'` (fixes "Failed to find package 'tools'").
2. Google Maven Central mirror in `settings.gradle.kts` (fixes 403 Forbidden from Maven Central).
3. Java and Kotlin both target JVM 17 (fixes the 1.8 vs 17 mismatch).
4. `compileSdk = 35` kept in `app/build.gradle.kts` (fixes "compileSdkVersion is not specified").

## v0.3.0
- Parser rewritten: balance amounts ("الرصيد", "available balance") are removed before the amount is read, amounts must sit next to a currency marker, Arabic-Indic digits supported, OTP / declined / promo messages ignored.
- Transfers are shown but not counted as income or expense.
- Database v2: old (wrongly parsed) rows are dropped and re-imported from the SMS inbox on first launch. Opening balance is preserved.
- UI redesigned: dark theme, RTL, bottom tabs (Home / Expenses / Transactions), balance card, donut chart by category.
- Tap any transaction to see the original SMS, or ignore it permanently.

## v0.4.0
- Only SMS from CIB and Al-Ahly are read; every other sender is ignored.
- Only messages containing «تم خصم» (expense), «تم إيداع» (income) or «تم تحويل مبلغ» (income when it says «على/إلى حسابك», expense when «من حسابك») are counted.
- Any message that looks like an OTP / verification code is ignored, even if it mentions an amount.
- Home tab: pick a period (this month / last 30 days / last 7 days / custom) and see income and expenses for it.
- Database v3: rows are dropped and re-imported on first launch. Opening balance and ignored transactions are kept.
- To change what is counted, edit the lists at the top of `SmsParser.kt`.

## v0.4.1
- Also counted: «تم إضافة» (income, e.g. instant transfer to the prepaid card) and «تم تنفيذ تحويل» (instant transfer: expense when it says «من حسابك/بطاقتك», income when «لحسابك/لبطاقتك»).
- The «المتاح 75.33EGP» available-balance figure is no longer mistaken for the amount.
- Verified on 6 real SMS formats: 25.00 income, 3,274.67 income, 40.00 expense, 25 expense, 205.00 expense, OTP ignored.
- Database v4: rows are re-imported on first launch.

## v0.5.0 — Where did the money go?
- The merchant / recipient is read from the SMS («عند …», «إلى …», «at …») and shown as the transaction title.
- Expenses are auto-categorised by keywords (food, transport, shopping, bills & telecom, entertainment, health, cash, transfers to people, other).
- Expenses tab: donut by category with percentages, plus a «صرفت فين؟» card with the top places/people.
- Tap an expense to change its category; the choice is saved for that merchant and applied to all its transactions (table `category_rules`).
- Keyword lists live in `Categorizer.kt`.

## v0.6.0 — Transaction notifications
- A notification appears the moment a new CIB / Al-Ahly transaction SMS arrives (even if the app is closed): amount, merchant, category and the calculated balance. Tap it to open the app.
- Android 13+ asks for the notifications permission on first launch. A switch on the Home tab turns the alerts on/off.
- Fixed double counting: a message stored live by the receiver is no longer stored again when the inbox is imported (database v6, adds `src`). Long multi-part SMS are joined before parsing.
