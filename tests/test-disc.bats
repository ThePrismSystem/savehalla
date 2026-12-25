#!/usr/bin/env bats

setup() {
  script="$BATS_TEST_DIRNAME/../scripts/test-disc.sh"
  cd "$BATS_TEST_TMPDIR" || exit 1
}

@test "writes the GameCube test disc RomM's library and the device tests share" {
  run "$script" "disc/SaveHalla Disc (USA).iso"
  [ "$status" -eq 0 ]
  # The disc the repository held as a file; the end-to-end tests match the game by this hash.
  [ "$(sha256sum "disc/SaveHalla Disc (USA).iso" | cut -c1-64)" = 7dfd34b1bacfa408555b2f82368ad34ac6af290da7d13f1b6a583d4d96ae5dc4 ]
}

@test "replaces a disc already there" {
  mkdir disc
  printf 'old' >disc/game.iso
  run "$script" disc/game.iso
  [ "$status" -eq 0 ]
  [ "$(wc -c <disc/game.iso)" -eq 32768 ]
}

@test "asks for the file to write" {
  run "$script"
  [ "$status" -eq 2 ]
  [[ "$output" == *"usage"* ]]
}
