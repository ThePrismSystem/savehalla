package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.recordKey
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * A save, or a state when [slot] is set, that changed on the device and in RomM since they last
 * matched. What RomM has is as the last list showed it; a refused upload knows nothing of it.
 */
@Serializable
data class Conflict(
    val path: String,
    val romId: Int,
    val pkg: String,
    val slot: Int? = null,
    val remoteId: Int? = null,
    val remoteUpdatedAt: String? = null,
    val remoteDevice: String? = null,
    val localChangedAtMs: Long? = null,
    /** The name of the device RomM's copy came from, where RomM gave one. */
    val remoteDeviceName: String? = null,
) {
    val key: String get() = Conflicts.key(pkg, path, slot)

    /**
     * Whether SaveHalla has seen RomM's side: a list showed it. A save upload RomM refused hasn't, until
     * the next list fills it in.
     */
    val rommSideKnown: Boolean get() = remoteId != null

    fun withRemote(
        id: Int,
        updatedAt: String,
        device: String?,
        deviceName: String? = null,
    ) = copy(remoteId = id, remoteUpdatedAt = updatedAt, remoteDevice = device, remoteDeviceName = deviceName)

    /** This conflict with RomM's side being [save]. */
    fun withRemote(save: RommSave) = withRemote(save.id, save.updatedAt, save.originDeviceId, save.originDeviceName)

    /** This conflict with RomM's side being [state]; RomM doesn't name a state's device. */
    fun withRemote(state: RommState) = withRemote(state.id, state.updatedAt, state.originDeviceId)
}

// Stored in records.json by these names: renaming a constant keeps its @SerialName.
@Serializable
enum class Choice {
    @SerialName("KEEP_ROMM")
    KEEP_ROMM,

    @SerialName("KEEP_DEVICE")
    KEEP_DEVICE,
}

object Conflicts {
    /** [pkg]'s conflict over the game at [path]: its save, or the state in [slot]. */
    fun key(
        pkg: String,
        path: String,
        slot: Int?,
    ): String = recordKey(pkg, path).let { if (slot == null) it else "$it#$slot" }

    /** Stores the player's [choice] for the next sync and takes the conflict off the list. */
    fun answer(
        records: SyncRecords,
        key: String,
        choice: Choice,
    ): SyncRecords =
        if (key !in records.conflicts) {
            records
        } else {
            records.copy(conflicts = records.conflicts - key, answers = records.answers + (key to choice))
        }
}

/**
 * The answers by key, stored by the choices' serial names. A choice this version doesn't know, such
 * as one a newer version added, is left out so the rest of the records still load.
 */
object AnswersSerializer : KSerializer<Map<String, Choice>> {
    private val raw = MapSerializer(String.serializer(), String.serializer())
    private val names = Choice.entries.associateBy { Choice.serializer().descriptor.getElementName(it.ordinal) }

    override val descriptor: SerialDescriptor = raw.descriptor

    override fun serialize(
        encoder: Encoder,
        value: Map<String, Choice>,
    ) = raw.serialize(
        encoder,
        value.mapValues { (_, choice) ->
            Choice.serializer().descriptor.getElementName(choice.ordinal)
        },
    )

    override fun deserialize(decoder: Decoder): Map<String, Choice> =
        raw.deserialize(decoder).mapNotNull { (key, name) -> names[name]?.let { key to it } }.toMap()
}
