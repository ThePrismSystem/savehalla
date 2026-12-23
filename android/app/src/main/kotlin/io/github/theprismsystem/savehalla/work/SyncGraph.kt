package io.github.theprismsystem.savehalla.work

import android.content.Context
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.account.AccountRepository
import io.github.theprismsystem.savehalla.account.TokenVault
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.start.StartCommand
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.sync.SyncStores
import io.github.theprismsystem.savehalla.helper.HelperClient
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.start.HelperLauncher
import io.github.theprismsystem.savehalla.start.SuStarter
import io.github.theprismsystem.savehalla.start.ThorServiceStarter
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File

/** The app's stores and services, built once per process. */
@DeviceOnly
class SyncGraph private constructor(
    context: Context,
) {
    private val filesDir = context.filesDir
    private val packageName = context.packageName
    private val helperClient = HelperClient(context)
    val settings = store("settings.json", Settings.serializer()) { Settings() }
    val records = store("records.json", SyncRecords.serializer()) { SyncRecords() }
    val library = store("library.json", LibraryIndex.serializer()) { LibraryIndex(emptyList()) }
    val answers = store("answers.json", MatchAnswers.serializer()) { MatchAnswers() }
    val times = store("refresh-times.json", RefreshTimes.serializer()) { RefreshTimes() }
    val catalog = store("catalog.json", CatalogCache.serializer()) { CatalogCache() }
    val pending = store("pending-answers.json", PendingAnswers.serializer()) { PendingAnswers() }
    val stores = SyncStores(settings, records, library, answers, times)
    val account = AccountRepository(settings, TokenVault(context))
    val definitions: List<EmulatorDefinition> = DefinitionLoader.loadAll()
    val notifier = Notifier(context)
    private val http = OkHttpClient()

    /** A client for the signed-in server, or null before sign-in. */
    fun romm(): RommClient? =
        settings
            .read()
            .serverUrl
            ?.toHttpUrlOrNull()
            ?.let { RommClient(it, account::token, http) }

    fun launcher(scope: CoroutineScope): HelperLauncher {
        val version = BuildConfig.VERSION_CODE.toLong()
        return HelperLauncher(
            starters = listOf(ThorServiceStarter(), SuStarter()),
            connect = { helperClient.connect(scope) },
            appVersionCode = version,
            packages = { definitions.flatMap { it.packages } },
            command = { StartCommand.build(packageName, it, version) },
        )
    }

    /** The emulator's name in its definition, for the status line. */
    fun nameOf(pkg: String): String = definitions.firstOrNull { pkg in it.packages }?.name ?: pkg

    private fun <T> store(
        name: String,
        serializer: KSerializer<T>,
        default: () -> T,
    ) = JsonFileStore(File(filesDir, name), serializer, default)

    companion object {
        @Volatile
        private var instance: SyncGraph? = null

        fun get(context: Context): SyncGraph =
            instance ?: synchronized(this) { instance ?: SyncGraph(context.applicationContext).also { instance = it } }
    }
}
