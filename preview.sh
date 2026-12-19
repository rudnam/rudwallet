#!/usr/bin/env bash
# Runs a build in a private preview stack so you can click through a change
# before you deploy it. It never touches the local stack or its data.
#
#   ./preview.sh                  build the working tree
#   ./preview.sh --ref <git-ref>  build a branch, tag or commit instead, e.g. the
#                                 branch an AI worked on, without checking it out
#   ./preview.sh --restore FILE   start from a copy of the database (an app.db,
#                                 or .db.gz) instead of an empty one, e.g. one
#                                 made by `litestream restore` (rudnam-infra)
#   ./preview.sh logs             follow the app's logs
#   ./preview.sh down             stop the preview and delete its data
#
# Then open http://localhost:8081 (PREVIEW_PORT changes it) and sign in as
# preview@example.com / preview-password. Each start begins from a fresh database
# with six months of sample records (e2e/seed) and a few emails to review.
#
# The preview stops by itself, data and all, after PREVIEW_MINUTES (default
# 120; 0 keeps it until `down`), when the branch's pull request is merged or
# closed (checked every minute with gh, if it is signed in), and when the
# Claude Code session in this folder ends (.claude/hooks/session-end.sh).
# Starting it again restarts the clock.
set -euo pipefail
cd "$(dirname "$0")"

PW_VERSION=unused   # e2e/compose.yml needs it set; the preview runs no tests
GO_IMAGE=$(sed -n 's/^FROM \(golang:[^ ]*\).*/\1/p' Dockerfile)   # for the seed, as in verify.sh
: "${GO_IMAGE:?could not read the golang image from the Dockerfile}"
PREVIEW_PORT=${PREVIEW_PORT:-8081}
PREVIEW_MINUTES=${PREVIEW_MINUTES:-120}
[[ $PREVIEW_MINUTES =~ ^[0-9]+$ ]] || { echo "PREVIEW_MINUTES must be a number of minutes" >&2; exit 2; }
DOCKER_BUILDKIT=1   # for the Dockerfile's build cache, even if the environment says not to
unset COMPOSE_FILE COMPOSE_PROJECT_NAME   # keep the local stack's .env out of this

project=${PWD##*/}; project=${project,,}-preview
PREVIEW_PROJECT=$project   # for the reaper in preview.yml
export PW_VERSION GO_IMAGE PREVIEW_PORT PREVIEW_MINUTES PREVIEW_PROJECT DOCKER_BUILDKIT
dc() { docker compose -p "$project" -f e2e/compose.yml -f e2e/preview.yml "$@"; }

# Runs in the background: stops the preview once the pull request for the
# branch is merged or closed. The session that made the change usually stays
# open after a merge, so the session-end hook alone would leave it running.
# Exits when the server it was started for is gone (stopped, or restarted by
# another ./preview.sh). Down by project name: the folder may be gone by then.
watch_pr() {
  local repo=$1 branch=$2 server=$3 state
  while sleep 60; do
    [[ $(docker inspect -f '{{.State.Running}}' "$server" 2>/dev/null) == true ]] || exit 0
    state=$(gh pr view "$branch" -R "$repo" --json state -q .state 2>/dev/null) || continue
    if [[ $state == MERGED || $state == CLOSED ]]; then
      docker compose -p "$project" down --volumes --remove-orphans --timeout 1
      exit 0
    fi
  done
}

ref='' restore=''
while (( $# )); do
  case $1 in
    down) dc down --volumes --remove-orphans; exit ;;
    logs) dc logs -f server; exit ;;
    _watch-pr) watch_pr "$2" "$3" "$4"; exit ;;
    --ref) ref=${2:?--ref needs a branch, tag or commit}; shift 2 ;;
    --restore) restore=${2:?--restore needs a backup file}; shift 2 ;;
    -h|--help) awk 'NR>1 && /^#/ { sub(/^# ?/, ""); print; next } NR>1 { exit }' "$0"; exit 0 ;;
    *) echo "unknown argument: $1 (see ./preview.sh --help)" >&2; exit 2 ;;
  esac
done
[[ -z $restore || -f $restore ]] || { echo "no such file: $restore" >&2; exit 2; }

