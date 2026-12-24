package io.github.theprismsystem.savehalla.account

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.UploadGamesWorker
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SignInAgainDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val vault = TokenVault(app)
    private lateinit var before: Settings
    private var token: String? = null

    @Before
    fun keep() {
        before = graph.settings.read()
        token = vault.load()
    }

    @After
    fun restore() {
        graph.settings.write(before)
        val kept = token
        if (kept == null) vault.clear() else vault.save(kept)
        UploadGamesWorker.cancel(app)
        if (before.uploadGames && before.signedIn != null) UploadGamesWorker.schedule(app)
    }

    @Test
    fun signingInAgainKeepsUploadingGames() {
        graph.settings.update { it.copy(uploadGames = true, watched = emptySet()) }
        UploadGamesWorker.schedule(app)
        graph.account.signOut()
        val granted = SignInScopes.of(uploadGames = true).toSet()
        graph.account.signIn(SignInResult.SignedIn("tok", "dev-1", granted), "https://romm.example", "Thor")
        // The switch still says on, so the twice-daily upload has to be back.
        val periodic = WorkManager.getInstance(app).getWorkInfosForUniqueWork(UploadGamesWorker.NAME).get()
        assertTrue(periodic.any { !it.state.isFinished })
    }
}
