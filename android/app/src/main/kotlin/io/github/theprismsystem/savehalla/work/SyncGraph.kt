package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings.Global
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.account.AccountRepository
import io.github.theprismsystem.savehalla.account.TokenVault
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.upgraded
import io.github.theprismsystem.savehalla.core.data.DataChoice
import io.github.theprismsystem.savehalla.core.data.DataFolder
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.installed
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.emulators.InstalledEmulators
import io.github.theprismsystem.savehalla.core.files.Leftovers
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.library.CartIdentifier
import io.github.theprismsystem.savehalla.core.library.DiscHeaders
import io.github.theprismsystem.savehalla.core.library.GameKeys
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.Ps3Packages
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.library.SwitchFiles
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.CatalogProgress
import io.github.theprismsystem.savehalla.core.match.CatalogReads
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.share.agreedBy
import io.github.theprismsystem.savehalla.core.start.StartCommand
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.StatusInput
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.core.status.WaitingUploads
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.AgeNotes
import io.github.theprismsystem.savehalla.core.sync.CopyAges
import io.github.theprismsystem.savehalla.core.sync.CopyTrust
import io.github.theprismsystem.savehalla.core.sync.EmulatorLocks
import io.github.theprismsystem.savehalla.core.sync.EmulatorSync
import io.github.theprismsystem.savehalla.core.sync.PullEnvironment
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SharedCopies
import io.github.theprismsystem.savehalla.core.sync.SyncClock
import io.github.theprismsystem.savehalla.core.sync.SyncStores
import io.github.theprismsystem.savehalla.core.sync.Uptime
import io.github.theprismsystem.savehalla.core.sync.forgetServer
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.helper.HelperClient
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.sigil.SaveTools
import io.github.theprismsystem.savehalla.sigil.SigilGameIdentifier
import io.github.theprismsystem.savehalla.start.Connection
import io.github.theprismsystem.savehalla.start.HelperLauncher
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.ScriptStarter
import io.github.theprismsystem.savehalla.start.Starter
import io.github.theprismsystem.savehalla.start.SuStarter
import io.github.theprismsystem.savehalla.start.ThorServiceStarter
import io.github.theprismsystem.savehalla.update.AppUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File