if [[ -n $ref ]]; then
  # Build from a clean export of the ref; the working tree stays as it is.
  commit=$(git rev-parse --short "$ref^{commit}")
  BUILD_CONTEXT=$(mktemp -d)
  trap 'rm -rf "$BUILD_CONTEXT"' EXIT
  git archive "$commit" | tar -x -C "$BUILD_CONTEXT"
  export BUILD_CONTEXT
  APP_VERSION="$ref@$commit"
else
  APP_VERSION="$(git rev-parse --short HEAD 2>/dev/null || echo none)"
  [[ -n $(git status --porcelain 2>/dev/null) ]] && APP_VERSION+="+changes"
fi
export APP_VERSION

echo "Previewing $APP_VERSION"
dc down --volumes --remove-orphans >/dev/null 2>&1 || true
docker volume create wallet-app-gomod >/dev/null   # Go caches for the seed,
docker volume create wallet-app-gobuild >/dev/null # shared with verify.sh
if [[ -n $restore ]]; then
  # Put the copy on the preview's data volume, owned by the app's user
  # (distroless nonroot, 65532), before the app first opens it.
  echo "Restoring $restore"
  docker volume create "${project}_data" >/dev/null
  if [[ $restore == *.gz ]]; then gunzip -c "$restore"; else cat "$restore"; fi |
    docker run --rm -i -v "${project}_data:/data" alpine:3 \
      sh -c 'cat >/data/app.db && chown 65532:65532 /data/app.db'
fi
if ! dc up -d --build --wait server; then
  dc logs server | tail -40
  exit 1
fi
# Stops the preview after PREVIEW_MINUTES, even if nobody is around to.
dc up -d reaper >/dev/null 2>&1 || echo "(could not start the timer; stop the preview with ./preview.sh down)"
# And once the branch's pull request is merged or closed. Not when it already
# is: then you are looking at an old branch on purpose.
watching=''
branch=${ref:-$(git symbolic-ref -q --short HEAD || true)}
branch=${branch#origin/}
if [[ -n $branch ]] && command -v gh >/dev/null 2>&1 &&
   repo=$(gh repo view --json nameWithOwner -q .nameWithOwner 2>/dev/null); then
  state=$(gh pr view "$branch" -R "$repo" --json state -q .state 2>/dev/null || true)
  if [[ $state != MERGED && $state != CLOSED ]]; then
    # Its own session, so it outlives this script and the shell that ran it.
    run=(nohup); command -v setsid >/dev/null && run=(setsid nohup)
    "${run[@]}" "$PWD/preview.sh" _watch-pr "$repo" "$branch" "$(dc ps -q server)" </dev/null >/dev/null 2>&1 &
    watching=1
  fi
fi

url=http://localhost:$PREVIEW_PORT
curl -fsS -o /dev/null -H 'Content-Type: application/json' -H "Origin: $url" \
  -d '{"email":"preview@example.com","password":"preview-password"}' "$url/api/signup" ||
  echo "(could not create the preview user; it may exist in the restored backup)"

# On a fresh database, fill the preview user with six months of sample
# records, accounts and budgets, dated in this machine's time zone, and a few
# PayPay payment notifications, as the phone would send them, so there is
# something to review.
if [[ -z $restore ]]; then
  PREVIEW_TZ=${TZ:-$(cat /etc/timezone 2>/dev/null || readlink /etc/localtime 2>/dev/null | sed 's|.*zoneinfo/||' || true)}
  export PREVIEW_TZ=${PREVIEW_TZ:-UTC}
  dc --profile seed run --rm seed || echo "(could not add sample records)"
fi

printf '\n\033[1mPreview of %s is running at %s\033[0m\n' "$APP_VERSION" "$url"
echo "Sign in as preview@example.com / preview-password"
echo "Emails the app sends (e.g. confirmation links): http://localhost:${PREVIEW_MAIL_PORT:-8025}"
echo "Logs: ./preview.sh logs    Stop: ./preview.sh down"
if (( PREVIEW_MINUTES > 0 )); then
  echo "It stops by itself at $(date -d "+$PREVIEW_MINUTES minutes" +%H:%M), or when this folder's Claude Code session ends."
fi
[[ -n $watching ]] && echo "It also stops when the pull request for $branch is merged or closed."
true
