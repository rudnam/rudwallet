# Notes for AI agents

Go API (`internal/`, one package per feature), SQLite (README.md, "Writing SQL"), and a React + TypeScript frontend (`web/src/`, built by Vite into `web/dist/` and embedded in the binary). The Android app (`android/`) is a native app (Kotlin, Compose, Hilt, Room; Android's recommended architecture), with no web view and nothing of `web/` inside it; Android work follows `android/README.md`, "Native app". README.md explains the layout, the API and how to add a feature; follow `internal/wallet` or `internal/notify`. Deploys and migrations: README.md, "Production". The Android app, and its reader for payment notifications: `android/README.md`.

## Before making changes

- **State your plan and confirm first.** Before editing files, running state-changing commands (git, PRs, deploys, browser actions), or installing tools, briefly explain what you plan to do and wait for the user to confirm—unless the user explicitly tells you to go ahead without asking.
- **Always render UI for the user, before and after.** Whenever a change touches anything the user sees (web or Android: a new screen, a moved control, new text, a changed layout), show it to them rendered, never only described:
  - **Send renders as image files, not inline widgets.** The user often follows along on their phone over Remote Control, where inline drawings (show_widget) don't appear. Write the mockup as an HTML file, take a PNG screenshot of it (or use CI's screenshots), and send it with SendUserFile.
  - **Before implementing:** render a mockup of what it will look like (at phone width first) and get the user's sign-off before changing the actual UI code. Choosing between options in a question isn't a substitute: render the chosen design. When the request is a choice of layouts, render each option.
  - **After implementing:** once CI has screenshots, send the user the screenshots of what changed (web at phone and desktop width, and Android) in the chat with SendUserFile, along with the PR link. Don't make them open the PR to see it. If CI's screenshots can't be had, render the finished screens inline instead and say they're a rendering, not a screenshot.

## Verify your work before calling it done

**Use GitHub CI whenever possible instead of local scripts (`./verify.sh`, Docker, or heavy local test suites).** Do not run `./verify.sh`, `./verify.sh go`, or `./verify.sh e2e` locally unless the user explicitly asks or you can't push. CI runs `./verify.sh` (in the `verify` job) and Android tests + lint + release build (in the `android` job) on every pull request and on pushes to `main`:

1. Commit, push your branch (never `main`), and open a **draft** pull request if the branch doesn't have one yet (CI doesn't run on plain branch pushes).
2. Follow it with `gh pr checks <number> --watch`.
3. Read the `verify` / `android` check results: the `verify` log ends with `VERIFY PASSED` or `VERIFY FAILED`, and screenshots are in the run's `e2e-results` artifact.
4. Report what CI actually printed (and say the result came from CI, not from this machine). If something was skipped or couldn't run, say so.

### Targeted local checks (fast host checks only)

Run only fast, lightweight host checks while iterating, and let CI run `./verify.sh` and the browser tests:

- **Go:** `go vet ./internal/<pkg>` and `go test ./internal/<pkg> -run <TestName>`. Every test, integration tests included, runs with plain `go test` (each makes its own SQLite file). API tests live in `internal/server/<feature>_test.go` and run the whole API against a real database (most feature packages have no tests of their own, so a change to `internal/wallet` is tested there). After changing `internal/account/queries.sql` or an `api.go`, run `scripts/gen.sh` and commit what it writes.
- **Web:** `cd web && npm run typecheck` (run `npm install` first if needed; the Docker build type-checks the frontend, so a TypeScript error fails `./verify.sh`).
- **Android:** `cd android && ./gradlew :<module>:testDebugUnitTest --tests '*<TestName>'` (and `./gradlew lintNative` when checking lint). `./verify.sh` tests the server and the website, not `android/`; let CI's `android` job run the full test suite, lint, and release build.

### Local verify (only if explicitly requested or offline)

Run `./verify.sh` (full, `go`, or `e2e`) locally **only** when the user explicitly asks for it, or when you can't push (no remote access, or the user doesn't want a PR yet):

```sh
./verify.sh                 # everything: Go lint, vet, govulncheck and tests, browser tests (prefer CI)
./verify.sh go              # Go only (unit + integration tests)
./verify.sh e2e -g wallet   # browser tests only; extra args go to `playwright test`
```

- It needs only Docker. It builds the working tree, runs it against a throwaway database, and tears everything down. It ends with `VERIFY PASSED` or `VERIFY FAILED`, or, if another run in this folder is in progress, stops at once with `VERIFY BUSY` (exit 3) without touching it: two runs at once would share one database.
- Report what the run actually printed. If something was skipped or couldn't run, say so.
- **If this machine can't run it, let CI run it.** That means: it printed `VERIFY BUSY`, Docker won't start, or the user says the machine is busy.

