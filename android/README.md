# Android app

The Android app is a native app (Kotlin, Jetpack Compose, Material 3; Android's recommended architecture): Wallet, Activity, the account and record pages, Insights and the budgets, Settings, importing (files and transit IC cards) and signing in. It talks to the same server as the website (`web/`), which stays for browsers; nothing of the website is inside the app. See **Native app** below for how it's built.

It also does what the website can't: home screen widgets, reading payment notifications, and reading transit IC cards over NFC.

- Package `com.rudnam.wallet` (permanent once published), talking to https://wallet.rudnam.com (`rudwallet.server` in `gradle.properties`).
- App changes reach phones only with a new app build. Server changes reach them at once, so keep the API compatible with the last release, and with older builds still in use (add fields; don't rename or remove them).
- Signing key: `android.keystore` (alias `android`), with its password in `signing-key.txt`. Both live in `~/.config/rudwallet/` on the developer's machine, outside any checkout or worktree (`android/` has links to them, git-ignored), and in the `android-release` GitHub environment, which CI releases with. GitHub can't give secrets back, so **back the two files up together somewhere safe**: without them no update installs over the app.
- Upload key SHA-256: `82:07:7F:FC:52:BC:0C:27:7F:AE:A2:6F:D0:33:D4:03:0C:5F:8D:9D:56:3D:70:94:E8:48:64:18:54:E3:CB:61` (since versionCode 4, October 2026). The key before it (`A1:58:90:…:04:6D`, versions 1–3) was lost, so phones with version 3 or older must uninstall the app once and install the new one; their data is on the server.

## Build

You need a JDK 21 (`JAVA_HOME`) and the Android SDK (`ANDROID_HOME`; `build.sh` uses `~/Android/Sdk` if it's unset) with platform 36. On this machine both are set in `~/.bashrc`, with `platform-tools` (adb) on the `PATH`. WSL has no KVM, so the emulator can't run here: install on a phone over USB, or use the emulator on Windows.

```sh
./android/build.sh            # android/wallet.aab (Play Store) and android/wallet.apk
./android/build.sh install    # and install the APK on the phone plugged in (USB debugging on)
```

It builds both and signs them with `android.keystore`, reading the passwords from `signing-key.txt`.

CI builds the preview APK on every push and pull request (the `android` job in `.github/workflows/ci.yml`, kept for a week as the `android-preview-apk` artifact), so a change that breaks the native code, or R8's shrinking of it, fails there. It needs no signing key.

The `preview` build type is **RudWallet Preview** (`com.rudnam.wallet.preview`, named in `app/src/debug`): the release build, with R8 and not debuggable, signed with the debug key. It installs beside the real app and talks to the same server. It's a release build because a debuggable Compose app runs several times slower and isn't a fair picture of the app; a debug build (`installDebug`) is also named RudWallet Preview, for Android Studio. On a pull request, CI also publishes the preview as a pre-release, `android-pr-<number>`, and comments the download link, which opens on a phone (GitHub Mobile can't download artifacts). The repository is private, so the link needs the phone's browser signed in to GitHub; signed out, GitHub answers 404. It's rebuilt on every push, and deleted when the pull request closes (`android-preview-cleanup.yml`). Google sign-in returns to the real app (the server names its package), so sign in to the preview with email and password.

The version is chosen for you: `version.sh` gives one above the `versionCode` the site offers (`app/build.gradle.kts` holds only the floor), and the name is its `versionName` plus it, e.g. `2.1.5`. Set `WALLET_VERSION_CODE` or `WALLET_VERSION_NAME` to choose your own. Every release also goes to the Play Store, on the track `PLAY_TRACK` names (internal testing if unset; **Play Store** below). Versions 1 and 2 were the earlier Trusted Web Activity app, which this replaces under the same package and key, so it installs as an update.

### Releasing

**From GitHub (usual):** label a pull request `android-release`, and once it's merged and CI has passed on `main`, the **Android release** workflow releases it. Or run it by hand: Actions → **Android release** → Run workflow, on `main`, once CI has passed on it. It builds and signs the app with `build.sh`, publishes the APK with `publish.sh`, and keeps the APK and the `.aab` as a GitHub release named `android-<versionCode>`. The signing key is in that environment's secrets (`.github/workflows/android-release.yml` lists them); to put it there again, e.g. after rotating it:

```sh
gh secret set ANDROID_KEYSTORE_BASE64 --env android-release < <(base64 -w0 android/android.keystore)
gh secret set ANDROID_KEYSTORE_PASSWORD --env android-release --body "$(sed -n 's/^Keystore password: //p' android/signing-key.txt)"
gh secret set ANDROID_KEY_PASSWORD --env android-release --body "$(sed -n 's/^Key password: //p' android/signing-key.txt)"
```

**From this machine**, the same steps by hand.

### Play Store

RudWallet is in the Play Console (developer account *rudnam*, a personal account) as `com.rudnam.wallet`, with Play App Signing: Google holds the key that signs what Play delivers, and `android.keystore` is the *upload* key. So a copy from Play and the APK from wallet.rudnam.com don't install over each other (see below).

After each release, the **Play upload** workflow (`.github/workflows/android-play.yml`, called by **Android release**) sends the release's `.aab` with `android/play-upload.sh` to the track the `android-release` environment's variable `PLAY_TRACK` names (`alpha`, the closed test, since November 2026), or to **internal testing** if it's unset; the track's testers get it within minutes. Promoting a build to closed testing or production is done in the Play Console (Test and release → the track → Promote release). A personal account needs a closed test with at least 12 testers for 14 days before production opens. To send a release again, e.g. after a failed upload: Actions → **Play upload** → Run workflow, on `main`, with its tag (`android-35`).

It uses no key. The job asks GitHub for an OIDC token and trades it, through Google's workload identity federation, for a 15-minute token as the service account `play-publisher@wallet-app-511308.iam.gserviceaccount.com`. In the Google Cloud project *wallet-app* (`wallet-app-511308`): the workload identity pool `github`, provider `rudwallet`, accepts only tokens for this repository (by its numeric ID and its owner's), in the `android-release` environment, on `refs/heads/main`; and only this repository may act as the service account (`roles/iam.workloadIdentityUser`). In the Play Console (Users and permissions), the service account may view RudWallet and release it to testing tracks, not to production. The `android-release` environment's variables `GCP_WORKLOAD_IDENTITY_PROVIDER` and `PLAY_SERVICE_ACCOUNT` name the two; without them the upload only warns.

**Testers join by themselves.** Internal testing takes only emails you add by hand, so the public test is a *closed* test whose testers are the Google Group `rudwallet-testers@googlegroups.com`, which anyone may join. The introduction page walks people through it: join the group (groups.google.com/g/rudwallet-testers), opt in at https://play.google.com/apps/testing/com.rudnam.wallet, install from the listing. To set it up, once:

1. At groups.google.com, create the group `rudwallet-testers`: who can search for it and join it, *anyone on the web*; who can post, *group managers* (it's a list, not a forum). If the name is taken, choose another and change it in `web/landing.html` and `e2e/tests/landing.spec.js`.
2. Play Console → RudWallet → Test and release → Testing → Closed testing → Create track (or use *Closed testing - Alpha*) → Testers → Google Groups: `rudwallet-testers@googlegroups.com`; set the countries.
3. Promote the latest internal release to it (the track → Promote release), and send it for review. The first closed release is reviewed by Google, often within a few days; until then the opt-in link says the app isn't available.
4. So that releases go to the closed test from then on: GitHub → Settings → Environments → `android-release` → variable `PLAY_TRACK` = `alpha` (the closed track's ID; for a track you created, its name). Unset, releases go to internal testing only.

When RudWallet is in production, the two joining steps can go from the page: the listing then installs for anyone.

The introduction page sends people to the Play Store (**Get it on Google Play**, the listing of `com.rudnam.wallet`) and no longer links to the APK. The server still serves it at `/download/wallet.apk` for the copies already installed from it: their update banner downloads it from there. To put a new build on https://wallet.rudnam.com:

```sh
./android/build.sh && ./android/publish.sh   # needs: aws login --profile rudnam-ec2
```

`publish.sh` uploads it to the deploy bucket on AWS and copies it onto the server; every deploy copies it again. `build.sh` also copies it to `downloads/wallet.apk`, which the local stack (`docker compose up`) offers the same way.

A copy installed from the Play Store is signed by Google, so installing `wallet.apk` over it fails; uninstall it first.

### Going to production, worldwide

RudWallet works anywhere: a new wallet's currency is guessed from the phone's region and confirmed on the welcome page (`feature/settings`'s `WelcomeScreen`), Google Wallet's notifications are read in any language and currency, and the Japan-only imports (PayPay, MUFG, Vpass, IC cards) are hidden from wallets not in yen. What's left is in the Play Console:

1. **The closed test**: at least 12 testers opted in for 14 days in a row (a personal account's rule), then Dashboard → *Apply for production*, answering Google's questions about the test.
2. **Countries**: Test and release → Production → Countries/regions → Add countries/regions → all of them. The closed track has its own list; widen it too, so testers abroad can join.
3. **App content** (Policy and programs → App content), each answered once:
   - *Privacy policy*: `https://wallet.rudnam.com/privacy` (`web/privacy.html`; keep it true to what the code does).
   - *Ads*: none. *Target audience*: 18 and over. *Content rating*: the questionnaire's Utility category, nothing to declare.
   - *Financial features*: personal finance (budgeting and expense tracking) only; no loans, payments, banking, crypto or trading.
   - *Data safety*: collected, not shared (service providers don't count), encrypted in transit, deletable on request (in the app, and `https://wallet.rudnam.com/delete-account`), nothing for ads or sold:
     - Personal info → Email address: account management, required.
     - Financial info → Purchase history and Other financial info (records, balances, budgets; payment notifications and statement files become records): app functionality, required.
     - Nothing else: no location, contacts, photos, device IDs or analytics.
   - *Account deletion*: the same URL.
4. **Payment notifications** need no declaration form, but Play's policy on prominent disclosure applies: Settings › Payment notifications says what's read and that nothing else leaves the phone *before* opening Android's notification access. Keep it that way.
5. **Trader status** (EU Digital Services Act): Account details. Not earning from the app: *not a trader*. A trader's address and phone number are shown to everyone in the EU.
6. **Store listing**: en-US is the default and reaches every country; ja-JP is there too. Add translated listings (Store presence → Translations) where installs come from; the app itself is in English and Japanese.

The demo's sample data is in yen wherever it's opened (`internal/demo`).

### Updates

The app tells people when a newer APK is out. When it starts, and when it comes back into view (at most hourly), it asks `GET /api/downloads`, where the server reports the `versionCode` it reads from the APK's manifest, and compares it with its own (`UpdateRepository` in `core/data`). If the server's is higher, a banner offers **Update**, which downloads the APK in the phone's browser, or **Later**, which hides it until a still newer build. Every release gets a higher `versionCode` (`version.sh`), so everyone on a build that checks is told.

A copy from the Play Store (by the installer Android reports) asks Play instead, through Google's in-app updates library (`PlayStoreUpdates` in `core/data`): the same banner shows when Play has a newer build for the phone's track that it allows as an immediate update (or one that was started and interrupted), and **Update** opens Play's own update screen, which downloads it, installs it and reopens the app; if Play has nothing after all, it opens the app's Play Store page. **Later** hides that build the same way. The banner says "A new version of RudWallet is available", since Play gives no version name. Play offers a release a few minutes after the upload, once it has processed it. Only a copy actually installed by Play can try this on a phone (Play Console → Internal app sharing, or a testing track); the library's `FakeAppUpdateManager` stands in for Play in `PlayStoreUpdatesTest`.

**What's new.** The banner doesn't list what changed: the Play Store shows the release notes on its update screen and listing. The notes come from `## What's new` (and optional `## 新機能`) bullet lists in the descriptions of pull requests merged since the previous `android-*` release (`android/changelog.py`); pull requests without them are left out. `android-play.yml` / `play-upload.sh` send them to the Play Console as `en-US` and `ja-JP` release notes, and `android-release.yml` writes them as the GitHub release's notes. It also still bakes the last 20 releases' notes into `app/src/main/assets/changelog.json`, which the server returns (newer than `?since=<versionCode>`) from `GET /api/downloads` for older builds that list them in their banner. A Play install still asks the server for the version name when it offers the same build as Play.

Builds from before this (`versionCode` 3 and older) don't check, and were signed with the old key, so those phones need to uninstall once and install the new build by hand.

While working on the app, open `android/` in Android Studio, or `cd android && ./gradlew installDebug`. A debug build needs no signing key. To judge how fast something is, install the preview build instead (`./gradlew installPreview`): debug builds are much slower.

## Native app

The structure follows Android's [architecture guide](https://developer.android.com/topic/architecture): one activity, Compose screens with a ViewModel each, data flowing one way, an offline-first data layer, and Hilt putting it together.

| Module | What it is |
|---|---|
| `app` | The activity (`MainActivity`: edge to edge, the splash screen, links into the app, a tapped IC card, Google sign-in coming back), the app's scaffold and tabs (`ui/RudWalletApp.kt`), navigation (`ui/RudWalletAppState.kt`, `navigation/`), the home screen widgets (`widget/`) and the payment notification listener (`notify/`). |
| `feature/wallet` | Wallet: `WalletViewModel` (state as a `StateFlow` of `WalletUiState`), `WalletScreen`, the card stack, and its navigation entry. Each tab becomes a `feature/*` module like this one. |
| `feature/activity` | Activity (`ActivityRoute`, also the website's `records` and `review` paths with their filters): a month's records with account, category and tag filters (on the phone, so they work offline), search through every month (on the server), "N to check" (records to review, kept on the phone: pick a category and Confirm, swipe right, or confirm all that are ready; a possible duplicate shows its match; the server sets most aside, and "N possible duplicates were set aside" leads to Caught duplicates, `DuplicatesRoute`, to bring back any that weren't), and choosing many records to recategorise, move, tag or delete at once (with Undo). The screen takes `ActivityActions`, which the ViewModel implements. |
| `feature/account` | One account (`AccountRoute`, the website's `account?id=…`): its card, this month in and out, its records (with the time under each amount), and **Count cash** for cash accounts, which records the difference (`/api/accounts/{id}/reconcile`). |
| `feature/insights` | Insights, the third tab (`InsightsRoute`, the website's `stats` with its `span`, `start`, `end` and `account`): a week, month, year or range of dates (Material's date range picker), what was spent with income and net, the rest of the month (where it's heading, and what each budget allows a day), spending by category (a tap opens those records in Activity), trends against the three periods before at the same point, and a column chart drawn on a `Canvas` (tap or drag across it for a column's amount). The figures are the server's (`/api/stats`), asked for each period and the ones it's compared with; `Periods.kt` and `Insights.kt` work them out in plain Kotlin. The budgets (`BudgetsRoute`, the website's `budgets`): a meter each, and a sheet to make, change or delete one. Recurring payments (`RecurringRoute`, the website's `recurring`, from the rest of the month): subscriptions, bills and income, each with its last payment and next due date, what's still to come this month, and those the server found in the records to add with a tap (or say aren't recurring); where the month is heading counts their payments once rather than as a daily rate (`monthAhead`). `RecurringRepository` (core/data) asks `/api/recurring`, keeping the last answer in Room like stats. |
| `feature/settings` | Settings, the fourth tab (`SettingsRoute`): the menu in groups and who's signed in, with Sign out (or End demo) and Delete account (confirmed with the password, or a Google-only account's email). Native pages (`SettingsSectionRoute`, the website's `settings?section=…`): Accounts (kind, name with suggestions, balance or what a card owes, colour, archived), Categories (name, kind, colour and icon, and the default ones not added yet), Currency (`general`), Appearance and Language (Android's per-app language), Shops and cards (`rules`: each shop's category and each card's account, to change or forget, and shops added by hand), Payment notifications (notification access, checked again on coming back from Android's settings; auto-confirm, where payments go, and the recent notifications), Home screen widgets (each can be put on the home screen from here) and Claude (the MCP address, connection tokens shown once, and how to connect). Import is `feature/imports`. |
| `feature/signin` | Signing in (`SignInRoute`, the app's first page with nobody signed in): email and password, creating an account, a forgotten password (the emailed link opens the website), Google in a Custom Tab (the server sends the browser back to `<package>://auth`, which `MainActivity` hands to the page through `GoogleReturns`; the PKCE secret waits in `SessionStore`), and the demo. English or 日本語. Wallet shows the demo's banner (Create your account signs out, which deletes the demo, and opens on creating one) and a reminder to confirm the email address, with Send again. `AuthRepository` (core/data) does the asking. |
| `feature/imports` | Settings › Import (`ImportRoute`, the website's `settings?section=import`): a PayPay, MUFG, Vpass or BudgetBakers CSV file picked with Android's file picker (read as UTF-8, or Shift_JIS as the bank and Vpass send it), or a transit IC card. The page lists the sources a row each (how to get the file behind ?) and the recent imports (`ImportHistoryViewModel`, `/api/imports`), each with Undo and a snackbar to bring it back. One review (`ImportReviewRoute`) serves all five (a Vpass statement comes back in PayPay's shape, each card a way of paying): first what importing does (how many records it adds, and how many are already in RudWallet, already recorded another way, or left out: the server's dry run, asked for again shortly after a way of paying or an account is sent elsewhere), an account for each way of paying, role or account in the file (one of yours, a new one by name, or for PayPay none), a category for each shop or category (tick several to set them at once), the rows grouped by what becomes of them (those already there folded away), and the balance against the statement or card; the import button, with the exact count, stays at the bottom. Then what the import did, with Undo import. The card page (`CardRoute`, the website's `card`): the balance read from the card, its latest entries, and importing what's new in one tap for a card imported before. |
| `feature/record` | The record sheet (`RecordRoute`, a dialog destination holding Material's modal bottom sheet): the number pad, category tiles (the most used first), a shop's usual category and account, accounts, date and time pickers, note and tags; "Save changes?" for an edit, and confirming a record to review. `RecordForm.kt` is its logic in plain Kotlin. |
| `core/model` | The app's types (accounts, categories, records, budgets) in plain Kotlin. |
| `core/network` | The API with Retrofit and kotlinx.serialization (`WalletNetworkDataSource`); `AuthInterceptor` signs requests in as the app. The server's address is `rudwallet.server` in `gradle.properties`, or `-Prudwallet.server=…`. |
| `core/database` | Room: the phone's copy of the wallet. Schemas are kept in `core/database/schemas`; a new version adds a migration. |
| `core/data` | Repositories, offline first: screens read Room's flows, and `refresh` brings Room up to date from the server (`OfflineFirstWalletRepository`). `RecordRepository` adds, changes and deletes records; a new one without a connection goes to the outbox, and a change or delete to `changes` (`PendingChanges`), and `OutboxWorker` (WorkManager, Hilt) sends them when there's one. `RecordEvents` tells the app what the sheet did, for its snackbar and Undo. `ActivityRepository` keeps the records to review, searches every month, and changes many records at once (`/api/transactions/bulk`). `ImportRepository` reads a picked file and previews and runs imports; `ic/IcCards.kt` reads transit IC cards (`IcCardReader`) and keeps one tapped to the phone for the card page. `AccountRepository` counts an account and saves the card stack's order (`/api/accounts/order`, on the phone at once). `InsightsRepository` asks for stats (the server's totals over any period, which the phone can't work out: its last answer for each of the 96 most recent periods is kept in Room's `answers` table as JSON, so a period seen before shows at once, offline too, while it's asked again) and saves budgets (on the server, then in Room). `SettingsRepository` changes the currency, accounts and categories on the server, then fetches the wallet again. `UserRepository` knows who's signed in (`/api/me`, kept in DataStore for offline), signs out (sending the outbox first) and deletes the account; `SessionEvents` tells the app (a deleted account says so on the sign-in page). `notify/` keeps payment notifications until the server has them (`PaymentNotificationsWorker`), and `widget/` the widgets' summary. `UpdateRepository` offers newer builds. |
| `core/datastore` | The session (`EncryptedSessionStore`: the token sealed with an Android Keystore key, AES-GCM; a token from the build with the web view, in Capacitor's preferences, is moved there once) and the user's preferences (DataStore). |
| `core/designsystem` | RudWallet on Material 3: the colours (`theme/Theme.kt`, the same tokens as `web/src/styles.css`, including `chart` for charts' one series), Inter (`res/font`, converted from `web/src/fonts` by `android/fonts.py`), the line icons, and the pieces every page is built from, so pages look alike: `WalletTopBar` (its way back is always "Back"), `WalletPanel`, `WalletListItem` (rows: 40dp `ListLeadingSize` icon or `IconTile`, 15sp headline, small muted line under it, figures at the end), `SectionHeader` (over a group) and `FieldLabel` (over a field), `StatFigure`, `Notice`, `ProblemMessage` (with Try again), `EmptyState` and `PageLoading`. A page uses these rather than drawing its own. |
| `core/ui` | Pieces that know the models: `MoneyFormat` (money, compact amounts for axes, dates and date ranges in the app's language), `ServerText` (the server's English messages in Japanese: the website's table, which `ServerTextTest` keeps the same), `AccountCard`, `CategoryIcon`, the record list. |
| `core/common`, `core/testing` | Dispatchers and the clock, injected; fakes and a sample wallet for tests. |

Build setup: versions in `gradle/libs.versions.toml`, shared module setup in `build-logic` (convention plugins `rudwallet.android.*`). Release builds are shrunk with R8 (`app/proguard-rules.pro`; the libraries bring their own rules). Strings are resources, in English and Japanese (`values-ja`), and the app's language is Android's per-app language: the system's app settings, or Settings › Language.

**Tests** run on the JVM: `./gradlew testDebugUnitTest` in `android/`. ViewModels against fake repositories (`core/testing`), the repository against an in-memory database, the API's JSON and sign-in against a mock server, navigation, and screenshots of the screens with Robolectric and Roborazzi (light, dark, Japanese) in each module's `build/outputs/roborazzi` with `-Proborazzi.test.record=true`. CI runs them in the `android` job, runs Android Lint on the native modules (`./gradlew lintNative`), builds a release (to check R8), and keeps the screenshots as the `native-screenshots` artifact. `./verify.sh` doesn't run them: it tests the server and the website.

Signing in is native (`feature/signin`). The app follows the session token (`SessionStore`), showing the sign-in page when it goes and Wallet when it comes, and empties its database on signing out.

To add a page: add its `feature/*` module with a route, open its paths in `RudWalletAppState.openPath` (the widgets and pages link by the website's paths, e.g. `records?account=3`), and make it its tab's route if it's a tab.

## Starting up, and working offline

The splash screen (`styles.xml`, Android 12's, back-ported) stays up until the session is known, 3 seconds at most. Wallet opens on what's in the database at once and asks the server meanwhile; offline, it shows what it has, and pulling down to refresh says the server can't be reached. Insights and recurring payments do the same with the server's last answers (`answers`).

A record added in the record sheet without a connection goes to the outbox (Room's `outbox` table) with a `client_id`, and shows at once in the lists with **Not sent yet**, counted in its account's balance. `OutboxWorker` sends what's waiting, oldest first, as soon as there's a connection, even if the app was closed since; sending one twice adds it once. Until it's sent it can be changed or deleted on the phone. One the server refuses stays with **Couldn't send** until it's changed or deleted. Signing out empties the database, the outbox with it.

Changing or deleting a record the server has, and changing many at once (Activity), work the same way without a connection: the change goes to Room's `changes` table (`PendingChanges` in `core/data`) with each record it touches as it was and as it is after, and `OutboxWorker` sends the changes in the order they were made, after the outbox. Meanwhile the lists, the records to review and the balances show the records as the changes leave them, marked **Not sent yet**, over whatever a refresh brings (`Overlay`). While any change is waiting, new ones wait behind it, so the server gets them in order. A record changed twice before it went sends the last change; Undo of a delete that hasn't gone simply keeps the record. A change the server refuses stays with **Couldn't send** on its record until it's changed again or deleted; a change to many at once that's refused is dropped, and the server's records come back with the next refresh. Once changes have gone, the wallet is fetched again for the balances, which the server works out. A record the phone doesn't have (one found by searching every month) still needs a connection to change.

Haptics mark moments, not every touch (`Haptics`, in `core/designsystem`): a number pad key feels like the phone's keyboard (`KEYBOARD_TAP`); picking a category, an account or expense/income is a light tick (`SEGMENT_TICK`, `CLOCK_TICK` before Android 14); a swipe passing the point where letting go acts is a detent (`GESTURE_THRESHOLD_ACTIVATE`); something saved or confirmed is `CONFIRM`; something refused, such as saving without an amount, is `REJECT` (both from Android 11, with the nearest older feedback before). Opening pages and rows doesn't buzz. All follow the system's touch feedback setting and need no permission; taps closer than 35 ms apart are merged, so fast typing doesn't run into a buzz.

## How the app signs in

The app signs in with a bearer token rather than the website's cookie: it sends `X-Wallet-Client` when signing in, keeps the token it gets back (`EncryptedSessionStore`), and sends it with every request (`AuthInterceptor`). App sessions last a year. `internal/account/app.go` explains the server's side. (Builds before the native app ran the website in Capacitor at `https://localhost`, which the server still allows, for phones not updated yet.)

**Sign in with Google.** Google refuses sign-in inside an app's own views, so the app opens the phone's browser (a Custom Tab) at `/api/auth/google`. When Google sends the browser back, the server sends it on to `com.rudnam.wallet://auth?code=…`, which Android hands to the app; the app trades the code, with a secret only it knows, for a session token. This needs `ANDROID_PACKAGE` on the server (it names the app to return to) and nothing new in Google's console: the redirect address is the same as for the web.

## Home screen widgets

Three widgets, in `app/src/main/kotlin/com/rudnam/wallet/widget` (RemoteViews, drawn from `res/layout/widget_*.xml`):

- **This month**: what Wallet's month line says: spent this month, the meter of the budget for all expenses, and what a day can take to stay within it (or how far over it is; the total balance if there's no such budget), and how many payments there are to check. Its plus opens the new record form. One row tall, it shows the figure (red when over budget), payments to check and the meter, with "Spent this month" above when the row is 80dp or taller; a tap opens the app.
- **Budgets**: each monthly budget with a meter, as many as the widget is tall enough for. Meters turn orange at 80% and red when over, as in the app.
- **New record**: one tap opens the new record form.

They read `GET /api/widget` with the app's session (`WidgetSummaries` in `core/data`, through `WidgetsWorker`), so they work once the app is signed in, and say so when it isn't. Taps open the app at a page through `com.rudnam.wallet://open/<page>`. They update about every 30 minutes (Android's minimum for `updatePeriodMillis`), whenever the app goes to the background, and on sign-in and sign-out; offline, they keep the last figures.

## Payment notifications

`app/src/main/kotlin/com/rudnam/wallet/notify` reads PayPay's, Google Wallet's and Vpass's (三井住友カード's ご利用のお知らせ, which the user turns on in Vpass's ご利用通知サービス) payment notifications. The user turns it on in Settings › Payment notifications, which opens Android's notification access page; until then Android doesn't run it.

- `PaymentListener` is a `NotificationListenerService`. It sees every notification but keeps only those from the apps in `PAYMENT_APPS` (`core/data`'s `notify`: Google Wallet, PayPay and Vpass), so nothing else leaves the phone. To add an app, add its package there and a rule in `internal/notify/parse.go`.
- `PaymentNotificationOutbox` keeps them in SharedPreferences and `PaymentNotificationsWorker` (WorkManager) sends them to `POST /api/notifications` with the app's session, as soon as there's a connection, and after signing in (up to 7 days, 200 notifications). Sending one twice is harmless.
- The server reads the text (so a change in an app's wording needs only a server deploy) and records each payment once: a notification sent again is recognised by its app and time, a payment already recorded from an import or by hand is matched, not added, and so is PayPay's 支払いが完了しました when its 支払いを受け付けました came first.
- If notification access goes off after notifications have reached the server (a reinstall wipes it, e.g. moving between the wallet.rudnam.com APK and Play, which are signed with different keys), Wallet shows "Payments aren't being recorded" with **Turn on**, which opens Android's switch. It's checked each time Wallet comes into view (`core/ui`'s `NotificationAccess.kt`, shared with Settings). Notifications that arrived while it was off are gone, unless still in the notification shade.
- With the app closed, `AccessWatch` (`notify/AccessWatch.kt`, WorkManager every 6 hours) notices access going off after the listener had connected, and posts one notification ("Payments aren't being recorded", opening Settings › Payment notifications) until it's back. On Android 13+ that needs permission to post notifications, which Payment notifications asks for (**Allow notifications**) once access is on. A reinstall wipes what it remembers, so that case is Wallet's card.
- An APK installed outside the Play Store gets *restricted settings* on Android 13+: the notification access switch is greyed out until App info › ⋮ › Allow restricted settings.

## Transit IC cards

The card page (`feature/imports`, `CardScreen.kt`) reads a Suica, PASMO, ICOCA or other transit IC card held to the back of the phone: **Read a card** turns on Android's reader mode while it waits. Tapping a card to the phone while RudWallet isn't reading one also works: the manifest's `TECH_DISCOVERED` filter (`res/xml/nfc_tech_filter.xml`, NFC-F) makes Android offer RudWallet for the card, `MainActivity` reads it from that intent at once, while it's still there, and opens the card page: the balance, read from the card itself so it shows at once, the latest entries, and a button to import what's new (in one tap for a card imported before, else through the import's review). The card is FeliCa (NFC-F): `IcCardReader` (`core/data`) polls for system code `0003`, reads the history service `090F` one block at a time without a key, and sends the blocks to the server in hex. The server decodes them (`internal/wallet/importic.go`) and names stations and bus companies from the lists in `internal/wallet/icstations/`, so fixing either needs no new app build.

- The card keeps only its last ~20 entries, and no amounts: each is the change from the balance before it, so the oldest entry read only starts the history.
- The phone can't read its own Mobile Suica. A physical card only.
- NFC is optional in the manifest (`android.hardware.nfc`, `required="false"`), so phones without it still install the app; the section then says it needs NFC.
- The native side is tested on the JVM (`ImportsViewModelTest`, and decoding a card's newest entry in `ImportTest`); the server's import in `internal/server/iccard_test.go`. The website only says the import needs the app.

## Icons

`web/public/icon.svg` (full bleed) and `favicon.svg` (rounded) are the source. `./android/icons.sh` redraws every PNG from them: the web icons, `store_icon.png`, and the launcher icons for Android 7 and older in `app/src/main/res/mipmap-*`. `./android/icons.sh` also draws `web/public/favicon.ico` and, on Android 8+, the adaptive icon's foreground: the wallet without its tile, as bitmaps in `mipmap-*/ic_launcher_foreground.png` (a vector can't draw the leather's grain or soft shadows). `mipmap-anydpi-v26/ic_launcher.xml` puts it on the tile's cream (`drawable/ic_launcher_gradient.xml`), with a one-colour vector (`drawable/ic_launcher_monochrome.xml`) for themed icons. The splash screen shows the same foreground on the cream (`values/styles.xml`).
