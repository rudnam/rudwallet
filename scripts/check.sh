#!/usr/bin/env bash
# Fast host verification after edits: Go vet, race-enabled Go tests against
# isolated SQLite databases, and React/TypeScript type checking.
set -euo pipefail
cd "$(dirname "$0")/.."

echo "== Go vet"
go vet ./...

echo "== Go tests (-race -count=1)"
go test -race -count=1 ./...

echo "== Web typecheck"
(
  cd web
  if [[ ! -d node_modules ]]; then
    npm ci --no-audit --no-fund --loglevel=error
  fi
  npm run typecheck
)

echo "== CHECK PASSED"
