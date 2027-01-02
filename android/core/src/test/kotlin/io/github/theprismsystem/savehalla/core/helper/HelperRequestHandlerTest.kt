package io.github.theprismsystem.savehalla.core.helper

import io.github.theprismsystem.savehalla.core.files.FolderWalk
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HelperRequestHandlerTest {
    private val root: File = Files.createTempDirectory("handler").toFile().canonicalFile
    private val files = File(root, "data/data/org.pkg/files")
    private var watch: Watch? = null
    private var looked: Collection<String>? = null
    private var ends: Boolean? = null
    private var left: Int? = null
    private val held = mutableSetOf("org.pkg" to 7)
    private val resumed = mutableListOf<Pair<String, Int>>()
    private var overlays = 0
    private var overlayAllowed = true
    private val bootLines = mutableListOf<Boolean>()
    private var bootScript = true
    private val order = mutableListOf<String>()
    private val ownership = RecordingOwnership()
    private val handler =
        HelperRequestHandler(
            policy = {
                PathPolicy(
                    setOf("org.pkg"),
                    listOf(Volume("/storage/emulated/0", "/data/media/0")),
                    root.path,
                )
            },
            onHello = { HelloOk(it.id, HelperProtocol.VERSION, 7, "external", 1_000) },
            onWatch = { watch = it },
            files = ownership,
            emulators =
                object : EmulatorControl {
                    override fun knows(pkg: String) =
                        pkg in setOf("org.pkg", "other", "org.emu", "org.dolphinemu.dolphinemu")

                    override fun seesApps() = true

                    override fun running(
                        look: Collection<String>,
                        end: Boolean,
                        besides: Int?,
                    ) = setOf("org.pkg").also {
                        looked = look
                        ends = end
                        left = besides
                    }

                    override fun ack(
                        pkg: String,
                        pid: Int,
                    ) = (pkg to pid) in held

                    override fun resume(
                        pkg: String,
                        pid: Int,
                    ) {
                        resumed += pkg to pid
                    }

                    override fun releaseAll() {
                        order += "release all"
                    }

                    override fun grants(pkg: String): FolderGrants? = null

                    override fun allowOverlay(): Boolean {
                        overlays++
                        return overlayAllowed
                    }

                    override fun setBootLine(enabled: Boolean): Boolean {
                        bootLines += enabled
                        return bootScript
                    }
                },
        )

    private class RecordingOwnership :
        HelperFiles,
        PinnedFolders by PathFolders() {
        val calls = mutableListOf<String>()

        /** What setting an owner throws, when set. */
        var failure: IOException? = null

        override fun likeFile(
            model: File,
            target: File,
        ) {
            failure?.let { throw it }
            calls += "file ${model.name} -> ${target.name}"
        }

        override fun likeFolder(
            folder: File,
            target: File,
        ) {
            failure?.let { throw it }
            calls += "folder ${folder.name} -> ${target.name}"
        }
    }

    private fun write(
        path: String,
        offset: Long,
        last: Boolean,
        text: String,
    ): HelperResponse = handler.handle(WriteFile(1, path, offset, last), text.encodeToByteArray()).first

    init {
        File(files, "GC/USA/Card A").mkdirs()
        File(files, "GC/USA/Card A/01-GZLE-x.gci").writeText("gci")
        File(files, "digits.txt").writeText("0123456789")
        File(files, "a/b/c/d").mkdirs()
        File(files, "a/b/c/d/deep.txt").writeText("deep")
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun entries(request: HelperRequest): List<FileEntry> {
        val (response, _) = handler.handle(request)
        return assertIs<Entries>(response).entries
    }

    @Test
    fun helloAnswers() {
        val (response, _) = handler.handle(Hello(1, HelperProtocol.VERSION, 7, listOf("org.pkg")))
        assertEquals(HelloOk(1, HelperProtocol.VERSION, 7, "external", 1_000), response)
    }

    @Test
    fun helloWithAPackageNoDefinitionNamesIsRefused() {
        val (response, _) = handler.handle(Hello(1, HelperProtocol.VERSION, 7, listOf("org.pkg", "com.bank.app")))
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(response).code)
    }

    @Test
    fun watchAndRunningCheckOfUnknownPackagesAreRefused() {
        val hold = handler.handle(Watch(1, listOf("org.pkg"), hold = listOf("com.android.systemui"))).first
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(hold).code)
        assertNull(watch)
        val running = handler.handle(Running(2, listOf("com.bank.app"))).first
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(running).code)
        assertNull(looked)
    }

    @Test
    fun helloWithOtherProtocolFails() {
        val (response, _) = handler.handle(Hello(1, HelperProtocol.VERSION + 1, 7, listOf("org.pkg")))
        assertEquals(FailureCode.WRONG_PROTOCOL, assertIs<Failure>(response).code)
    }

    @Test
    fun walkAtTheEntryCapFitsInAFrame() {
        val saves = File(files, "PSP/SAVEDATA").also { it.mkdirs() }
        repeat(
            FolderWalk.MAX_ENTRIES,
        ) { File(saves, "ULUS%05d_GAME_DATA_SLOT.BIN".format(it)).createNewFile() }
        val (response, _) = handler.handle(Walk(9, "/data/data/org.pkg/files/PSP", 12))
        assertEquals(FolderWalk.MAX_ENTRIES, assertIs<Entries>(response).entries.size)
        val header = HelperJson.json.encodeToString(HelperResponse.serializer(), response).encodeToByteArray()
        FrameCodec.write(ByteArrayOutputStream(), header)
    }

    @Test
    fun walkPastTheLimitSaysTruncated() {
        val saves = File(files, "PSP/SAVEDATA").also { it.mkdirs() }
        // With the SAVEDATA folder itself, one entry more than a walk lists.
        repeat(FolderWalk.MAX_ENTRIES) { File(saves, "S%05d.BIN".format(it)).createNewFile() }
        val past = assertIs<Entries>(handler.handle(Walk(9, "/data/data/org.pkg/files/PSP", 12)).first)
        assertEquals(FolderWalk.MAX_ENTRIES, past.entries.size)
        assertTrue(past.truncated)
        File(saves, "S00000.BIN").delete()
        val atTheLimit = assertIs<Entries>(handler.handle(Walk(10, "/data/data/org.pkg/files/PSP", 12)).first)
        assertEquals(FolderWalk.MAX_ENTRIES, atTheLimit.entries.size)
        assertFalse(atTheLimit.truncated)
    }

    @Test
    fun walkOfAMissingFolderIsNotFound() {
        val (response, _) = handler.handle(Walk(10, "/data/data/org.pkg/files/none", 12))
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(response).code)
    }

    @Test
    fun walkSkipsAFolderItCannotOpen() {
        val shut = File(files, "shut").also { it.mkdirs() }
        File(shut, "hidden.bin").writeText("x")
        check(shut.setReadable(false) && shut.setExecutable(false)) { "These tests don't run as root" }
        try {
            val walked = assertIs<Entries>(handler.handle(Walk(12, "/data/data/org.pkg/files", 12)).first)
            val paths = walked.entries.map { it.path }
            assertTrue("digits.txt" in paths, paths.toString())
            assertTrue("shut/hidden.bin" !in paths, paths.toString())
            // What it couldn't open may hold saves, so the list says it's short.
            assertTrue(walked.truncated)
        } finally {
            shut.setReadable(true)
            shut.setExecutable(true)
        }
    }

    @Test
    fun fileThatCannotBeReadIsAnIoFailure() {
        val locked = File(files, "locked.bin").also { it.writeText("x") }
        check(locked.setReadable(false) && !locked.canRead()) { "These tests don't run as root" }
        val (response, _) = handler.handle(Read(11, "/data/data/org.pkg/files/locked.bin", 0, 10))
        assertEquals(FailureCode.IO, assertIs<Failure>(response).code)
    }

    @Test
    fun walkListsRelativePaths() {
        val paths = entries(Walk(2, "/data/data/org.pkg/files", 12)).map { it.path }.toSet()
        assertTrue("GC/USA/Card A/01-GZLE-x.gci" in paths, paths.toString())
        assertTrue("digits.txt" in paths)
        assertTrue("GC" in paths)
    }

    @Test
    fun walkGivesSizeAndTime() {
        val digits = entries(Walk(2, "/data/data/org.pkg/files", 12)).single { it.path == "digits.txt" }
        assertEquals(10, digits.size)
        assertEquals(File(files, "digits.txt").lastModified(), digits.mtimeMs)
        assertEquals(false, digits.isDirectory)
    }

    @Test
    fun walkStopsAtDepth() {
        val paths = entries(Walk(2, "/data/data/org.pkg/files", 2)).map { it.path }
        assertTrue("a/b" in paths)
        assertTrue(paths.none { it.startsWith("a/b/c") }, paths.toString())
    }

    @Test
    fun danglingSymlinkDoesNotEndTheWalk() {
        val card = File(files, "GC/USA/Card A")
        Files.createSymbolicLink(File(card, "gone.gci").toPath(), File(root, "removed sd card").toPath())
        val walked = entries(Walk(4, "/data/data/org.pkg/files/GC", 12)).map { it.path }
        assertTrue("USA/Card A/01-GZLE-x.gci" in walked)
    }

    @Test
    fun fileDeletedDuringAWalkIsSkipped() {
        // A link to nothing stands in for a file deleted between the listing and its stat.
        val card = File(files, "GC/USA/Card A")
        Files.createSymbolicLink(File(card, "gone.gci").toPath(), File(root, "removed").toPath())
        assertEquals(
            listOf("01-GZLE-x.gci"),
            entries(ListDir(3, "/data/data/org.pkg/files/GC/USA/Card A")).map { it.path },
        )
    }

    @Test
    fun requestThatThrowsAnswersAFailure() {
        val broken =
            HelperRequestHandler(
                policy = { error("no volumes yet") },
                onHello = { HelloOk(it.id, HelperProtocol.VERSION, 7, "external", 1_000) },
                onWatch = {},
                files = ownership,
                emulators = NoControl,
            )
        assertEquals(
            Failure(5, FailureCode.IO, "no volumes yet"),
            broken.handle(Stat(5, "/data/data/org.pkg/files")).first,
        )
    }

    private object NoControl : EmulatorControl {
        override fun knows(pkg: String) = true

        override fun seesApps() = true

        override fun running(
            look: Collection<String>,
            end: Boolean,
            besides: Int?,
        ) = emptySet<String>()

        override fun ack(
            pkg: String,
            pid: Int,
        ) = false

        override fun resume(
            pkg: String,
            pid: Int,
        ) = Unit

        override fun releaseAll() = Unit

        override fun grants(pkg: String): FolderGrants? = null

        override fun allowOverlay() = true

        override fun setBootLine(enabled: Boolean) = false
    }

    @Test
    fun listDirGivesChildren() {
        assertEquals(
            listOf("01-GZLE-x.gci"),
            entries(ListDir(3, "/data/data/org.pkg/files/GC/USA/Card A")).map { it.path },
        )
    }

    @Test
    fun statOfFile() {
        val entry = assertIs<StatResult>(handler.handle(Stat(4, "/data/data/org.pkg/files/digits.txt")).first).entry
        assertEquals(10, entry?.size)
    }

    @Test
    fun statOfAFolderHasNoSize() {
        val entry = assertIs<StatResult>(handler.handle(Stat(4, "/data/data/org.pkg/files")).first).entry
        assertEquals(true, entry?.isDirectory)
        assertEquals(0L, entry?.size)
    }

    @Test
    fun statOfMissingIsNull() {
        assertNull(assertIs<StatResult>(handler.handle(Stat(4, "/data/data/org.pkg/files/none")).first).entry)
    }

    @Test
    fun readReturnsSlice() {
        val (response, bytes) = handler.handle(Read(5, "/data/data/org.pkg/files/digits.txt", 3, 4))
        assertEquals(false, assertIs<Data>(response).eof)
        assertEquals("3456", bytes.decodeToString())
    }

    @Test
    fun readAtEndIsEof() {
        val (response, bytes) = handler.handle(Read(5, "/data/data/org.pkg/files/digits.txt", 6, 4))
        assertEquals(true, assertIs<Data>(response).eof)
        assertEquals("6789", bytes.decodeToString())
    }

    @Test
    fun readClampsLength() {
        File(files, "big.bin").writeBytes(ByteArray(FrameCodec.MAX_PAYLOAD + 10))
        val (response, bytes) = handler.handle(Read(5, "/data/data/org.pkg/files/big.bin", 0, Int.MAX_VALUE))
        assertEquals(FrameCodec.MAX_PAYLOAD, bytes.size)
        assertEquals(false, assertIs<Data>(response).eof)
    }

    @Test
    fun readsOfWhatIsntThereOrIsntAFileAreRefused() {
        val read = { path: String, offset: Long -> handler.handle(Read(5, path, offset, 4)).first }
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(read("/data/data/org.pkg/files/digits.txt", -1)).code)
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(read("/data/data/org.pkg/files/none/x.gci", 0)).code)
        // A file where a folder should be.
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(read("/data/data/org.pkg/files/digits.txt/x", 0)).code)
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(read("/data/data/org.pkg", 0)).code)
        assertNull(assertIs<Text>(handler.handle(ReadText(6, "/data/data/org.pkg/files/GC")).first).text)
    }

    @Test
    fun theAllowedFolderItselfCanBeListed() {
        val entries = assertIs<Entries>(handler.handle(ListDir(7, "/data/data/org.pkg")).first).entries
        assertEquals(listOf("files"), entries.map { it.path })
        assertIs<StatResult>(handler.handle(Stat(8, "/data/data/org.pkg")).first)
        assertEquals(
            FailureCode.NOT_FOUND,
            assertIs<Failure>(handler.handle(ListDir(9, "/data/data/org.pkg/none")).first).code,
        )
    }

    @Test
    fun removeInAMissingFolderIsNotFound() {
        val response = handler.handle(RemoveFile(10, "/data/data/org.pkg/files/none/x.gci")).first
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(response).code)
    }

    @Test
    fun readOfFolderIsBadRequest() {
        val (response, _) = handler.handle(Read(5, "/data/data/org.pkg/files/GC", 0, 4))
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(response).code)
    }

    @Test
    fun readTextGivesTheFile() {
        val (response, _) = handler.handle(ReadText(6, "/data/data/org.pkg/files/digits.txt"))
        assertEquals("0123456789", assertIs<Text>(response).text)
    }

    @Test
    fun readTextOfMissingIsNull() {
        assertNull(assertIs<Text>(handler.handle(ReadText(6, "/data/data/org.pkg/files/none.ini")).first).text)
    }

    @Test
    fun readTextOfHugeFileIsBadRequest() {
        File(files, "huge.ini").writeBytes(ByteArray(HelperRequestHandler.MAX_TEXT + 1))
        val (response, _) = handler.handle(ReadText(6, "/data/data/org.pkg/files/huge.ini"))
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(response).code)
    }

    @Test
    fun rejectedPathIsFailure() {
        val (response, _) = handler.handle(Read(7, "/data/data/other/x", 0, 1))
        val expected = Failure(7, FailureCode.REJECTED_PATH, "/data/data/other/x is outside the allowed folders")
        assertEquals(expected, response)
    }

    @Test
    fun missingFileIsNotFound() {
        val (response, _) = handler.handle(Read(8, "/data/data/org.pkg/files/none", 0, 1))
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(response).code)
    }

    @Test
    fun watchPassesPackages() {
        assertEquals(Ok(9), handler.handle(Watch(9, listOf("org.dolphinemu.dolphinemu"))).first)
        assertEquals(Watch(9, listOf("org.dolphinemu.dolphinemu")), watch)
    }

    @Test
    fun stopLetsHeldEmulatorsRun() {
        assertEquals(Ok(10), handler.handle(Stop(10)).first)
        assertEquals(listOf("release all"), order)
    }

    @Test
    fun writeKeepsTheTimeItIsGiven() {
        val request = WriteFile(1, "/data/data/org.pkg/files/digits.txt", 0, true, mtimeMs = 1_700_000_000_000)
        assertIs<Ok>(handler.handle(request, "abc".encodeToByteArray()).first)
        assertEquals(1_700_000_000_000, File(files, "digits.txt").lastModified())
    }

    @Test
    fun writeReplacesAFileWhole() {
        assertIs<Ok>(write("/data/data/org.pkg/files/digits.txt", 0, true, "abc"))
        assertEquals("abc", File(files, "digits.txt").readText())
        assertEquals(false, File(files, "digits.txt.savehalla-part").exists())
    }

    @Test
    fun clientThatGoesAwayLeavesNoPart() {
        write("/data/data/org.pkg/files/digits.txt", 0, false, "ab")
        handler.close()
        assertFalse(File(files, "digits.txt.savehalla-part").exists())
        assertEquals("0123456789", File(files, "digits.txt").readText())
    }

    @Test
    fun partIsOwnedLikeItsFileFromTheStart() {
        write("/data/data/org.pkg/files/digits.txt", 0, false, "ab")
        assertEquals(listOf("file digits.txt -> digits.txt.savehalla-part"), ownership.calls)
    }

    @Test
    fun linkPlantedAsThePartIsNotFollowed() {
        val elsewhere = File(root, "elsewhere.txt").also { it.writeText("keep") }
        Files.createSymbolicLink(File(files, "digits.txt.savehalla-part").toPath(), elsewhere.toPath())
        assertIs<Ok>(write("/data/data/org.pkg/files/digits.txt", 0, true, "abc"))
        assertEquals("keep", elsewhere.readText())
        assertEquals("abc", File(files, "digits.txt").readText())
    }

    @Test
    fun linkSwappedInForThePartIsNotFollowed() {
        // As long as the part written so far, so only the link check can refuse it.
        val elsewhere = File(root, "elsewhere.txt").also { it.writeText("ke") }
        write("/data/data/org.pkg/files/digits.txt", 0, false, "ab")
        val part = File(files, "digits.txt.savehalla-part").toPath()
        Files.delete(part)
        Files.createSymbolicLink(part, elsewhere.toPath())
        assertIs<Failure>(write("/data/data/org.pkg/files/digits.txt", 2, true, "cd"))
        assertEquals("ke", elsewhere.readText())
        assertEquals("0123456789", File(files, "digits.txt").readText())
    }

    private val allowed =
        PathPolicy(setOf("org.pkg"), listOf(Volume("/storage/emulated/0", "/data/media/0")), root.path)

    private fun handlerWith(
        policy: () -> PathPolicy,
        files: HelperFiles = ownership,
    ) = HelperRequestHandler(
        policy = policy,
        onHello = { HelloOk(it.id, HelperProtocol.VERSION, 7, "external", 1_000) },
        onWatch = {},
        files = files,
        emulators = NoControl,
    )

    /** Moves [folder] aside and puts a link to [to] at its name, as an emulator racing the helper could. */
    private fun swapForLink(
        folder: File,
        to: File,
    ) {
        Files.move(folder.toPath(), File(folder.parentFile, folder.name + ".moved").toPath())
        Files.createSymbolicLink(folder.toPath(), to.toPath())
    }

    @Test
    fun folderSwappedForALinkAfterTheCheckIsRefused() {
        val outside = File(root, "outside").apply { mkdirs() }
        File(files, "GC").mkdirs()
        var swapped = false
        // Right after the check: at the helper's next look at the policy, or as it opens the allowed folder.
        val swap = {
            if (!swapped) swapForLink(File(files, "GC"), outside)
            swapped = true
        }
        var looks = 0
        val racing =
            handlerWith(
                {
                    if (++looks == 2) swap()
                    allowed
                },
                object : HelperFiles by ownership {
                    override fun open(root: File): Int {
                        swap()
                        return ownership.open(root)
                    }
                },
            )
        val write = WriteFile(1, "/data/data/org.pkg/files/GC/save.gci", 0, true)
        assertIs<Failure>(racing.handle(write, "gci".encodeToByteArray()).first)
        assertEquals(emptyList(), outside.list().orEmpty().toList())
    }

    @Test
    fun readThroughAFolderSwappedForALinkIsRefused() {
        val outside = File(root, "outside").apply { mkdirs() }
        File(outside, "save.gci").writeText("secret")
        File(files, "GC").mkdirs()
        File(files, "GC/save.gci").writeText("mine")
        val racing =
            handlerWith(
                { allowed },
                object : HelperFiles by ownership {
                    override fun open(root: File): Int {
                        swapForLink(File(files, "GC"), outside)
                        return ownership.open(root)
                    }
                },
            )
        val (response, bytes) = racing.handle(Read(1, "/data/data/org.pkg/files/GC/save.gci", 0, 100))
        assertIs<Failure>(response)
        assertFalse("secret" in bytes.decodeToString())
    }

    @Test
    fun fifoIsRefused() {
        val fifo = File(files, "pipe.gci")
        check(ProcessBuilder("mkfifo", fifo.path).start().waitFor() == 0) { "mkfifo failed" }
        val answer = AtomicReference<HelperResponse>()
        val reader = thread { answer.set(handler.handle(Read(1, "/data/data/org.pkg/files/pipe.gci", 0, 10)).first) }
        reader.join(FIFO_WAIT_MS)
        val stuck = reader.isAlive
        if (stuck) {
            // Lets the stuck open through, so the thread ends.
            FileOutputStream(fifo).close()
            reader.join()
        }
        assertFalse(stuck, "the read waited on the pipe")
        assertIs<Failure>(answer.get())
    }

    @Test
    fun ownerFailureFailsTheWrite() {
        ownership.failure = OwnerUnsupported("EPERM")
        assertIs<Failure>(write("/data/data/org.pkg/files/digits.txt", 0, true, "abc"))
        assertEquals("0123456789", File(files, "digits.txt").readText())
        assertFalse(File(files, "digits.txt.savehalla-part").exists())
        // A folder made for the write goes again too: root made it, and it has no owner.
        assertIs<Failure>(write("/data/data/org.pkg/files/New/save.gci", 0, true, "gci"))
        assertFalse(File(files, "New").exists())
    }

    @Test
    fun fatVolumesSkipTheOwner() {
        val card = File(root, "mnt/media_rw/1234-5678/Android/data/org.pkg/files").apply { mkdirs() }
        val sd = Volume("/storage/1234-5678", "/mnt/media_rw/1234-5678", ownerless = true)
        val handler = handlerWith({ PathPolicy(setOf("org.pkg"), listOf(sd), root.path) })
        val path = "/storage/1234-5678/Android/data/org.pkg/files/save.gci"
        ownership.failure = OwnerUnsupported("EPERM")
        assertIs<Ok>(handler.handle(WriteFile(1, path, 0, true), "gci".encodeToByteArray()).first)
        assertEquals("gci", File(card, "save.gci").readText())
        // Any other failure still fails the write there.
        ownership.failure = IOException("EIO")
        assertIs<Failure>(handler.handle(WriteFile(2, path, 0, true), "new".encodeToByteArray()).first)
        assertEquals("gci", File(card, "save.gci").readText())
    }

    @Test
    fun fileTimeFailureIsReported() {
        val writer = HelperFileWriter({ allowed }, ownership) { _, _, _ -> throw IOException("Couldn't set the time") }
        assertFailsWith<IOException> {
            writer.write(
                WriteFile(1, "/data/data/org.pkg/files/digits.txt", 0, true, mtimeMs = 1234),
                "abc".encodeToByteArray(),
            )
        }
        assertEquals("0123456789", File(files, "digits.txt").readText())
        assertFalse(File(files, "digits.txt.savehalla-part").exists())
    }

    @Test
    fun writeIsForcedBeforeTheRename() {
        val log = mutableListOf<String>()
        val digits = File(files, "digits.txt")
        val writer =
            HelperFileWriter({ allowed }, ownership) { part, path, mtimeMs ->
                settle(RecordingChannel(part, log) { digits.readText() }, path, mtimeMs)
            }
        writer.write(WriteFile(1, "/data/data/org.pkg/files/digits.txt", 0, false), "ab".encodeToByteArray())
        assertEquals(emptyList(), log)
        writer.write(
            WriteFile(2, "/data/data/org.pkg/files/digits.txt", 2, true, mtimeMs = 1234),
            "c".encodeToByteArray(),
        )
        assertEquals(listOf("force(true) 0123456789"), log)
        assertEquals("abc", digits.readText())
        assertEquals(1234, digits.lastModified())
    }

    @Test
    fun writeInPartsFinishesOnTheLast() {
        assertIs<Ok>(write("/data/data/org.pkg/files/digits.txt", 0, false, "ab"))
        assertEquals("0123456789", File(files, "digits.txt").readText())
        assertIs<Ok>(write("/data/data/org.pkg/files/digits.txt", 2, true, "cd"))
        assertEquals("abcd", File(files, "digits.txt").readText())
    }

    @Test
    fun unfinishedWriteLeavesTheFileAlone() {
        write("/data/data/org.pkg/files/GC/USA/Card A/01-GZLE-x.gci", 0, false, "new")
        assertEquals("gci", File(files, "GC/USA/Card A/01-GZLE-x.gci").readText())
    }

    @Test
    fun partOutOfOrderIsRefused() {
        assertEquals(
            FailureCode.BAD_REQUEST,
            assertIs<Failure>(write("/data/data/org.pkg/files/digits.txt", 4, false, "ab")).code,
        )
        write("/data/data/org.pkg/files/digits.txt", 0, false, "ab")
        assertEquals(
            FailureCode.BAD_REQUEST,
            assertIs<Failure>(write("/data/data/org.pkg/files/digits.txt", 5, true, "cd")).code,
        )
        assertEquals("0123456789", File(files, "digits.txt").readText())
    }

    @Test
    fun writeOverAFolderIsRefused() {
        assertEquals(
            FailureCode.BAD_REQUEST,
            assertIs<Failure>(write("/data/data/org.pkg/files/GC", 0, true, "x")).code,
        )
    }

    @Test
    fun writeKeepsTheOldFilesOwner() {
        write("/data/data/org.pkg/files/digits.txt", 0, true, "abc")
        assertEquals(listOf("file digits.txt -> digits.txt.savehalla-part"), ownership.calls)
    }

    @Test
    fun newFileAndFoldersTakeTheirFoldersOwner() {
        assertIs<Ok>(write("/data/data/org.pkg/files/GC/EUR/Card A/01-GZLP-x.gci", 0, true, "gci"))
        assertEquals("gci", File(files, "GC/EUR/Card A/01-GZLP-x.gci").readText())
        assertEquals(
            listOf("folder GC -> EUR", "folder EUR -> Card A", "folder Card A -> 01-GZLP-x.gci.savehalla-part"),
            ownership.calls,
        )
    }

    @Test
    fun writeOutsideAllowedFoldersIsRefused() {
        assertEquals(
            FailureCode.REJECTED_PATH,
            assertIs<Failure>(write("/data/data/other/files/x.gci", 0, true, "x")).code,
        )
        assertEquals(false, File(root, "data/data/other").exists())
    }

    @Test
    fun writeIntoAMissingAppFolderFails() {
        assertEquals(FailureCode.IO, assertIs<Failure>(write("/data/user/0/org.pkg/files/x.gci", 0, true, "x")).code)
        assertEquals(false, File(root, "data/user/0/org.pkg").exists())
    }

    @Test
    fun removeDeletesAFile() {
        assertIs<Ok>(handler.handle(RemoveFile(2, "/data/data/org.pkg/files/digits.txt")).first)
        assertEquals(false, File(files, "digits.txt").exists())
    }

    @Test
    fun removeOfAMissingFileIsNotFound() {
        val (response, _) = handler.handle(RemoveFile(3, "/data/data/org.pkg/files/none.txt"))
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(response).code)
    }

    @Test
    fun aFolderIsMadeWithTheFoldersAboveIt() {
        val response = handler.handle(MakeFolder(5, "/data/data/org.pkg/files/data/replay_")).first
        assertIs<Ok>(response)
        assertTrue(File(files, "data/replay_").isDirectory)
        assertEquals(emptyList(), File(files, "data/replay_").list().orEmpty().toList())
    }

    @Test
    fun aFolderThatIsThereAlreadyIsFine() {
        assertIs<Ok>(handler.handle(MakeFolder(5, "/data/data/org.pkg/files/GC")).first)
        assertTrue(File(files, "GC").isDirectory)
    }

    @Test
    fun aFolderIsNotMadeInPlaceOfAFile() {
        val response = handler.handle(MakeFolder(5, "/data/data/org.pkg/files/digits.txt")).first
        assertEquals(FailureCode.IO, assertIs<Failure>(response).code)
        assertEquals("0123456789", File(files, "digits.txt").readText())
    }

    @Test
    fun aFolderOutsideTheAllowedOnesIsRefused() {
        val response = handler.handle(MakeFolder(5, "/data/data/org.other/files/x")).first
        assertEquals(FailureCode.REJECTED_PATH, assertIs<Failure>(response).code)
    }

    @Test
    fun removeOfAFolderIsRefused() {
        val (response, _) = handler.handle(RemoveFile(4, "/data/data/org.pkg/files/GC"))
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(response).code)
        assertTrue(File(files, "GC").isDirectory)
    }

    @Test
    fun watchPassesThePackagesToHold() {
        assertIs<Ok>(handler.handle(Watch(5, listOf("org.pkg", "other"), hold = listOf("org.pkg"))).first)
        assertEquals(Watch(5, listOf("org.pkg", "other"), listOf("org.pkg")), watch)
    }

    @Test
    fun ackAnswersWhileHeld() {
        assertIs<Ok>(handler.handle(Ack(6, "org.pkg", 7)).first)
    }

    @Test
    fun ackAfterTheHoldEndedIsNotFound() {
        val (response, _) = handler.handle(Ack(6, "org.pkg", 8))
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(response).code)
    }

    @Test
    fun resumeReleasesTheHold() {
        assertIs<Ok>(handler.handle(Resume(7, "org.pkg", 7)).first)
        assertEquals(listOf("org.pkg" to 7), resumed)
    }

    @Test
    fun runningNamesTheRunningEmulators() {
        assertEquals(RunningPackages(8, listOf("org.pkg")), handler.handle(Running(8)).first)
    }

    @Test
    fun runningLooksAtTheNamedPackagesWithoutChangingTheWatch() {
        handler.handle(Running(8, listOf("org.emu")))
        assertEquals(listOf("org.emu"), looked)
        assertEquals(false, ends)
        assertNull(left)
        handler.handle(Running(9, listOf("org.emu"), end = true, besides = 41))
        assertEquals(true, ends)
        assertEquals(41, left)
        assertNull(watch)
    }

    @Test
    fun allowOverlayOnlyNamesThisApp() {
        // The request names no package: the helper only ever lets its own app draw over others.
        assertEquals(Ok(9), handler.handle(AllowOverlay(9)).first)
        assertEquals(1, overlays)
    }

    @Test
    fun overlayRefusedIsAFailure() {
        // appops failing, or the device not allowing it, must reach the app, which then leaves a conflict.
        overlayAllowed = false
        assertIs<Failure>(handler.handle(AllowOverlay(9)).first)
    }

    @Test
    fun bootLineRequestReachesTheBootScript() {
        assertEquals(Ok(10), handler.handle(SetBootLine(10, enabled = true)).first)
        assertEquals(Ok(11), handler.handle(SetBootLine(11, enabled = false)).first)
        assertEquals(listOf(true, false), bootLines)
    }

    @Test
    fun noBootScriptIsNotFound() {
        bootScript = false
        val answer = handler.handle(SetBootLine(12, enabled = true)).first
        assertEquals(FailureCode.NOT_FOUND, (answer as Failure).code)
    }
}

/** How long a read may take before the test counts it as stuck on the pipe. */
private const val FIFO_WAIT_MS = 2_000L
