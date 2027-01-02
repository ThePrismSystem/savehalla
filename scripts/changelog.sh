#!/usr/bin/env bash
# Keeps CHANGELOG.md in the Keep a Changelog format, and checks that a pull request which changes
# the app adds a line to it. Gives the release workflow a release's notes. Run from the repository
# root.

CHANGELOG=CHANGELOG.md
# Files a player would notice a change in: the app and core code and resources.
APP_PATHS_RE='^android/(app|core)/src/main/'
SKIP_LABEL=skip-changelog
VERSION_RE='[0-9]+\.[0-9]+\.[0-9]+(-(alpha|beta|rc)\.[0-9]+)?'
KINDS_RE='^(Added|Changed|Deprecated|Removed|Fixed|Security)$'

usage() {
  cat <<EOF
Usage: $0 <step> [version]

Steps:
  lint             Check $CHANGELOG follows the Keep a Changelog format
  entry            Check the changes from BASE_SHA to HEAD_SHA add a line to
                   $CHANGELOG when they change the app; LABELS, a
                   comma-separated list of pull request labels, can include
                   $SKIP_LABEL to skip it
  notes <version>  Print the section for <version>, for its release notes
  all              lint, then entry when BASE_SHA is set
EOF
}

step_lint() {
  local failed=0 first=1 line name kind links
  local -a lines
  mapfile -t lines <"$CHANGELOG"
  links="$(printf '%s\n' "${lines[@]}" | grep -E '^\[[^]]*\]: https://' || true)"
  for line in "${lines[@]}"; do
    if [[ "$line" =~ ^##\ \[([^]]*)\] ]]; then
      name="${BASH_REMATCH[1]}"
      if ((first)); then
        first=0
        if [[ "$line" != "## [Unreleased]" ]]; then
          echo "The first section must be ## [Unreleased]." >&2
          failed=1
        fi
      elif [[ ! "$line" =~ ^##\ \[$VERSION_RE\]\ -\ [0-9]{4}-[0-9]{2}-[0-9]{2}$ ]]; then
        echo "## [$name] must look like ## [1.2.3] - YYYY-MM-DD." >&2
        failed=1
      fi
      if ! grep -qF "[$name]: https://" <<<"$links"; then
        echo "[$name] has no link at the end of $CHANGELOG." >&2
        failed=1
      fi
    elif [[ "$line" =~ ^###\ (.*)$ ]]; then
      kind="${BASH_REMATCH[1]}"
      if [[ ! "$kind" =~ $KINDS_RE ]]; then
        echo "### $kind isn't one of Added, Changed, Deprecated, Removed, Fixed or Security." >&2
        failed=1
      fi
    fi
  done
  if ((first)); then
    echo "The first section must be ## [Unreleased]." >&2
    failed=1
  fi
  return "$failed"
}

# The entries under [Unreleased] in the changelog of commit $1, sorted.
unreleased_entries() {
  git show "$1:$CHANGELOG" | awk '
    /^## \[/ { open = ($0 == "## [Unreleased]"); next }
    open && /^- / { print }
  ' | LC_ALL=C sort
}

step_entry() {
  : "${BASE_SHA:?BASE_SHA must be set}" "${HEAD_SHA:?HEAD_SHA must be set}"
  if [[ ",${LABELS:-}," == *",$SKIP_LABEL,"* ]]; then
    return 0
  fi
  local changed base before after
  changed="$(git diff --name-only "$BASE_SHA...$HEAD_SHA")"
  if ! grep -qE "$APP_PATHS_RE" <<<"$changed"; then
    return 0
  fi
  base="$(git merge-base "$BASE_SHA" "$HEAD_SHA")"
  before="$(unreleased_entries "$base")"
  after="$(unreleased_entries "$HEAD_SHA")"
  if [[ -n "$(LC_ALL=C comm -13 <(echo "$before") <(echo "$after"))" ]]; then
    return 0
  fi
  echo "This changes the app, so add a line to $CHANGELOG under [Unreleased]," >&2
  echo "or label the pull request $SKIP_LABEL if no player would notice it." >&2
  return 1
}

step_notes() {
  local version="${1:?notes needs a version}"
  if ! grep -qE "^## \[${version//./\\.}\]( |$)" "$CHANGELOG"; then
    echo "$CHANGELOG has no section for $version."
    return 1
  fi
  local notes
  # The lines after the version's heading, up to the next section or the links,
  # without the blank lines at either end.
  notes="$(awk -v heading="## [$version]" '
    index($0, heading) == 1 { found = 1; next }
    found && (/^## \[/ || /^\[[^]]*\]: /) { exit }
    found { kept[++n] = $0; if ($0 ~ /[^[:space:]]/) { if (!first) first = n; last = n } }
    END { for (i = first; first && i <= last; i++) print kept[i] }
  ' "$CHANGELOG")"
  if [[ -z "${notes//[[:space:]]/}" ]]; then
    echo "$CHANGELOG's section for $version is empty."
    return 1
  fi
  printf '%s\n' "$notes"
}

main() {
  set -euo pipefail
  local step="${1:-}"
  case "$step" in
    lint | entry)
      "step_$step"
      ;;
    notes)
      step_notes "${2:-}"
      ;;
    all)
      echo "-- lint"
      step_lint
      if [[ -n "${BASE_SHA:-}" ]]; then
        echo "-- entry"
        step_entry
      fi
      ;;
    -h | --help)
      usage
      ;;
    *)
      usage >&2
      exit 2
      ;;
  esac
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
  main "$@"
fi
