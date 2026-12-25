#!/usr/bin/env bash
# Whether every check main needs has passed on a commit, for the release workflow. Reads the commit's
# check runs from GitHub with gh, which needs GH_TOKEN and GH_REPO.
#   commit-checks.sh <commit>
set -euo pipefail

# The checks that run when a commit lands on main. The others only run on pull requests.
REQUIRED=(
  gitleaks zizmor actionlint typos markdownlint changelog-format shell-lint shell-test
  android-lint android-test android-build android-device romm-integration
  "analyze (actions)" "analyze (java-kotlin)"
)

# Names each required check that hasn't passed. $1 has a line per check run: name, tab, conclusion,
# which is empty while it runs.
unmet() {
  local runs=$1 name missing=0
  for name in "${REQUIRED[@]}"; do
    if ! grep -qxF "$name"$'\t'success <<<"$runs"; then
      echo "$name hasn't passed on this commit" >&2
      missing=1
    fi
  done
  return "$missing"
}

main() {
  local commit="${1:?Usage: $0 <commit>}" runs
  runs="$(gh api --paginate "repos/$GH_REPO/commits/$commit/check-runs?filter=latest&per_page=100" \
    --jq '.check_runs[] | [.name, .conclusion // ""] | @tsv')"
  unmet "$runs"
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  main "$@"
fi
