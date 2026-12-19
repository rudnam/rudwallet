#!/usr/bin/env bash
# Verifies the working tree end to end, in Docker, against a throwaway database:
#
#   ./verify.sh                  everything: Go checks and tests, browser tests
#   ./verify.sh go               Go only: golangci-lint, go vet, govulncheck, and
#                                the Go tests (unit + HTTP integration)
#   ./verify.sh e2e [args...]    browser tests only; args go to `playwright test`,
#                                e.g. ./verify.sh e2e -g wallet
#
# Needs only Docker. Uses its own Compose project (<folder>-verify) with a
# throwaway database, so it never touches the local stack or its data, and it
# tears everything down when it exits, except the Go module and build caches,
# which every checkout shares so a run compiles only what changed. A run that was
# killed outright (or whose Docker crashed) can't tear down; the next run
# clears what it left before starting. Screenshots of
# failed browser tests land in e2e/test-results/.
set -euo pipefail
cd "$(dirname "$0")"

mode=${1:-all}; (( $# )) && shift
case $mode in
  all|go|e2e) ;;
  -h|--help) awk 'NR>1 && /^#/ { sub(/^# ?/, ""); print; next } NR>1 { exit }' "$0"; exit 0 ;;
  *) echo "unknown mode: $mode (see ./verify.sh --help)" >&2; exit 2 ;;
esac

# The Playwright image must match the @playwright/test version exactly.
PW_VERSION=$(sed -n 's/.*"@playwright\/test": *"\([0-9.]*\)".*/\1/p' e2e/package.json)
: "${PW_VERSION:?could not read the @playwright/test version from e2e/package.json}"
# Go tests run on the Dockerfile's Go image, so they use the toolchain that
# builds the app, and Dependabot's bumps of it reach them too.
GO_IMAGE=$(sed -n 's/^FROM \(golang:[^ ]*\).*/\1/p' Dockerfile)
: "${GO_IMAGE:?could not read the golang image from the Dockerfile}"
HOST_UID=$(id -u) HOST_GID=$(id -g)
# BuildKit, for the Dockerfile's build cache (even if the environment says not to).
DOCKER_BUILDKIT=1
export PW_VERSION GO_IMAGE HOST_UID HOST_GID DOCKER_BUILDKIT
# Keep the local stack's .env (COMPOSE_FILE etc.) out of this.
unset COMPOSE_FILE COMPOSE_PROJECT_NAME

project=${PWD##*/}; project=${project,,}-verify
dc() { docker compose -p "$project" -f e2e/compose.yml "$@"; }
# --volumes deletes the app's database; the Go caches are external, so they stay.
down() { dc --profile go --profile e2e down --volumes --remove-orphans --timeout 1 >/dev/null 2>&1 || true; }
# One run per folder at a time. Two runs started together would both pass
# the cleanup below and then share one database, each wiping it under the
# other's tests. A later run stops here (exit 3) before touching anything, so
# the caller can let CI verify instead; VERIFY_WAIT=1 makes it wait its turn.
# The lock goes when this run exits, however it exits. (Without flock, as on
# a stock macOS, runs aren't guarded.)
if command -v flock >/dev/null; then
  exec 9>"${TMPDIR:-/tmp}/$project.lock"
  if ! flock -n 9; then
    if [[ ${VERIFY_WAIT:-} == 1 ]]; then
      echo "Another ./verify.sh is running in this folder; waiting for it to finish..." >&2
      flock 9
    else
      printf '\n\033[1m== VERIFY BUSY\033[0m\n' >&2
      echo "Another ./verify.sh is running in this folder. Let CI verify instead (push; the" >&2
      echo "pull request's verify check), or run again with VERIFY_WAIT=1 to wait for it." >&2
      exit 3
    fi
  fi
fi
down   # whatever an earlier run left behind
docker volume create wallet-app-gomod >/dev/null
docker volume create wallet-app-gobuild >/dev/null
golog=''
trap 'down; rm -f "$golog"' EXIT

# Pull the browser image while the app builds, not after: it's large, and a
# fresh machine (CI) or a new Playwright version has to download it.
# Not when the image is the local copy .claude/hooks/session-start.sh made
# to trust a cloud session's TLS proxy: a pull would replace it.
pullpid=''
pw_image="mcr.microsoft.com/playwright:v${PW_VERSION}-noble"
if [[ ($mode == all || $mode == e2e) &&
      -z $(docker image inspect -f '{{index .Config.Labels "ccr.proxy-ca"}}' "$pw_image" 2>/dev/null) ]]; then
  docker pull -q "$pw_image" >/dev/null 2>&1 9>&- & pullpid=$!  # 9>&-: not holding the lock
fi

status=0
step() { printf '\n\033[1m== %s\033[0m\n' "$*"; }
gostep="Go: lint, vet, vulnerabilities and tests (with integration tests)"
# The tests (after vet and govulncheck), then the linter, which runs even if
# the tests failed, so one run reports both.
# What rudnam-infra relies on, and generated code (sqlc, tygo) matching
# what it's made from.
if [[ $mode == all || $mode == go ]]; then
  step "Infra contract and generated code"
  scripts/contract.sh || status=1
  scripts/gen.sh check || status=1
fi

gochecks() {
  local s=0
  dc --profile go run --rm gotest || s=1
  printf '\n-- golangci-lint\n'
  dc --profile go run --rm golint && echo "golangci-lint: no issues" || s=1
  return $s
}

if [[ $mode == go ]]; then
  step "$gostep"
  gochecks || status=1
elif [[ $mode == all ]]; then
  # The Go tests make their own databases, so they run while the app builds
  # and the browser tests run. Their output is shown when they finish.
  golog=$(mktemp)
  gochecks >"$golog" 2>&1 & gopid=$!
fi

if [[ $mode == all || $mode == e2e ]]; then
  step "Build and start the app"
  if dc up -d --build --wait server; then
    step "Browser tests (Playwright $PW_VERSION)"
    wait "$pullpid" || true   # if the pull failed, the run below pulls again
    # Reinstall only when node_modules is missing or out of date.
    # --build: the browser image with Japanese fonts (compose.yml), cached after the first run.
    dc --profile e2e run --rm --build e2e sh -c \
      'npm ls @playwright/test >/dev/null 2>&1 || npm ci --no-audit --no-fund --loglevel=error; npx playwright test "$@"' \
      sh "$@" || status=1
  else
    dc logs server | tail -40
    status=1
  fi
fi

if [[ $mode == all ]]; then
  step "$gostep"
  wait "$gopid" || status=1
  cat "$golog"
fi

if [[ $status == 0 ]]; then step "VERIFY PASSED"; else step "VERIFY FAILED"; fi
exit $status
