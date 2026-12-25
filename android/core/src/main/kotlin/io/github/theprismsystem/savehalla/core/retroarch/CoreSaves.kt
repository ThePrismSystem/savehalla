package io.github.theprismsystem.savehalla.core.retroarch

/** The core options that change which files a core saves to, which sigil takes by the core's own names. */
object CoreSaves {
    private const val FLYCAST = "flycast"
    private const val BEETLE_SATURN = "mednafen_saturn"
    private const val VMU_OPTION = "reicast_per_content_vmus"
    private const val SATURN_METHOD = "beetle_saturn_save_method"
    private val PER_GAME_VMUS = setOf("VMU A1", "All VMUs")
    private val SAVE_OPTION =
        Regex(
            "beetle_psx_(hw_)?(use_mednafen_memcard0_method|enable_memcard1|shared_memory_cards|" +
                "memcard_(left|right)_index)|pcsx_rearmed_memcard[12]|swanstation_MemoryCards_Card[12]Type|" +
                "beetle_saturn_(save_method|shared_int|shared_ext)|kronos_(use_beetle_saves|addon_cartridge)|" +
                "genesis_plus_gx_(system_bram|cart_bram|cart_size|region_detect)|$VMU_OPTION",
        )

    fun optionsIn(text: String): Map<String, String> = RetroArchConfig.values(text).filterKeys(SAVE_OPTION::matches)

    /** Whether [core] keeps its cards in the system folder's `dc`: Flycast does, unless each game has its own. */
    fun inSystemFolder(
        core: String,
        options: Map<String, String>,
    ): Boolean = core == FLYCAST && options[VMU_OPTION] !in PER_GAME_VMUS

    /**
     * Whether a game of [core]'s may have its save where Beetle Saturn kept it before the option for that came:
     * then only [olderSaturn] tells.
     */
    fun mayBeOlderSaturn(
        core: String,
        options: Map<String, String>,
    ): Boolean = core == BEETLE_SATURN && SATURN_METHOD !in options

    val olderSaturn = mapOf(SATURN_METHOD to "mednafen")
}
