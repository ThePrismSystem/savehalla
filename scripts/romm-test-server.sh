#!/usr/bin/env bash
# Starts RomM 5.5.2 for the RomM client's integration tests, or removes it.
#   up    starts it on a copy of test/romm/library with the test disc added. Creates the admin
#         "itest" and scans the library. Prints ROMM_TEST_URL, ROMM_TEST_USER,
#         ROMM_TEST_PASSWORD and ROMM_TEST_LIBRARY, and keeps them in $STATE_DIR/env for
#         scripts/device-test.sh.
#   down  removes the containers, their volumes and the copy of the library
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/lib/romm-state.sh
source "$ROOT/scripts/lib/romm-state.sh"
STATE_DIR="$ROMM_STATE_DIR"
URL="http://127.0.0.1:18090"
TEST_USER="itest"
TEST_GAMES=3

# The project's own variables only: an env file set for other stacks doesn't apply.
compose() {
  env -u COMPOSE_ENV_FILES -u COMPOSE_FILE -u COMPOSE_PROJECT_NAME \
    docker compose -f "$ROOT/test/romm/compose.yml" "$@"
}

# Retries a command once a second until it succeeds or the time runs out.
wait_for() {
  local seconds="$1" what="$2"
  shift 2
  local waited
  for ((waited = 0; waited < seconds; waited++)); do
    if "$@" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  echo "timed out after ${seconds}s waiting for $what" >&2
  return 1
}

# Downloads the images. Docker Hub can drop a download, so this tries again after a pause.
pull_images() {
  local attempt
  for attempt in 1 2 3; do
    if compose pull --quiet >&2; then
      return 0
    fi
    echo "download $attempt of the images failed" >&2
    sleep $((attempt * 10))
  done
  echo "couldn't download the images" >&2
  return 1
}

games_listed() {
  local total
  total="$(curl -fsS -u "$TEST_USER:$1" "$URL/api/roms?limit=10" | jq -r '.total // (.items | length)')"
  [[ "$total" -ge "$TEST_GAMES" ]]
}

up() {
  down 2>/dev/null
  # Without -p: it fails when someone else has made the folder since `down` removed it.
  mkdir -m 755 "$STATE_DIR"
  cp -R "$ROOT/test/romm/library" "$STATE_DIR/library"
  local ngc="$STATE_DIR/library/roms/ngc"
  "$ROOT/scripts/test-disc.sh" "$ngc/SaveHalla Disc (USA).iso"
  # A second disc with the first one's name and game ID but other bytes. A copy of neither then
  # matches one game by its hash, so the end-to-end test has a "which game" question to answer.
  cp "$ngc/SaveHalla Disc (USA).iso" "$ngc/SaveHalla Disc (USA) (Rev 1).iso"
  printf 'rev 1' | dd of="$ngc/SaveHalla Disc (USA) (Rev 1).iso" bs=1 seek=16384 conv=notrunc 2>/dev/null

  local password
  password="$(openssl rand -hex 16)"
  ROMM_TEST_LIBRARY="$STATE_DIR/library"
  ROMM_TEST_DB_PASSWORD="$(openssl rand -hex 16)"
  ROMM_TEST_DB_ROOT_PASSWORD="$(openssl rand -hex 16)"
  ROMM_TEST_SECRET="$(openssl rand -hex 32)"
  export ROMM_TEST_LIBRARY ROMM_TEST_DB_PASSWORD ROMM_TEST_DB_ROOT_PASSWORD ROMM_TEST_SECRET

  pull_images
  compose up -d >&2
  wait_for 300 "RomM to answer" curl -fsS "$URL/api/heartbeat"

  # The first user needs no sign-in, only RomM's CSRF cookie and header.
  local jar="$STATE_DIR/cookies" csrf
  curl -fsS -c "$jar" "$URL/api/heartbeat" >/dev/null
  csrf="$(awk '$6 == "romm_csrftoken" { print $7 }' "$jar")"
  jq -n --arg u "$TEST_USER" --arg p "$password" \
    '{username: $u, password: $p, email: "itest@example.invalid", role: "admin"}' |
    curl -fsS -b "$jar" -c "$jar" -H "x-csrftoken: $csrf" -H "Content-Type: application/json" \
      --data-binary @- "$URL/api/users" >/dev/null

  curl -fsS -u "$TEST_USER:$password" -X POST "$URL/api/tasks/scan" >/dev/null
  wait_for 180 "the scan to list the test games" games_listed "$password"

  (
    umask 077
    printf 'ROMM_TEST_URL=%s\nROMM_TEST_USER=%s\nROMM_TEST_PASSWORD=%s\nROMM_TEST_LIBRARY=%s\n' \
      "$URL" "$TEST_USER" "$password" "$ROMM_TEST_LIBRARY" >"$STATE_DIR/env"
  )
  cat "$STATE_DIR/env"
}

down() {
  # Compose needs the variables set to read the file, though down uses none of them.
  ROMM_TEST_LIBRARY="$STATE_DIR/library" ROMM_TEST_DB_PASSWORD=unused ROMM_TEST_DB_ROOT_PASSWORD=unused \
    ROMM_TEST_SECRET=unused compose down --volumes --remove-orphans >&2
  rm -rf "$STATE_DIR"
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  *)
    echo "Usage: $0 up|down" >&2
    exit 2
    ;;
esac
