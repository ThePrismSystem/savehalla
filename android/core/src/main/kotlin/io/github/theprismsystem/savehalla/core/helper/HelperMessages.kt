package io.github.theprismsystem.savehalla.core.helper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException

object HelperProtocol {
    /** Raised whenever a request or response changes shape, or what it holds. */
    const val VERSION = 13
}

/** Requests from the app. The helper answers each with a [HelperResponse] carrying the same [id]. */
@Serializable
sealed interface HelperRequest {
    val id: Long
}

/**
 * Requests about the helper's own work rather than files:
 * - what to watch and hold
 * - answering and ending holds
 * - the overlay
 * - what's running
 * - the folders an emulator may reach
 * - the boot line
 * - stopping
 */
sealed interface ControlRequest : HelperRequest

/** The first request on a connection. [packages] are the emulators whose folders the app may read and write. */
@Serializable
@SerialName("hello")
data class Hello(
    override val id: Long,
    val protocol: Int,
    val appVersionCode: Long,
    val packages: List<String>,
) : HelperRequest

/** Every file and folder under [root], [maxDepth] levels deep. */
@Serializable
@SerialName("walk")
data class Walk(
    override val id: Long,
    val root: String,
    val maxDepth: Int,
) : HelperRequest

@Serializable
@SerialName("list")
data class ListDir(
    override val id: Long,
    val path: String,
) : HelperRequest

@Serializable
@SerialName("stat")
data class Stat(
    override val id: Long,
    val path: String,
) : HelperRequest

/** Up to [length] bytes of [path] from [offset]. The bytes come in the frame's payload. */
@Serializable
@SerialName("read")
data class Read(
    override val id: Long,
    val path: String,
    val offset: Long,
    val length: Int,
) : HelperRequest

/** A small text file, such as an emulator's settings. */
@Serializable
@SerialName("readText")
data class ReadText(
    override val id: Long,
    val path: String,
) : HelperRequest

/** A part of a file to write at [offset]. The bytes are the frame's payload. [last] puts the file in place. */
@Serializable
@SerialName("write")
data class WriteFile(
    override val id: Long,
    val path: String,
    val offset: Long,
    val last: Boolean,
    /** The time the file gets once its last part is in. Null leaves it the time of the write. */
    val mtimeMs: Long? = null,
) : HelperRequest

/**
 * Writes the frame's payload at [offset] of the file [path], in place, and answers once it is stored. The rest of the
 * file stays as it is. This is only for a file too large to write whole, such as an Xbox's drive.
 */
@Serializable
@SerialName("writeAt")
data class WriteAt(
    override val id: Long,
    val path: String,
    val offset: Long,
) : HelperRequest

/** Removes the file [path], or the empty folder there when [path] ends in "/". */
@Serializable
@SerialName("remove")
data class RemoveFile(
    override val id: Long,
    val path: String,
) : HelperRequest

/** Makes the folder [path] and those above it. One that's there already is fine. */
@Serializable
@SerialName("makeFolder")
data class MakeFolder(
    override val id: Long,
    val path: String,
) : HelperRequest

/**
 * The packages whose starts and closes the helper reports as [EventPush]. Also those of them it
 * holds as they start, until the app answers with [Ack] and [Resume].
 */
@Serializable
@SerialName("watch")
data class Watch(
    override val id: Long,
    val packages: List<String>,
    val hold: List<String> = emptyList(),
) : ControlRequest

/** The app is checking RomM for the held [pkg] and will [Resume] it. Answered NOT_FOUND once it runs again. */
@Serializable
@SerialName("ack")
data class Ack(
    override val id: Long,
    val pkg: String,
    val pid: Int,
) : ControlRequest

@Serializable
@SerialName("resume")
data class Resume(
    override val id: Long,
    val pkg: String,
    val pid: Int,
) : ControlRequest

/** The folders the player gave [pkg] access to, answered with [Grants]. */
@Serializable
@SerialName("grants")
data class ReadGrants(
    override val id: Long,
    val pkg: String,
) : ControlRequest

/** Lets the app draw over other apps. It names no package: the helper only ever grants its own app. */
@Serializable
@SerialName("allow-overlay")
data class AllowOverlay(
    override val id: Long,
) : ControlRequest

/**
 * Which watched emulators are open, also in the background, answered with [RunningPackages]. The helper starts
 * watching [look] first, so a helper that has only just started sees those packages' processes. It
 * changes no client's watch and no launch holds. With [end], for when saves are to be written now, a package in
 * [look] that closed but still has a process loses it. The process [besides] doesn't count, as the helper holds it.
 */
@Serializable
@SerialName("running")
data class Running(
    override val id: Long,
    val look: List<String> = emptyList(),
    val end: Boolean = false,
    val besides: Int? = null,
) : ControlRequest