## Show the user what changed

The user reviews changes in the pull request—not by deploying them, and not in long chat recaps.

- **Present changes in the PR first, chat second.** Put the full summary of what changed, why, verification results, and any visual walkthroughs/reports in the **PR description** and **PR Artifacts tab** (`gh pr-artifact publish` for custom reports/walkthroughs, plus the CI-published `web-screenshots` / `android-screenshots`). Keep the chat reply brief: link to the PR (and its Artifacts tab when relevant), highlight only key decisions or open questions, and avoid repeating the full PR write-up in chat.
- When you change anything visible:
  1. Extend a browser test in `e2e/tests/` (one file per feature; import `{ test, expect }` from `./fixtures`, which fails on any console error or CSP violation). For new screens, add a step to `e2e/tests/screens.spec.js`, which saves phone and desktop screenshots.
  2. Verify on CI, then **Read the screenshots** from CI's `e2e-results` artifact (or `e2e/test-results/` after a local run) and check the change looks right at both widths: no text wrapping onto a line of its own, nothing cut off or overlapping. Look at the Android screenshots (`native-screenshots`) the same way. On pull requests, CI also publishes `web-screenshots` (and `web-screenshots-2`, etc. if over 50 images) and `android-screenshots` to the PR's **Artifacts** tab alongside the `e2e-results` and `native-screenshots` workflow artifacts.
  3. **Show them in the chat** (see "Always render UI for the user" above): send the screenshots of each changed screen with SendUserFile, phone width first.
  4. **Do not run `./preview.sh` unless the user explicitly asks for it.** Only when the user asks for a local preview, run `./preview.sh` and tell the user: "Preview at http://localhost:8081, sign in as preview@example.com / preview-password", plus what to click to see the change. When started, it stops by itself after two hours (`PREVIEW_MINUTES`) and when the branch's pull request is merged or closed (or run `./preview.sh down`).

## Rules

- **Production is on AWS, deployed only by CI** when `main` changes (`.github/workflows/ci.yml`; infrastructure in rudnam/rudnam-infra). Nothing on this machine is production: the Compose project named after this folder is local development. `verify.sh` and `preview.sh` use their own projects (`<folder>-verify`, `<folder>-preview`). Don't push to `main` or run AWS commands against production unless asked.
- Never edit a migration in `internal/db/migrations/` that may have been deployed; add a new file numbered one above the highest. The number is the version recorded in `schema_migrations`, so never reuse one: `002`–`027` were PostgreSQL's, and a database that ran them would silently skip a new `002_*`. The first after `001` is `028`. Keep each migration compatible with the previous release (README.md, "Production").
- **Fetch and merge `origin/main` into your branch before starting work** (worktrees and local branches may be branched from a stale `main`), before choosing a migration number, and again before opening a pull request. Merge rather than rebase a branch you've pushed.
- **Keep the API backward compatible.** Phones run their installed Android build, which can be months old (older ones still run the web app bundled in them), against the current server. Add fields and endpoints; don't rename, remove or change the meaning of existing ones.
- Every query on user data is scoped by user ID in the feature's `Store`. Another user's row is a 404, not a 403.
- Handlers return errors: `httpx.Errorf(status, msg)` for messages the user should see, and any other error for a logged 500. Don't leak internal errors to the client.
- Keep dependencies minimal: standard library first in Go; no new npm packages without a clear reason.
- When you add or change an endpoint, a setting or a package, update its table in README.md (API, Configuration, or How the code is organized).
- **Label a pull request `android-release` when it changes what ships inside the Android app**: anything under `android/` (other than its README and scripts). Changes to `web/` don't ship in the app any more. Once it's merged and CI passes on `main`, `.github/workflows/android-release.yml` builds, signs and publishes a new APK, and every phone on a recent build is offered it. Don't label server-only, test-only or docs-only changes: phones would be nagged to update for nothing. Say in the PR description whether you labelled it and why. For user-visible Android changes, include a `## What's new` (and optionally `## 新機能`) bullet list in the PR description: `android/changelog.py` puts those into the Play Store release notes and the GitHub release (the app's update banner doesn't list them), and leaves out PRs without them, so technical changes stay internal.

## Environment gotchas

On the user's machine (WSL + Docker Desktop):

- Containers can't reach a server started in WSL, and `--network host` means the Docker VM, not WSL. Run things in Docker, as the scripts do.
- Playwright's browsers can't launch directly on this host (missing system libraries). Use `./verify.sh e2e`.
- `JAVA_HOME`, `ANDROID_HOME`, and local toolchain paths are configured in `~/.bashrc` (not sourced by non-interactive shells), and Docker-based scripts (`./verify.sh`, `./preview.sh`) need host Docker access (or fall back to CI).
