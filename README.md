# Balance

**Balance** (called RudWallet until December 2026; the repository, code and
Android package `com.rudnam.wallet` keep their old names) tracks your money: accounts, categories, records, budgets, a
monthly overview, stats over any period with trends, and recurring payments
(subscriptions and bills, found in your records) for a better estimate of
where the month is heading. In the Android app,
PayPay's, Google Wallet's and Vpass's (三井住友カード) payment notifications become records for you:
each one waits under *To review* with the shop, amount and time filled in.
Confirming one teaches it the shop's category and the card's account, and a
payment you already typed in is matched rather than counted twice. Claude can
connect over MCP to sort records and answer questions about spending. PayPay's
transaction history (CSV, from the PayPay app), MUFG and PayPay Bank
statements, records exported from BudgetBakers' Wallet app (CSV) and, held to the phone, a transit
IC card's last entries (Suica, PASMO, ICOCA…) can be imported.

A Go API, a React frontend, and SQLite, shipped as one Docker image.

- **Backend:** Go, standard library plus an SQLite driver (`modernc.org/sqlite`, pure Go, so the binary stays static) and `golang.org/x/text`, for MUFG's Shift_JIS statements. The account tables' queries are plain SQL in `internal/account/queries.sql`, turned into typed Go by [sqlc](https://sqlc.dev); the other features keep their SQL in their stores.
- **Frontend:** React + TypeScript, bundled by Vite and embedded in the Go binary. Installable as a PWA.
- **Database:** SQLite, in WAL mode, in the file `/data/app.db` on the app's volume; in production, Litestream on the host streams every change to S3. Migrations are embedded SQL files, applied on startup.
- **Packaging:** one small, non-root Docker image (under 20 MB) with no shell.
- **Android:** a native app (Kotlin, Jetpack Compose, Material 3), with home screen widgets (this month, budgets, and a New record button) and a reader for PayPay's, Google Wallet's and Vpass's payment notifications (see [android/README.md](android/README.md)).

## Quick start

You need Docker. Node is only needed for frontend hot reload.

```sh
cp .env.example .env            # the defaults run it on this machine only
docker compose up -d --build    # http://localhost:8080 (the app is at /app/)
```

## The three commands

| Command | What it does | When |
|---|---|---|
| `./verify.sh` | Go vet, Go unit and integration tests, and browser tests, in throwaway containers | Before every commit or deploy. CI runs it too. |
| `./preview.sh` | Builds the working tree (or `--ref <branch>`) and runs it privately at http://localhost:8081 with a fresh database of sample data | To **see** a change, e.g. what an AI just did, before deploying it |
| `docker compose up -d --build` | Builds and (re)starts the local stack at http://localhost:8080 | To use it on this machine |

### Previewing a change before you deploy it

```sh
./preview.sh                          # what's in the working tree right now
./preview.sh --ref ai/new-feature     # a branch, without checking it out
./preview.sh --restore app.db        # with a copy of production data (see Production)
./preview.sh down                     # stop it and delete its data
PREVIEW_MINUTES=0 ./preview.sh        # keep it until `down` (default: it stops after 120 minutes)
```

Sign in as `preview@example.com` / `preview-password`. A fresh preview comes with six months of sample records, accounts and budgets (`e2e/seed`) and a few payment notifications to review. The preview runs exactly the image production would run, in its own Compose project with its own database, so it cannot touch the live app or its data. `/healthz` shows which version you are looking at. It cleans up after itself: it stops, data and all, after two hours, when the pull request for its branch is merged or closed (if `gh` is signed in), or when the Claude Code session in that folder ends. `verify.sh` tears its stack down when it exits, and clears what a killed run left before it starts.

You can also skip running anything: `./verify.sh` saves screenshots of the main screens at phone and desktop width in `e2e/test-results/`, and CI attaches them to every push and pull request as the `e2e-results` artifact, kept for a week.

### Frontend hot reload

With the local stack running (Quick start), start Vite's dev server. It forwards `/api` to `localhost:8080`:

```sh
cd web && npm install && npm run dev  # http://localhost:5173 (the introduction page is /landing.html)
```

After Go changes, run `docker compose up -d --build` again.

## Production

https://wallet.rudnam.com runs on AWS: one EC2 instance behind CloudFront, shared with the other rudnam apps. The infrastructure, backups and server access are in [rudnam/rudnam-infra](https://github.com/rudnam/rudnam-infra).

- **Deploy:** push to `main`. CI (`.github/workflows/ci.yml`) runs `./verify.sh`, builds the image, pushes it to ECR and starts it on the instance with `deploy/aws.yml`. A failed check stops the deploy.
- **Roll back:** Actions → CI → **Run workflow** on `main`, with the full SHA of an earlier commit. It reuses that commit's image, or rebuilds it.
- **Settings and secrets:** the production `.env` is the SSM parameter `/rudnam/wallet-app/env`, not a file in this repo. To change one, update the parameter and redeploy (rudnam-infra README, "App secrets").
- **Backups:** Litestream on the host streams the database to S3 as it changes (30 days of history, restore-tested every night), and the disk is snapshotted daily (7 days). `litestream restore` gives an `app.db` (rudnam-infra README), and `./preview.sh --restore app.db` runs a change against it.
- **Migrations** run on startup and only go forward, and a deploy briefly runs the old and new versions side by side. So every migration must keep the previous release working: adding a table, a nullable column or a column with a default is safe; renaming or dropping a column takes two releases (stop using it, then drop it). Don't roll back past a commit that changed the schema.

## Contributing

1. Fork the repository (or branch, if you have write access) and run it locally (Quick start).
2. Make the change, following `AGENTS.md` (it applies to people too).
3. Run `./verify.sh` until it prints `VERIFY PASSED`, and look at the change with `./preview.sh`.
4. Open a pull request against `main`. CI runs the same checks and attaches screenshots; nothing deploys until it is merged.

You never need production credentials: pull requests, including ones from forks, run without them.

## Configuration

All settings are environment variables (read in `internal/config`).

| Variable | Default | Meaning |
|---|---|---|
| `DATABASE_PATH` | `/data/app.db` | The SQLite database file. Keep the default in production: the host's backups expect it there. |
| `ADDR` | `:8080` | Listen address |
| `LOG_LEVEL` | `info` | `debug`, `info`, `warn` or `error`. Logs are JSON on stdout. |
| `COOKIE_SECURE` | `true` | Send the session cookie over HTTPS only. Set `false` only for local http. |
| `TRUST_PROXY` | `false` | Read the client IP from the last `X-Forwarded-For` entry, which the reverse proxy adds. Enable only when the app is reachable solely through that proxy. `docker-compose.yml` enables it; `deploy/local.yml` turns it off. |
| `PUBLIC_ORIGIN` | empty | The site's public address, e.g. `https://app.example.com`. Accepted by the CSRF check even if a proxy changes `Host`, and named as the issuer when MCP clients sign in. |
| `ALLOW_SIGNUP` | `true` | Set `false` to stop new accounts being created. |
| `DEMO` | as `ALLOW_SIGNUP` | Offer "Try the demo": each visitor gets a throwaway account with six months of sample data in their language, without signing up. It has no password, can't make access tokens, and is deleted when they end it or after a day. |
| `AUTH_RATE_LIMIT` | `10` | Sign-in and sign-up attempts per minute per client: an IPv4 address, or an IPv6 /64, since one connection usually has all of it. |
| `ANDROID_PACKAGE`, `ANDROID_CERT_FINGERPRINTS` | empty | The Android app's package, which Sign in with Google in the app returns to, and its signing keys, published in `/.well-known/assetlinks.json`. See [android/README.md](android/README.md). |
| `ANDROID_APK` | empty | Path of the Android app's APK. While the file exists, the server offers it at `/download/wallet.apk` (and in `GET /api/downloads`), where copies of the app installed from it get their updates; the introduction page links to Google Play instead. `docker-compose.yml` sets `/downloads/wallet.apk`, mounted from `downloads/`, which `./android/build.sh` fills. |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | empty | Show "Continue with Google" on the sign-in page. Needs `PUBLIC_ORIGIN`. See [Sign in with Google](#sign-in-with-google). |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM` | empty, `587` | Email a link to confirm each new account's address, and links to reset forgotten passwords (port 587 with STARTTLS, or 465). `MAIL_FROM` is e.g. `Balance <no-reply@example.com>`. Needs `PUBLIC_ORIGIN`. Without these, nobody is asked to confirm. |

### Sign in with Google

1. In the [Google Cloud console](https://console.cloud.google.com/apis/credentials), create a project, set up the OAuth consent screen (External; it asks only for the email address, so Google doesn't need to verify the app), then create an **OAuth client ID** of type *Web application*.
2. Add the authorized redirect URI `https://<your domain>/api/auth/google/callback`, the same origin as `PUBLIC_ORIGIN`.
3. Put the client ID and secret in `.env` as `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`, and redeploy.

A Google sign-in uses the account with the same email if there is one. If that account's email was never confirmed, its password stops working, its other sessions end and its AI assistants (MCP) are disconnected, because whoever set the password never proved they own the address.

### Confirming email addresses

With the `SMTP_*` settings, new accounts get an email with a link, and the app shows a reminder until it's opened. People can keep using the app meanwhile. Signing in with Google counts as confirmed. Any SMTP provider works (Resend, Amazon SES, Postmark, or a Gmail account with an app password). The email is in Japanese for someone using the app in Japanese.

The same settings turn on **Forgot your password?** on the sign-in page: it emails a link that works once, for an hour, to choose a new password, which signs out every other session and disconnects AI assistants (MCP), to be connected again.

## How the code is organized

The code is split by **feature**: each one owns its SQL, HTTP handlers and page. The layers underneath are shared and small.

| Path | What it does |
|---|---|
| `cmd/server/` | Entry point: loads config, connects, migrates, serves, and shuts down cleanly on `SIGTERM`. |
| `internal/config/` | Reads and validates every setting from the environment. |
| `internal/db/` | Opens the SQLite database, migrations (`migrations/*.sql`, embedded), shared errors, and helpers for SQL that SQLite and PostgreSQL share: `db.Now()` (timestamps are stored as UTC), `db.Day()`, `db.In()`, and `db.JSONList()`/`db.ScanJSON()` (see [Writing SQL](#writing-sql)). |
| `internal/httpx/` | HTTP plumbing every feature shares: handlers that return errors, JSON in and out, middleware (security headers, CSRF origin check, logging, panic recovery), rate limiting. |
| `internal/account/` | Feature: sign-up, sign-in (password or Google), sessions, email confirmation, password reset, account deletion, and the `RequireUser` middleware. |
| `internal/mailer/` | Sends the app's own emails over SMTP. |
| `internal/wallet/` | Feature: accounts, categories, records (deleted ones kept a day so they can be restored), budgets, settings (the currencies a wallet can be in, and guessing one from `Accept-Language`, in `currencies.go`), reconciling an account's balance, the PayPay, MUFG and PayPay Bank (`importmufg.go`, the import both banks' statements share, and `importpaypaybank.go`), Vpass (`importvpass.go`) and BudgetBakers CSV imports, any bank's or card's CSV file, read by a format the user sets up once (`importbank.go`), and transit IC cards read by the phone (`importic.go`, naming stations and bus companies from the lists in `icstations/`). Every import finds rows already there the same way (`dedup.go`) and keeps what it did for history and undo (`imports.go`). |
| `internal/notify/` | Feature: payment notifications the Android app sends, read into records: PayPay (payments, charges into the balance, and withdrawals to the bank as transfers, the last two always on the balance's own account, learned apart from where PayPay payments go, whose bank account is learned once the user confirms one), Google Wallet and Vpass by built-in code (`parse.go`); any other app the user adds by what they taught Balance of it (`templates.go`), else by general rules whose records always wait for review (`anyapp.go`; `amount.go` reads amounts as Google Wallet writes them in any language and currency, a shared sign such as `$` meaning the wallet's own currency). A payment already recorded from an import or by hand is matched, not added. |
| `internal/mcp/` | Feature: the MCP server at `/mcp`, so Claude (as a connector, Claude Desktop or Claude Code) and other MCP clients can read and tidy a user's records, with access tokens made in Settings or got by signing in (OAuth 2.1, `oauth.go`). |
| `internal/recurring/` | Feature: recurring payments (subscriptions, bills, income), and with them one-off upcoming payments (`upcoming.go`: a card's bill, a planned transfer; each account's balance after what's to come). Each names the texts its records carry; its payments, next due date and what it should cost are worked out from the records when asked, so records added any way count. `detect.go` finds recurring payments in the records to suggest; `schedule.go` works out what they still take from the month, for the month's estimate. |
| `internal/widget/` | Feature: the month summary the Android home screen widgets draw. |
| `internal/demo/`, `internal/sample/` | Feature: the demo. `sample` makes months of believable records, accounts and budgets in English or Japanese; `demo` fills a visitor's demo wallet with them. The demo account itself is `internal/account/demo.go`. `e2e/seed` fills the preview account with the same sample (`-lang ja` for Japanese). |
| `internal/server/` | Wires the features into one handler; serves the introduction page at `/` and the web app at `/app/`. Its tests run the whole API against a real database (a fresh SQLite file per test). |
| `internal/testdb/` | Gives each test an empty, migrated database file of its own, so plain `go test ./...` runs every test. |
| `web/landing.html`, `web/src/landing.*` | The introduction page at `/`: plain HTML in the app's styles. It sends links meant for the app (`/#/records`, `/?email=…`) and installs from before the app moved on to `/app/`. |
| `web/privacy.html`, `web/delete-account.html`, `web/src/legal.*` | The privacy policy at `/privacy` and how to delete an account at `/delete-account` (with `#data` for deleting data only), in English and Japanese. The Play Store listing links to both, so keep them true to what the app collects and what deleting removes. |
| `web/src/` | The React app (`web/index.html`, served at `/app/`): `api.ts` (typed API client), `App.tsx` (sign-in gate and navigation), `wallet.tsx` (shared accounts and categories), `outbox.ts` (records added offline, sent later), `components/`, and `features/<name>/` pages. |
| `web/src/i18n.tsx`, `language.ts`, `locales/ja.ts` | English and Japanese. Text is written in English and passed through `t()`; `locales/ja.ts` has each one in Japanese, and a missing entry fails the type check. The language is the device's unless picked in Settings › Language or on the sign-in screen (kept in the browser). Server messages are translated in `locales/ja.ts` too. |
| `android/` | The Android app: native modules (`app`, `core/*`, `feature/*`; Kotlin, Compose, Hilt, Room), widgets and payment notifications. See [android/README.md](android/README.md). |
| `e2e/` | Playwright browser tests, and the throwaway stack that `verify.sh` and `preview.sh` use. |
| `deploy/` | Where the app runs: `local.yml` (this machine) and `aws.yml` (production). |

### Adding a feature

Follow `internal/wallet` or `internal/notify`; a feature is about five files:

1. `internal/db/migrations/00N_<name>.sql`: the tables, numbered one above the highest. Never edit a migration that has been deployed, and never reuse a number: a database that ran it would skip the new file (`002`–`027` were PostgreSQL's). Give an `id INTEGER PRIMARY KEY` `AUTOINCREMENT` (a test checks), or SQLite gives a deleted row's id to the next one.
2. `internal/<name>/<name>.go`: a `Store` (all the SQL, every query scoped by user, written as in [Writing SQL](#writing-sql)) and a `Handler` with `Register(mux, requireUser)`. Handlers return errors: `httpx.Errorf(404, "...")` reaches the user, and anything else becomes a logged 500.
3. One line in `internal/server/server.go` to register it.
4. `internal/server/<name>_test.go`: API tests against the real database.
5. `web/src/api.ts` (types and calls), `web/src/features/<name>/` (the page), and `e2e/tests/<name>.spec.js` (a browser test).


### Writing SQL

Queries stay in SQL that SQLite and PostgreSQL share, as far as they can, so if the app ever outgrows one server it moves to PostgreSQL with new migrations and a data copy, not new queries:

- **Parameters are numbered**, `$1`, `$2`, in the stores, and `sqlc.arg(name)` in `queries.sql`. A list is one parameter, `IN (SELECT value FROM json_each($1))` with `db.JSONList(values)`, never `= ANY($1)`.
- **Times come from Go.** Pass `db.Now()` (UTC) or a time computed from it, instead of `now()`, intervals or time-zone math in SQL. Every time is stored as UTC text (the driver converts), so they sort and compare correctly. A recurring payment's `start_date` is `YYYY-MM-DD` text: write it with `db.Day(t)`. To find the record nearest a time, order by `abs(julianday(at) - julianday($n))`.
- **Lists a query filters on get their own table**, not a JSON or array column: SQLite can't index inside JSON. A record's tags are rows of `transaction_tags`, in order by `position`; read them with `withTags` and write them with `setTags` (`internal/wallet/tags.go`). JSON text (`json_each` in SQL, `db.ScanJSON` in Go) is fine for lists read whole: a deleted record's tags and ids, a recurring payment's `matches`, `mcp_clients.redirect_uris`.
- **Text search** is `lower(x) LIKE lower($n) ESCAPE '\'`, with `%`, `_` and `\` escaped in the pattern. `lower()` is Go's `strings.ToLower` (internal/db): SQLite's own changes only A–Z.
- **No data-modifying `WITH`, `FOR UPDATE` or `::` casts.** Use two statements in one transaction, or `RETURNING`. An updated or deleted table's alias needs `AS` (`UPDATE wallet_accounts AS a … FROM …`).
- **One writer at a time.** Each transaction starts with `BEGIN IMMEDIATE` (internal/db), so a write transaction holds the lock from its first statement, which is what `FOR UPDATE` did; keep them short.

## API

| Method | Path | Auth | Returns |
|---|---|---|---|
| POST | `/api/signup`, `/api/login` | – | `{email}` and a session cookie. Body `{email, password}`. |
| POST | `/api/logout` | – | `204`. Ending a demo deletes it. |
| GET | `/api/me` | user | `{email, has_password, confirm_email, demo}` |
| DELETE | `/api/me` | user | `204`. Deletes the account and all its data. Body `{password}`, or `{email}` for accounts without a password. |
| GET | `/api/auth/options` | – | `{google, demo, reset}`: which ways to sign in exist, whether visitors can try a demo, and whether a forgotten password can be reset by email |
| POST | `/api/demo` | – | Body `{tz}` (the visitor's time zone). Signs in to a new demo account filled with sample data, named in the `Accept-Language` language; `201` with `/api/me`'s answer. Only when `DEMO` is on; rate-limited like sign-up. |
| GET | `/api/auth/google`, `/api/auth/google/callback` | – | Sign in with Google (redirects) |
| GET | `/api/verify-email?token=` | – | The link in a confirmation email; redirects to the app |
| POST | `/api/verify-email` | user | `204`. Sends the confirmation email again. |
| POST | `/api/password/forgot` | – | Body `{email}`. `204` whether or not an account uses it; if one does, a link to `/app/#/reset?token=…` is emailed (at most one a minute). `404` without the `SMTP_*` settings. Rate-limited like sign-in. |
| POST | `/api/password/reset` | – | Body `{token, password}`, the token from that link (single use, an hour). Sets the password, confirms the email, ends every other session, deletes every MCP token and signs in: returns `/api/me`'s answer, like sign-in. `400` if the link expired or was used. |
| GET | `/api/wallet` | user | `{settings, accounts, categories, review_count, set_aside_count}` (`set_aside_count`: possible duplicates set aside, below). Creates default categories and a Cash account on first call, named in Japanese when `Accept-Language` prefers `ja`, in the currency of the country `Accept-Language` names (`en-PH` is PHP; a language spoken in one currency's country decides without one; else USD; with no header, JPY). `settings.currency_chosen` is false until the user chooses it (or adds a record): the apps ask then. |
| PUT | `/api/settings` | user | `{currency, auto_confirm, default_account_id}`. The currency is fixed once records exist (`409`). Saving sets `currency_chosen`. |
| POST, PUT, DELETE | `/api/accounts[/{id}]` | user | Accounts: `{name, kind, initial_balance, color, archived}` |
| PUT | `/api/accounts/order` | user | `{ids}`: the accounts in a new order, the first first (Wallet's card stack, front to back; and the account payments go to when none is set). Accounts not listed keep their order behind them. `204`; `404` if one isn't the user's |
| POST | `/api/accounts/{id}/reconcile` | user | `{balance, category_id?}`: what the account really holds (e.g. cash counted). The difference from the app's balance becomes one record: an expense if less (in Other, unless a category is given), income if more. `201 {transaction}`, or `200 {transaction: null}` when it already matches |
| POST, PUT, DELETE | `/api/categories[/{id}]` | user | Categories: `{name, kind, icon, color, parent_id}`. `parent_id` puts a category under a main category of the same kind (one level deep); null makes it a main one, and a PUT without it leaves it where it is. Deleting a main category makes its subcategories main ones. Stats and records stay per category: apps add subcategories into their main one. |
| GET | `/api/categories/missing` | user | The default categories the user doesn't have (added since they signed up, or deleted), to add with POST. A default subcategory comes with `parent_id`, the user's main category it goes under, and is left out until they have that main category. |
| GET | `/api/categories/regroup` | user | Moves that put the user's categories where new wallets have them (a wallet from an older layout: Groceries beside Food & Drinks, Phone & Internet under Housing), each category with `parent_id`, the user's main category it would go under. A category goes under a main category of its kind only if it has no subcategories of its own. `?with_main=1` also lists subcategories that new wallets have as main categories (Bills & Utilities under Housing), with `parent_id` `null` |
| POST | `/api/categories/regroup` | user | Body `{ids}`: makes the moves the GET (with `with_main=1`) lists for those categories, others skipped: first those that become main categories, then those that go under one. The moved categories |
| GET, POST | `/api/categories/refresh` | user | Default categories whose name or icon isn't what a new wallet has (a wallet from before a default was renamed or given a new icon: Restaurants rather than Eating out), each with the `name` and `icon` it would get. A category is renamed only from a former name of its default, and only if the new name is free. POST `{ids}` makes the listed changes of those categories and returns them. |
| GET | `/api/transactions` | user | Records, newest first, at most 2000. Query: `from`, `to` (RFC 3339; both optional), `account_id`, `category_id` (or `none`), `with_subcategories` (`true`: `category_id`'s subcategories' records too), `q` (payee, note or tag), `tag` (ignoring case), `status`. The Records page searches with `q`, and filters by `tag`, with no dates, across every month. |
| POST, PUT, DELETE | `/api/transactions[/{id}]` | user | Records: `{kind, amount, account_id, to_account_id, category_id, occurred_at, payee, note, status, tags}`. `tags` is up to 10 tags of up to 30 characters; one the user's records already have, ignoring case, is spelled as before. Left out of an update, the record keeps its tags. A new record may carry `client_id` (up to 64 characters, e.g. a UUID): sending it again with the same one answers with the record saved the first time, so the Android app can retry records added offline. Confirming a record from a notification learns its shop and card; with `remember: false` on the update, the shop's learned category is left as it was. A deleted record is kept for a day, for restore. |
| POST | `/api/transactions/bulk` | user | Changes many records at once. Body `{ids, action}`: `delete`, `categorize` with `category_id` (`null` clears it; only records of the category's kind change, never transfers), `move` with `account_id`, `confirm` (records to review with a category and an amount, not flagged as possible duplicates; shops and cards are learned only if nothing was learned for them yet), or `tag` / `untag` with `tag` (adds it to records without it and with room for it, or takes it off). Up to 2000 IDs. `{changed, skipped}` |
| POST | `/api/transactions/restore` | user | Undoes deletes from the last day, or brings back a possible duplicate set aside (60 days). Body `{ids}`; each record comes back with its ID and is linked again to its notifications and duplicates. A duplicate set aside comes back to review, no longer flagged. One deleted with its account, or imported again since, stays gone. Up to 2000 IDs. `{restored}`, or 404 if none came back |
| GET | `/api/transactions/duplicates` | user | `{duplicates}`: payments from notifications set aside as possible duplicates (the same amount within a day of a record from another source) rather than left to review, kept 60 days, the latest first. Each is a record with `set_aside_at` and `duplicate_of`, the record it looked like (`null` if that one was deleted since). Restore brings one back. |
| GET | `/api/tags` | user | The tags on the user's records, the most used first: `[{name, count}]` |
| GET | `/api/rules` | user | What confirmed payments taught the app: `{payees: [{key, payee, category_id, records}], cards: [{source, account_id, records}]}` |
| PUT, DELETE | `/api/rules/payees` | user | Set a shop's category (body `{payee, category_id}`, returns the rule), or forget it (`?payee=`, `204`) |
| PUT, DELETE | `/api/rules/cards` | user | Move a learned card to another account (body `{source, account_id}`), or forget it (`?source=`). `204` |
| GET | `/api/stats` | user | Confirmed income and expenses over a period (transfers count as neither). Query: `from`, `to` (RFC 3339, up to 20 years apart), `tz` (IANA zone for grouping days, default `UTC`), `account_id`. `{spent, income, categories: [{category_id, kind, amount, count}], days: [{day, spent, income}]}` |
| GET, POST, PUT, DELETE | `/api/budgets[/{id}]` | user | Monthly budgets: `{name, category_id, amount}`. A main category's budget counts its subcategories. |
| GET | `/api/recurring` | user | Query `tz` (IANA zone the dates are in, default `UTC`). `{recurring, suggestions, month}`. `recurring`: the user's recurring payments `{id, name, kind, matches, amount, months, start_date, category_id, account_id, active}`, each with what its records say: `payments` (up to 12, newest first: `{transaction_id, date, amount, label, confirmed}`), `last_paid`, `estimate` (a bill: the average of its last three; else its last; else `amount`), `next_due` (a period after the last payment, or `start_date`; one more than half a period late is taken as skipped) and `late`. A record is a payment of one when its payee (or, without one, its note) contains one of `matches` (ignoring case and full-width letters), it's of the kind (income or expense), and its amount is within half to twice `amount` (a bill: a fifth to five times). `suggestions`: recurring payments found in the last 400 days' records and not tracked or dismissed: `{key, name, kind, matches, amount, months, start_date, category_id, account_id, payments}`, ready to POST. `month`: what active subscriptions and bills do to the month going on: `{start, end, paid, upcoming, due: [{id, name, date, amount, late}]}`, `paid` their confirmed payments this month, `upcoming` what's still expected (and payments to review). The month's spending is heading for (spent − `paid`) ÷ days so far × days in the month + `paid` + `upcoming` |
| POST, PUT, DELETE | `/api/recurring[/{id}]` | user | Recurring payments: `{name, kind, matches, amount, months, start_date, category_id, account_id, active}`. `kind`: `subscription`, `bill` or `income`; `months`: `1`, `2`, `3`, `6` or `12` (default 1); `matches`: up to 10 texts (default: the name); `start_date` (`YYYY-MM-DD`): when it's due if it has no payments yet (default today); `active` (default true): false for one that stopped. The category must be of the kind's kind (income for `income`). Up to 100 |
| POST | `/api/recurring/dismiss` | user | Body `{key}`, a suggestion's: it isn't suggested again. `204` |
| GET | `/api/upcoming` | user | Query `tz` (as `/api/recurring`). `{upcoming, soon}`. `upcoming`: what the user expects to pay or be paid, by date: one-off payments (below; still to pay, or paid within the last week) and each active recurring payment's next within 62 days. Each `{id, type, name, kind, months, amount, due_date, account_id, to_account_id, category_id, note, status, transaction_id, balance_after, short}`: `type` `one_off` or `recurring` (whose `id` it is); `kind` the record it will be (`transfer`, `expense`, `income`); `months` `0` for a one-off; `amount` a recurring payment's estimate; `status` `due`, `late` or `paid`; `transaction_id` the record that paid a one-off (one of its kind, amount and accounts within 10 days of its date, found when asked and kept); `balance_after` the account's balance after this and every payment before it, and `short` when that's below zero in an account that isn't a credit card. `soon`: what goes out in the next 14 days, for Wallet's one line: `{count, total, until, short, short_account_id}` |
| POST, PUT, DELETE | `/api/upcoming[/{id}]` | user | One-off upcoming payments: `{name, kind, amount, due_date, account_id, to_account_id, category_id, note}`. `kind` defaults to `transfer` with `to_account_id` (e.g. a bank account paying a card's bill), else `expense`; a transfer's `name` defaults to the account it goes to. A change forgets the record that paid it. Up to 200 still to pay. Repeating ones are `/api/recurring` |
| POST | `/api/import/budgetbakers?preview=1` | user | Body: the CSV (`text/csv`), or the import's JSON with choices. `{records, from, to, accounts, categories, new_categories, problems, new, duplicates, matched, file_rows}`: each account with a suggested account, each category with a suggested one of the user's (`category_id`) or a new one (`new_name`); `new_categories` are the missing defaults. `new`, `duplicates`, `matched` and `file_rows` (each row: `occurred_at, kind, amount, payee, note, account, to_account, status`) are what importing with the choices sent (or the suggested accounts) does: the import run and rolled back |
| POST | `/api/import/budgetbakers` | user | Body: the CSV (`text/csv`; accounts and categories matched by name, created when missing), or JSON `{csv, accounts: [{name, account_id, new_name}], categories: [{name, kind, category_id, new_name}]}` with the choices from the preview (an account with `account_id` `0` and a `new_name` goes to the user's account by that name, ignoring case, created when missing). Each account's choice is remembered, and the next preview suggests it. Rows imported before are found by key (`bb:…`, from the row's columns) or, edited in BudgetBakers since, by kind, amount, accounts and time (`duplicates`); a row already recorded another way (same kind, amount and accounts, a day either side) is `matched`. `{imported, duplicates, matched, accounts_created, categories_created, problems, batch_id, file_rows}` |
| POST | `/api/import/mufg?preview=1` | user | Body: MUFG's 入出金明細 CSV (`text/csv`, Shift_JIS as downloaded, or UTF-8). The dry run: `{records, new, accounts, categories, new_categories, rows, balance}`: an account for each role (`bank`, `cash`, `paypay-card`, `smbc-card`, `paypay`) with `candidates` that also fit, a category for each payee, how each row would be recorded (`status`: `new`, `imported`, or `matched` with `matched_id`), and `balance`, the bank account after the import against the statement's last 差引残高 (`difference`, `misplaced`, `suggested_initial_balance`). `400` if the balances don't add up (rows missing or edited) |
| POST | `/api/import/mufg` | user | JSON `{csv, accounts: [{name: <role>, account_id, new_name}], categories: [{name, kind, category_id, new_name}], match_balance}` (`0`, or left out: the suggestion; `0` with `new_name`: the account by that name, created when missing), or the CSV alone (`?match_balance=1`). With `match_balance`, the bank account's starting balance is changed so its balance matches the statement's last 差引残高, except for rows already recorded in another account (`balance.misplaced`), which are left to move; `balance.adjusted` is the change. Each row is keyed (`import_key` `mufg:…`), so overlapping statements add each row once; a row already recorded another way (same kind, amount and counterpart account, a day either side) is matched instead. Rows no rule knows are recorded without a category. Choices are remembered. Returns the import result with `rows` and `balance` |
| POST | `/api/import/paypaybank?preview=1` | user | Body: PayPay Bank's 入出金明細 CSV (`text/csv`, Shift_JIS as downloaded, or UTF-8): each row's date and time in six columns (操作日(年)…操作時刻(秒)), 摘要, お支払金額, お預り金額 and 残高. Answers as `/api/import/mufg?preview=1` does, with the roles `bank` and `paypay`: PayPay チャージ, and 振込 from PayPay (振込 ＰＡＹＰＡＹ, 振込 PayPay残高連携), are transfers between the bank and the PayPay balance, matched to transfers already recorded (from PayPay's notifications, say); other rows are income or expenses, by payee. `400` if the balances don't add up |
| POST | `/api/import/paypaybank` | user | As `/api/import/mufg`, for PayPay Bank's statement. Each row is keyed (`import_key` `ppb:…`, by its time to the second, 取引順番号, text, amounts and balance), and recorded at the bank's time. Choices are remembered apart from MUFG's |
| POST | `/api/import/ic-card?preview=1` | user | Body: JSON `{idm, history}`, what the Android app read from a transit IC card (Suica, PASMO, ICOCA…): its IDm, and its history blocks (service 090F) in hex, newest first. The dry run: `{card, from, to, records, new, accounts, categories, new_categories, rows, balance, gap}`: an account for each role (`card`, and `top-up` when there are top-ups), a category for each kind of entry (Train, Bus, Shop payment, Refund), how each entry would be recorded (`status`: `new`, `imported`, `matched`, `start` for the oldest, whose amount isn't known, or `none`; `payee`, a train fare's `entry` and `exit` stations `{code, company, line, name}` and a bus fare's `company`, named from `internal/wallet/icstations/`), and `balance`, the card's account after the import against the card's balance. `gap`: entries since the last read were lost |
| POST | `/api/import/ic-card` | user | JSON `{idm, history, accounts: [{name: <role>, account_id, new_name}], categories: [{name, kind, category_id, new_name}], match_balance}` (`account_id` `0` with `new_name`: the account by that name, created when missing). Each entry is keyed (`import_key` `ic:…`), so reading the card again adds only new entries; one already recorded in the card's account (same kind and amount, a day either side) is matched instead. With `match_balance`, the card's account gets the starting balance that makes its balance the card's. Choices are remembered (the card's account by IDm). Returns the import result with `rows` and `balance` |
| POST | `/api/import/vpass?preview=1` | user | Body: Vpass's (三井住友カード) ご利用明細 CSV (`text/csv`, Shift_JIS as downloaded, or UTF-8), or the import's JSON with choices. Answers as `/api/import/paypay?preview=1` does, each card in the statement being a way of paying (`methods`, by the card's name, e.g. `Amazonマスター`): suggested the account chosen before, else the one the card's Vpass notifications go to, else a card account named like it. Lines without a date (the revolving payment, the total billed) aren't purchases and are left out; a purchase in instalments is recorded once, whole, on its day |
| POST | `/api/import/vpass` | user | JSON `{csv, accounts: [{name: <card>, account_id, new_name}], categories: [{name, kind, category_id, new_name}]}` (`0`, or left out: the suggestion; `0` with `new_name`: the account by that name, created when missing). A refund (a negative 利用金額) is income. Rows are keyed (`import_key` `vp:…`, by card, day, shop, amount and place among alike rows), so overlapping statements, and an instalment purchase listed each month, add each purchase once; one already recorded another way (same kind and amount, in the card's account or from the card's notification, a day either side; within 5% for a foreign payment) is matched instead. The card's account is remembered, and set for its notifications if they had none. Returns the import result with `file_rows` |
| POST | `/api/import/bank?preview=1` | user | Body: a CSV file from any bank or card (`text/csv`: UTF-8, UTF-16 with a byte-order mark, or Shift_JIS; `,`, `;`, tab or `|` between cells), or JSON `{csv, format, accounts, categories}`. `tz_offset`: the browser's `getTimezoneOffset()`, the zone of dates without a time. Without `format`, a file one of Balance's own imports reads is answered `{source}` (`paypay`, `mufg`, `paypaybank`, `vpass`, `budgetbakers`). Else the file is read by `format` `{header_row, date, date_order: dmy\|mdy, amount, out, in, out_positive, description}` (column indexes from 0, `-1` for none; `amount`, or `out` and `in`), or the one saved for files with its columns, or a guess. Answers as `/api/import/paypay?preview=1` does, with one way of paying (`file`), plus `format` and `file` `{columns, sample, saved, dates_ambiguous, one_sign}` for the set-up |
| POST | `/api/import/bank` | user | JSON `{csv, format, accounts: [{name: "file", account_id, new_name}], categories}`. Rows without a date are left out; rows are keyed (`import_key` `bk:…`, by the file's columns, date, description, amount and place among alike rows), so overlapping files add each record once, and one already recorded another way is matched instead. The format is saved for files with the same columns, and the account for them remembered. Returns the import result with `file_rows` |
| POST | `/api/import/paypay?preview=1` | user | Body: PayPay's 取引履歴 CSV (`text/csv`), Japanese or English, or the import's JSON with choices. `{records, from, to, methods, categories, new_categories, problems, new, duplicates, matched, skipped, file_rows}`: each way of paying (取引方法) with a suggested account (`skip`: left out last time), and each shop with a suggested category (`learned`: the one chosen before). `new` … `file_rows` are what importing with the choices sent (or the suggestions) does, row by row (`status`: `new`, `imported`, `matched` or `skipped`): the import run and rolled back. Not `rows`, which older Android builds read as MUFG rows |
| POST | `/api/import/paypay` | user | Body: the same CSV, with `account=<id>:<取引方法>` per way of paying, and per bank money was sent to (出金 from the balance to the user's own bank, a transfer to the account 取引先 names, e.g. `PayPay銀行 *****45`) (`0`: a new account; `-1`: don't import it, e.g. PayPay points, remembered for next time), or JSON `{csv, accounts: [{name, account_id, new_name}], categories: [{name, kind, category_id, new_name}]}` (`account_id` `0` with `new_name`: the account by that name, created when missing); a shop's expense category is remembered as a shop rule. Returns the import result; `matched` counts payments already recorded another way (a notification, by hand, or a charge from the bank's statement; a payment in another currency matches one within 5% of its billed yen amount, as its notification only estimated it), `skipped` the rows left out. Rows are keyed `pp:<取引番号>:<kind>:<取引方法>:<n>`; a row imported with an older key (`pp:<取引番号>:<n>`, which changed when points earned later joined a newer export) is found by kind, amount, accounts and time. A charge (チャージ) with one side left out is income to, or an expense from, the other |
| GET | `/api/imports` | user | `{imports: [{id, source, label, from, to, imported, duplicates, matched, skipped, remaining, created_at, undone_at}]}`: the latest 30 imports that changed something (`source`: `paypay`, `mufg`, `paypaybank`, `iccard`, `budgetbakers`, `vpass`, `bank`; `label`: an IC card's last digits; `remaining`: its records still in the wallet). Every import result has its `batch_id` |
| POST | `/api/imports/{id}/undo` | user | Moves the import's records still in the wallet to the trash and puts back a starting balance it set (`match_balance`). `{deleted, ids}`; `POST /api/transactions/restore` with the ids brings both back and clears `undone_at`. `404` for another user's import |
| GET | `/api/notifications` | user | `{notifications}`: the latest payment notifications and what each became (`payment`, `matched`, `ignored`, `unparsed`), with `app` (its name), `teachable` (from an app the user added: it may be taught from it, or taught again) and `learned` (read by what the user taught). A payment set aside as a possible duplicate is `matched`, with no `transaction_id` |
| POST | `/api/notifications` | user | For the Android app. Body `{notifications: [{package, when, title, text, app}]}` (`when` in ms, at most 50; `app`, the app's name on the phone, for apps the user added). Returns `{notifications}` in the same order; one sent before is marked `duplicate`. From an app the user added, one that isn't a payment keeps its text 3 days (to teach from), then only that it came |
| GET | `/api/notification-templates` | user | `{templates: [{id, package, app, money_in, shop, created_at}]}`: how the apps the user added word their payments, as the user taught it, newest first |
| POST | `/api/notification-templates` | user | Teaches one: body `{notification_id, amount: [start, end], shop: [start, end] or null, money_in}`, ranges in characters (code points) of the notification's `title + "\n" + text`. Keeps only the text around the amount and the shop. A notification not recorded yet is read again by it. `{template, notification}`; 400 with a message when the taps aren't an amount or the shop overlaps it; 404 for another user's notification |
| DELETE | `/api/notification-templates/{id}` | user | Forgets one: the app's notifications are read by general rules again. 204 |
| GET | `/api/inbox`, `/api/ai` | user | Removed features (email automation, users' own Claude API keys). Kept for older Android builds: always empty (`{address: "", ai_enabled: false, emails: []}`, and `has_key: false`). |
| GET, POST, DELETE | `/api/mcp/tokens[/{id}]` | user | Access tokens for MCP clients: `{id, name, created_at, last_used_at, signed_in, read_only}`; `signed_in` marks a connection made by signing in, `read_only` one that may only read. `POST {name}` also returns the `token`, once. Deleting a connection revokes its tokens. |
| POST | `/mcp` | MCP token | The MCP server (Streamable HTTP, JSON responses only). `Authorization: Bearer <token>`; without one, `401` with `WWW-Authenticate: Bearer resource_metadata="…"` for clients that sign in. Tools: `get_overview`, `list_records`, `create_record` (an expense, income or transfer; `client_id` makes a retry return the same record), `update_record` (correct one record; only what's given changes), `list_uncategorized_payees`, `categorize_payees`, `set_record_category`, `set_record_account`, `edit_records` (categorise, move, confirm or tag many), `delete_records`, `restore_records`, `reconcile_account`, `update_account` (rename, archive, set the balance), `create_category`, `delete_category`, `create_account`, `update_category` (rename, or move under a main category), `spending_by_category`, `income_and_spending` (income, spending and what's left over a period, per day; both, and `list_records`, read plain dates in a given time zone), `list_tags`, `list_budgets` (each budget with what's spent per month, in a given time zone), `create_budget`, `update_budget`, `delete_budget`, `list_upcoming_payments` (one-offs and recurring payments by date, with each account's balance after them), `create_upcoming_payment` (a one-off such as a card's bill, or with `repeats_months` a recurring payment), `update_upcoming_payment`, `delete_upcoming_payment`. A read-only connection (`scope=read`) lists and calls only the tools marked `readOnlyHint`. |
| GET | `/.well-known/oauth-protected-resource[/mcp]`, `/.well-known/oauth-authorization-server` | – | Sign-in metadata for MCP clients (RFC 9728, RFC 8414). The issuer is `PUBLIC_ORIGIN`, or the request's own address. |
| POST | `/oauth/register` | – | Dynamic client registration (RFC 7591). JSON `{client_name, redirect_uris}`; redirect URIs must be https, http on localhost, or a reverse-domain app scheme. `201 {client_id, …}`. 10 a minute per IP. |
| GET | `/oauth/authorize` | – | Checks the client, its redirect URI and PKCE (S256 only), then sends the browser to the web app's Connect page (`/app/#/connect`). `scope=read` alone asks for a read-only connection (RudDash does); without it, or with `wallet` beside it (`scope=wallet read`, what clients that ask for every scope in `scopes_supported` send, e.g. Gemini), access is full. The token response then says `"scope": "read"`. |
| GET, POST | `/api/mcp/authorize` | user | For the Connect page. `GET ?client_id&redirect_uri[&scope]` gives `{client_name, redirect_host}`, plus `read_only: true` for `scope=read`. `POST {client_id, redirect_uri, code_challenge, state, scope?, allow}` gives `{redirect_to}`: back to the client with a one-time code (5 minutes), or `error=access_denied`. `409` at 20 connections. |
| POST | `/oauth/token` | – | Form-encoded. `grant_type=authorization_code` (with `code`, `code_verifier`, `redirect_uri`, `client_id`) or `refresh_token`. `{access_token, token_type, expires_in: 3600, refresh_token}`; each refresh replaces both tokens. |
| GET | `/api/widget` | user | For the Android widgets. Query: `from`, `to` (RFC 3339). `{currency, currency_exponent, spent, balance, budget, budgets, review_count}` |
| GET | `/`, `/app/` | – | The introduction page; the web app, which also answers every path under `/app/` |
| GET | `/api/downloads` | – | `{android}`: `{url, size, updated, version, version_name, changelog?}` of the APK, or `null` if there is none. `version` is the APK's `versionCode` (left out if it can't be read); the Android app compares it with its own to offer an update. `changelog` (left out when empty) lists what's new in each release from the APK's `assets/changelog.json`, newest first, only those newer than `?since=<versionCode>` when given |
| GET | `/download/wallet.apk` | – | The Android app's APK (`ANDROID_APK`), or `404` |
| GET | `/healthz` | – | `{status: "ok", version}` if the database is reachable, else `503` |

Errors are `{"error": "message"}` with a matching status code. Requests that change data must come from the site itself (the `Origin` check), and the session cookie is `HttpOnly` and `SameSite=Lax`.