/** The app's stores and services, built once per process. */
@DeviceOnly
class SyncGraph private constructor(
    context: Context,
) {
    /** The folders of the SD cards that are in, as the emulators see them. */
    val sdCards: () -> List<String> =
        context.getSystemService(StorageManager::class.java).let { storage ->
            {
                storage.storageVolumes
                    .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
                    .mapNotNull { it.directory?.path }
            }
        }
    private val filesDir = context.filesDir
    private val cacheDir = context.cacheDir
    private val packageName = context.packageName
    private val appContext = context.applicationContext
    private val helperClient = HelperClient(context)

    /** Hears of each change to the stores the player's folder has a copy of. */
    val dataChanged = Channel<Unit>(Channel.CONFLATED)

    // Before the stores, which tell it when one of them had to start over.
    val notifier = Notifier(context)
    val settings = store("settings.json", Settings.serializer()) { Settings() }
    val records = store("records.json", SyncRecords.serializer(), SyncRecords::upgraded) { SyncRecords() }
    val library = store("library.json", LibraryIndex.serializer()) { LibraryIndex(emptyList()) }
    val answers = store("answers.json", MatchAnswers.serializer()) { MatchAnswers() }
    val times = store("refresh-times.json", RefreshTimes.serializer()) { RefreshTimes() }
    val catalog = store("catalog.json", CatalogCache.serializer()) { CatalogCache() }
    val pending = store("pending-answers.json", PendingAnswers.serializer()) { PendingAnswers() }
    val waiting = store("waiting-uploads.json", WaitingUploads.serializer()) { WaitingUploads() }

    /** The saves kept the same in several emulators. */
    val shared = store("share.json", ShareRecords.serializer()) { ShareRecords() }

    /** The game each emulator's run is uploading now, by package. */
    val uploading = MutableStateFlow<Map<String, String>>(emptyMap())

    /** The games sent to RomM because it lacked them. */
    val uploads = store("uploads.json", UploadRecords.serializer()) { UploadRecords() }

    /** What each emulator's run is doing now, by package. */
    val steps = MutableStateFlow<Map<String, SyncStep>>(emptyMap())

    /** The scan of the game folders under way, if any. */
    val scanning = MutableStateFlow<ScanProgress?>(null)

    /** The read of RomM's list of games under way, if any. */
    val listing = MutableStateFlow<CatalogProgress?>(null)

    /** Shared by all syncs, so they read RomM's list once between them. */
    val catalogReads = CatalogReads(onProgress = { listing.value = it })

    /** What encrypted games are read with, once a sync found it in an emulator. */
    val keys = GameKeys()

    /** The game file being sent to RomM now, by path. */
    val uploadingGame = MutableStateFlow<String?>(null)

    /**
     * Whether the helper is known to be running. False until a start, a sync or the status service
     * says so, and false again once starting or reaching it fails.
     */
    val helperRunning = MutableStateFlow(false)

    /** Tells the player of work that failed. For [scope] and that of each view model. */
    val failures = failedWork(context)

    /** Why the last start of the helper didn't work, for the player. Null once it runs, or before any start. */
    val helperProblem = MutableStateFlow<LaunchResult?>(null)

    /** The problem the player was last notified of. Null once the helper runs. */
    val helperTold = MutableStateFlow<LaunchResult?>(null)

    /** Has a running helper told the settings again. */
    val tellHelper: () -> Unit = { StartHelperWorker.enqueue(appContext, ifRunning = true) }

    /** For work that must finish although the screen that started it closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + failures)

    /** Taken by whatever reads and writes an emulator's saves, and under [GAME_UPLOADS] by the game uploads. */
    val locks = EmulatorLocks()
    val stores = SyncStores(settings, records, library, answers, times)
    val account =
        AccountRepository(
            settings,
            TokenVault(context),
            onSignOut = {
                UploadGamesWorker.cancel(context)
                // Or it goes on pausing the emulators it was told to hold as they start.
                StartHelperWorker.enqueue(context, ifRunning = true)
            },
            // Closes seen while RomM refused the token were skipped. Back those emulators up now.
            onSignedIn = { now ->
                now.watched.filter(now::backsUp).forEach { SyncEmulatorWorker.enqueue(context, it) }
                // Signing out cancelled the twice-daily upload the switch still asks for.
                if (now.uploadGames) UploadGamesWorker.schedule(context)
                if (now.backupStarted) StartHelperWorker.enqueue(context)
            },
            onRefused = { StartHelperWorker.enqueue(context, ifRunning = true) },
        ) { change ->
            WorkManager.getInstance(context).cancelAllWorkByTag(SyncEmulatorWorker.TAG)
            UploadGamesWorker.cancel(context)
            // Work under way still writes the old server's IDs to the records until it stops.
            runBlocking {
                locks.withAllIdle {
                    stores.forgetServer(catalog)
                    catalogReads.forget()
                    pending.write(PendingAnswers())
                    waiting.write(WaitingUploads())
                    uploads.write(UploadRecords())
                    change()
                }
            }
        }
    private val shipped = DefinitionLoader.loadAll(extraDefinitions(context))

    init {
        scope.launch { Leftovers.clear(cacheDir, System.currentTimeMillis()) }
        scope.launch { if (ScriptStarter().deleteLeftOver()) StartFileWorker.enqueue(appContext, isNew = false) }
    }

    /** Looked at anew each time, as the player can install an app while SaveHalla runs. */
    val definitions: List<EmulatorDefinition> get() = shipped.installed(labelOf)
    private val http = OkHttpClient()

    /** SaveHalla's own updates. */
    val updates by lazy {
        AppUpdates(context.applicationContext, store("updates.json", UpdateState.serializer()) { UpdateState() }, http)
    }

    /** Queues a check of each emulator that backs up. One that runs is skipped. */
    val checkAll: (Settings) -> Unit = { now ->
        now.watched.filter(now::backsUp).forEach { SyncEmulatorWorker.enqueue(context, it, check = true) }
    }

    /** As [checkAll], for a helper that just started, but without the emulators whose sync is under way or waits. */
    val catchUpAll: (Settings) -> Unit = { now ->
        PutBackWorker.enqueue(context)
        now.watched.filter(now::backsUp).forEach {
            SyncEmulatorWorker.enqueue(context, it, check = true, catchUp = true)
        }
    }

    /** A client for the signed-in server, or null before sign-in. */
    fun romm(): RommClient? {
        val server = settings.read().serverUrl
        return server?.toHttpUrlOrNull()?.let { RommClient(it, { account.tokenFor(server) }, http) }
    }

    /** Copies of saves kept before a pull replaces them. */
    val safety: SafetyCopies =
        SafetyCopies(
            File(filesDir, DataFolder.SAFETY),
            System::currentTimeMillis,
            CopyAges(store("copy-ages.json", AgeNotes.serializer()) { AgeNotes() }) {
                Uptime(
                    Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0),
                    SystemClock.elapsedRealtime(),
                )
            },
            SharedCopies(
                { data.current?.takeIf { data.missing == null }?.let { File(it, DataFolder.SAFETY) } },
                store("copy-trust.json", CopyTrust.serializer()) { CopyTrust() },
            ),
        ) { if (settings.read().keepBackups) null else SafetyCopies.KEEP_MS }

    /** Where the player keeps SaveHalla's data. */
    val dataChoice = store("data-folder.json", DataChoice.serializer()) { DataChoice() }
    val data: DataFolder = DataFolder(filesDir, dataChoice, safety)

    /** The settings as a sync takes them: RomM has one save of a game once all its emulators have it. */
    val syncSettings: () -> Settings = { settings.read().agreedBy(shared.read(), records.read()) }

    /** Copies saves between the emulators. Those that got one back it up. */
    val shares by lazy {
        SaveShares(this, File(cacheDir, "share")) { changed ->
            val now = settings.read()
            changed.filter(now::backsUp).forEach { SyncEmulatorWorker.enqueue(context.applicationContext, it) }
        }
    }

    /** Pulls for [pkg], restoring saves through [session]. */
    fun pullRunner(
        client: RommClient,
        session: HelperSession,
        pkg: String,
    ) = PullRunner(
        client.sync,
        SaveTools.restorer(session),
        records,
        syncSettings,
        PullEnvironment(
            safety,
            System::currentTimeMillis,
            File(cacheDir, "pull/$pkg"),
            drives = DriveSaves(SaveTools.collector(session), SaveTools.restorer(session)),
            collector = SaveTools.collector(session),
        ),
    )

    /** Lists and reads the games. Everything that reads them uses this, so that all know a game by the same ID. */
    val scanner get() =
        LibraryScanner(
            definitions,
            CartIdentifier(DiscHeaders(Ps3Packages(SwitchFiles(SigilGameIdentifier(keys), keys)))),
            filesAccess = Environment::isExternalStorageManager,
            onProgress = { scanning.value = it },
            keys = keys,
        )

    /** One emulator's sync, reading its saves through [collector]. */
    fun emulatorSync(
        client: RommClient,
        collector: SaveCollector,
    ) = EmulatorSync(
        stores,
        definitions,
        scanner,
        CatalogSync(client, catalog, catalogReads),
        collector,
        SyncClock(System::currentTimeMillis) { delay(it) },
    )

    /** A client for [url] that sends no token, for checking a server and signing in to it. */
    fun signInClient(url: HttpUrl): RommClient = RommClient(url, { null }, http)

    /** The ways of starting the helper this app knows, tried in this order after the preferred one. */
    fun starters(): List<Starter> =
        listOf(
            ThorServiceStarter(),
            SuStarter(),
            ScriptStarter(onWritten = {
                StartFileWorker.enqueue(appContext, isNew = true)
            }),
        )

    /**
     * Starts and connects to the helper. A session made here reaches the folders of [pkg] alone, or
     * of no emulator without it. So one emulator's settings and links can't lead a sync into
     * another's folder.
     */
    fun launcher(
        scope: CoroutineScope,
        pkg: String? = null,
    ): HelperLauncher {
        val version = BuildConfig.VERSION_CODE.toLong()
        return HelperLauncher(
            starters = starters(),
            connection = Connection({ helperClient.connect(scope) }, helperClient::inTheWay),
            appVersionCode = version,
            packages = { listOfNotNull(pkg) },
            command = { StartCommand.build(packageName, it, version) },
        )
    }

    /** Definitions shipped as assets: only debug builds have any, the end-to-end test's stand-in emulator. */
    private fun extraDefinitions(context: Context): List<String> =
        context.assets.list(EXTRA_DEFINITIONS).orEmpty().filter { it.endsWith(".json") }.map { name ->
            context.assets
                .open("$EXTRA_DEFINITIONS/$name")
                .bufferedReader()
                .use { it.readText() }
        }

    /** The name Android shows for an app, or null when it isn't installed. */
    private val labelOf: (String) -> String? = { pkg -> PackageVersions.app(context, pkg)?.label }

    /** What to call the emulator, as [InstalledEmulators.nameOf]. */
    fun nameOf(pkg: String): String = InstalledEmulators.nameOf(pkg, definitions, labelOf)

    /** Shared, as the Status screen and the notification both count from it. */
    val statusCache = StatusCache(this)

    /** What the summary sentence needs. [uploading] names the games in flight. */
    fun statusInput(
        sync: List<WorkInfo>,
        uploading: List<String> = emptyList(),
        notBackedUp: Int = statusCache.notBackedUp(),
    ): StatusInput {
        val running =
            sync
                .filter { it.state == WorkInfo.State.RUNNING }
                .flatMap(::packagesOf)
                .map(::nameOf)
                .distinct()
        return StatusInput(
            helperRunning = helperRunning.value,
            signedOut = settings.read().account is Account.TokenRefused,
            uploading = uploading,
            checking = running,
            // Two jobs of one emulator are one wait.
            waiting = sync.queuedPackages().size,
            needsAnswer = StatusModel.needsAnswer(pending.read(), records.read(), settings.read(), shared.read()),
            failing = StatusModel.failing(records.read(), settings.read().watched),
            noted = StatusModel.noted(records.read(), settings.read().watched),
            filesAccess = Environment.isExternalStorageManager(),
            leftOut = notBackedUp,
            withoutFile = StatusModel.withoutFile(records.read(), settings.read().watched),
            scanned =
                library
                    .read()
                    .games.size
                    .takeIf { running.isNotEmpty() && times.read().libraryMs == 0L && records.read().games.isEmpty() },
            anythingUploaded =
                records
                    .read()
                    .games.values
                    .any { it.hasSynced },
        )
    }

    private fun <T> store(
        name: String,
        serializer: KSerializer<T>,
        upgrade: (T) -> T = { it },
        default: () -> T,
    ) = JsonFileStore(
        File(filesDir, name),
        serializer,
        upgrade,
        { notifier.attention(AttentionKind.STORE_RESET, null, it.name) },
        { if (name in DataFolder.FILES) dataChanged.trySend(Unit) },
        default,
    )

    companion object {
        /** The lock of the game uploads, which belong to no one emulator. */
        const val GAME_UPLOADS = "game-uploads"
        private const val EXTRA_DEFINITIONS = "emulators"

        @Volatile
        private var instance: SyncGraph? = null

        fun get(context: Context): SyncGraph =
            instance ?: synchronized(this) {
                instance ?: SyncGraph(context.applicationContext).also {
                    instance = it
                    it.keepData()
                }
            }
    }
}
