package io.github.theprismsystem.savehalla.core.definitions

/** The layout IDs in argosy-sigil 2.3.0's docs/platforms/README.md layout table. */
val SIGIL_LAYOUTS: Set<String> =
    """
    libretro vba_next mgba_standalone vbam_standalone sameboy_standalone gearboy_standalone gpsp bsnes
    genesis_plus_gx pizzaboysc_standalone mednafen_psx_hw mednafen_psx pcsx_rearmed vita_pops swanstation duckstation armsx1 pcsx2
    pcsx2_standalone mednafen_saturn kronos dolphin dolphin_standalone flycast flycast_standalone redream yabause
    yabasanshiro mednafen_ngp opera pokemini handy melonds desmume fbneo mame2003_plus dosbox_pure same_cdi
    opencdi nestopia mupen64plus_next parallel_n64 mupen64plus_standalone m64plus_fz project64 gopher64 eden citron
    sudachi yuzu lemon skyline strato peanuts ryujinx kenjinx cemu azahar citra lime3ds vita3k rpcs3 aps3e
    armsx3 xenia_canary xenia_edge xendroid ppsspp ppsspp_standalone psp_console shadps4 xemu x1box xbased
    """.trim().split(Regex("\\s+")).toSet()
