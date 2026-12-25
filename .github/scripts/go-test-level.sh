#!/usr/bin/env bash
# Runs one level of the server's tests with the race detector and writes
# its coverage profile (over all packages, so the levels add up):
#
#   .github/scripts/go-test-level.sh unit|integration OUT.out   (in server/)
#
# unit: plain logic, no database, files or network.
# integration: SQLite, files on disk and the HTTP API, through httptest.
# Every package with tests must be in exactly one level.
set -euo pipefail

unit=(./internal/records ./internal/config)
integration=(./internal/store ./internal/httpapi ./cmd/moneylog)

level="$1"
out="$2"

# Each package with tests is in one level, so none is left out.
mapfile -t tested < <(go list -f '{{if or .TestGoFiles .XTestGoFiles}}{{.ImportPath}}{{end}}' ./... | sed '/^$/d' | sort)
mapfile -t listed < <(go list "${unit[@]}" "${integration[@]}" | sort)
if [ "${tested[*]}" != "${listed[*]}" ] || [ "$(go list "${unit[@]}" "${integration[@]}" | sort | uniq -d)" != "" ]; then
  echo "::error::the test levels in $0 do not list each tested package once"
  diff <(printf '%s\n' "${tested[@]}") <(printf '%s\n' "${listed[@]}") || true
  exit 1
fi

case "$level" in
  unit) pkgs=("${unit[@]}") ;;
  integration) pkgs=("${integration[@]}") ;;
  *) echo "level must be unit or integration, got '$level'" >&2; exit 2 ;;
esac
# Never from the cache: a cached result carries the lines of older code.
go test -count=1 -race -covermode=atomic -coverpkg=./... -coverprofile="$out" "${pkgs[@]}"
