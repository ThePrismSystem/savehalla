package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Stores a key as its text, so it can name an entry of a JSON object. */
abstract class TextKeySerializer<T : Any>(
    name: String,
    private val parse: (String) -> T,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("SaveHalla.$name", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: T,
    ) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}

/**
 * The game file at [path] as the emulator package [pkg] plays it, stored as `<pkg>:<path>`. A package
 * name has no colon, so the first one ends it. Alpha.1 stored the path alone, which reads as a key
 * with an empty [pkg].
 */
@Serializable(with = GameKey.AsText::class)
data class GameKey(
    val pkg: String,
    val path: String,
) {
    override fun toString() = "$pkg:$path"

    companion object {
        fun parse(text: String): GameKey =
            if (text.startsWith(
                    "/",
                )
            ) {
                GameKey("", text)
            } else {
                GameKey(text.substringBefore(':'), text.substringAfter(':'))
            }
    }

    object AsText : TextKeySerializer<GameKey>("GameKey", ::parse)
}

/**
 * What a conflict is over: the [game]'s save, or its state in the file [statePath] below the save root.
 * Stored as the game's key, then for a state a NUL, which no path can hold, and the state's path.
 */
@Serializable(with = ConflictKey.AsText::class)
data class ConflictKey(
    val game: GameKey,
    val statePath: String? = null,
) {
    override fun toString() = if (statePath == null) "$game" else "$game$END$statePath"

    companion object {
        private const val END = '\u0000'

        fun parse(text: String): ConflictKey =
            ConflictKey(
                GameKey.parse(text.substringBefore(END)),
                text.substringAfter(END, "").ifEmpty { null },
            )
    }

    object AsText : TextKeySerializer<ConflictKey>("ConflictKey", ::parse)
}

/**
 * Whose saves a state of sigil's is about. It covers every game of a platform in one emulator
 * package's save folder. For hakuX, whose saves SaveHalla reads itself, it covers one game, named
 * by [saveId]. So it does for a GameCube game, by its ID with the maker: sigil goes by the ID alone, which a mod can
 * have too. Stored as `<pkg>:<platform>/<layout>`, with the save ID after another slash. Alpha.2
 * left the package out, which reads as a key with an empty [pkg].
 */
@Serializable(with = SigilStateKey.AsText::class)
data class SigilStateKey(
    val pkg: String,
    val platform: String,
    val layout: String,
    val saveId: String? = null,
) {
    override fun toString() =
        listOfNotNull(if (pkg.isEmpty()) platform else "$pkg:$platform", layout, saveId).joinToString("/")

    companion object {
        private const val PARTS = 3
        private const val GAMECUBE = "gamecube"

        fun of(
            pkg: String,
            game: GameIdentity,
            layout: String,
        ) = SigilStateKey(pkg, game.platform, layout, ownIdOf(game, layout))

        private fun ownIdOf(
            game: GameIdentity,
            layout: String,
        ): String? =
            when {
                layout in DefinitionLoader.packed -> game.saveId
                game.platform == GAMECUBE -> game.maker?.let { game.saveId + it }
                else -> null
            }

        fun parse(text: String): SigilStateKey {
            val parts = text.substringAfter(':').split('/', limit = PARTS)
            return SigilStateKey(text.substringBefore(':', ""), parts[0], parts.getOrElse(1) { "" }, parts.getOrNull(2))
        }
    }

    object AsText : TextKeySerializer<SigilStateKey>("SigilStateKey", ::parse)
}
