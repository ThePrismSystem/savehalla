# shellcheck shell=bash
# Where romm-test-server.sh keeps the test server's library copy and login, for device-test.sh to
# read. Sourced by both.

# shellcheck disable=SC2034 # Used by the scripts that source this file.
ROMM_STATE_DIR="${XDG_RUNTIME_DIR:-${TMPDIR:-/tmp}}/savehalla-romm-itest"

# Whether [folder] is a real folder of this user that nobody else can write to. Its env file runs as
# shell code, and anyone can make a folder of this name in /tmp first.
own_folder() {
  local folder="$1" mode
  [[ -d "$folder" && ! -L "$folder" && -O "$folder" ]] || return 1
  mode="$(stat -c %a "$folder")"
  (((8#$mode & 8#022) == 0))
}