/**
 * Adds the line that starts the helper through the start file to the firmware's boot script, or
 * takes it out. Answered NOT_FOUND when the firmware has no boot script.
 */
@Serializable
@SerialName("set-boot-line")
data class SetBootLine(
    override val id: Long,
    val enabled: Boolean,
) : ControlRequest

@Serializable
@SerialName("stop")
data class Stop(
    override val id: Long,
) : ControlRequest

@Serializable
sealed interface HelperResponse {
    val id: Long
}

@Serializable
@SerialName("helloOk")
data class HelloOk(
    override val id: Long,
    val protocol: Int,
    val helperVersionCode: Long,
    val starter: String,
    val startedAtMs: Long,
) : HelperResponse

@Serializable
@SerialName("entries")
data class Entries(
    override val id: Long,
    val entries: List<FileEntry>,
    /** The walk stopped short: past the entry limit, or at something it couldn't open. */
    val truncated: Boolean = false,
) : HelperResponse

@Serializable
@SerialName("statResult")
data class StatResult(
    override val id: Long,
    val entry: FileEntry?,
) : HelperResponse

@Serializable
@SerialName("data")
data class Data(
    override val id: Long,
    val eof: Boolean,
) : HelperResponse

@Serializable
@SerialName("text")
data class Text(
    override val id: Long,
    val text: String?,
) : HelperResponse

@Serializable
@SerialName("running-packages")
data class RunningPackages(
    override val id: Long,
    val packages: List<String>,
) : HelperResponse

/** As [FolderGrants]. */
@Serializable
@SerialName("grants-held")
data class Grants(
    override val id: Long,
    val trees: List<String>,
    val allFiles: Boolean,
) : HelperResponse

@Serializable
@SerialName("ok")
data class Ok(
    override val id: Long,
) : HelperResponse

@Serializable
@SerialName("failure")
data class Failure(
    override val id: Long,
    val code: FailureCode,
    val message: String,
) : HelperResponse

/** An event the helper sends on its own, not as an answer, so its id is 0. */
@Serializable
@SerialName("event")
data class EventPush(
    override val id: Long = 0,
    val event: HelperEvent,
) : HelperResponse

@Serializable
enum class FailureCode {
    REJECTED_PATH,
    NOT_FOUND,
    IO,
    BAD_REQUEST,
    WRONG_PROTOCOL,

    /** Android hides other apps' private folders from this helper, so each would look missing. */
    APPS_HIDDEN,
}

/**
 * A file or folder. [path] is relative to the root in a [Walk] or [ListDir] answer. The sync and share records store
 * it too, so a change here must also read the files of earlier versions.
 */
@Serializable
data class FileEntry(
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val mtimeMs: Long,
)

/**
 * What happened to a watched package's process. [BOUND] and [CREATED] mark a start the helper can
 * hold. [HELD] and [RELEASED] are the helper's own, when it pauses the process and lets it go.
 * [DESTROYED] says that one of its activities ended, and [ENDED] that the app closed though its process stays.
 */
@Serializable
enum class EventType {
    STARTED,
    DIED,
    RESUMED,
    PAUSED,
    BOUND,
    CREATED,
    HELD,
    RELEASED,
    DESTROYED,
    ENDED,
}

@Serializable
data class HelperEvent(
    val type: EventType,
    val pkg: String,
    val pid: Int,
    val atMs: Long,
    /** For [EventType.HELD]: the process ran before this start. */
    val warm: Boolean = false,
)

object HelperJson {
    /** The id of a request the helper couldn't decode, so its answer reaches the call, or 0. */
    fun idOf(header: String): Long =
        runCatching {
            json
                .parseToJsonElement(header)
                .jsonObject["id"]
                ?.jsonPrimitive
                ?.longOrNull
        }.getOrNull() ?: 0

    val json: Json =
        Json {
            classDiscriminator = "op"
            encodeDefaults = true
            // Hello, HelloOk and Failure carry the protocol version. So an app and a helper of
            // different versions must read each other's even when one has gained a field.
            ignoreUnknownKeys = true
        }
}

/** Null when [response] says the file or folder isn't there. Throws for any other answer. */
fun missingOrThrow(response: HelperResponse): Nothing? =
    if (response is Failure && response.code == FailureCode.NOT_FOUND) null else throw IOException(response.describe())

/** A failure's code and message, or the unexpected answer itself, for an error message. */
fun HelperResponse.describe(): String =
    (this as? Failure)?.let { "${it.code}: ${it.message}" } ?: "Unexpected answer from the helper: $this"

/**
 * Why the helper didn't do what it was told, or null when it did. NOT_FOUND counts as done: there was nothing
 * to change, as on a firmware without a boot script.
 */
fun HelperResponse.refusal(): String? =
    if (this is Ok || (this is Failure && code == FailureCode.NOT_FOUND)) null else describe()
