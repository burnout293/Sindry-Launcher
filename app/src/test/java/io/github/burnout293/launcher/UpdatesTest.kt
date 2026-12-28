package io.github.burnout293.launcher

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import com.sun.net.httpserver.HttpServer
import io.github.burnout293.launcher.update.Release
import io.github.burnout293.launcher.update.UpdateMode
import io.github.burnout293.launcher.update.UpdateSetup
import io.github.burnout293.launcher.update.UpdateStep
import io.github.burnout293.launcher.update.Updates
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowJobScheduler
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPackageInstaller

/** Updates, with a small server on this computer in the place of GitHub. */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class, sdk = [33], shadows = [UpdatesTest.Installer::class])
class UpdatesTest {
    private val app get() = RuntimeEnvironment.getApplication() as LauncherApp
    private val jobs get() = app.getSystemService(JobScheduler::class.java)
    private val notices get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val sessions get() = app.packageManager.packageInstaller.allSessions
    private val file get() = File(app.noBackupFilesDir, "update/new.apk")
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private var declared = emptyList<String>()
    private val asked = mutableListOf<String>()
    private val agents = mutableSetOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // What the pretend GitHub answers.
    private var code = 200
    private var tag = "v0.5.0"
    private var bytes = ByteArray(40_000) { (it % 251).toByte() }
    private var address = HOME + "v0.5.0/sindry-launcher-0.5.0.apk"
    private var size: Long? = null
    private var digest: String? = "right"
    private var cut = false

    /** Names of the files of the release: both editions, as the hub publishes them. */
    private var names = listOf("", "-legere")

    // What the phone is doing.
    private var visible = false
    private var lit = false
    private var edition = Edition.COMPLETE
    private var relayed = false

    @Before
    fun prepare() {
        server.createContext("/") { exchange ->
            asked += exchange.requestURI.path
            agents += exchange.requestHeaders.getFirst("User-Agent")
            val api = exchange.requestURI.path.startsWith("/api.github.com/")
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val body = if (!api) bytes else JSONObject().put("tag_name", tag).put("body", "Des nouveautés").put(
                "assets",
                names.fold(JSONArray()) { all, end -> all.put(
                    JSONObject().put("name", "sindry-launcher-${tag.removePrefix("v")}$end.apk").put("browser_download_url", address.replace(".apk", "$end.apk")).put("size", size ?: bytes.size.toLong())
                        .put("digest", if (digest == "right") "sha256:$sha" else digest ?: JSONObject.NULL),
                ) },
            ).toString().encodeToByteArray()
            if (!api && !exchange.requestURI.path.endsWith("/moved")) {
                // As GitHub does, the file is kept elsewhere.
                exchange.responseHeaders.add("Location", "https://objects.example.org/moved")
                exchange.sendResponseHeaders(302, -1)
            } else {
                exchange.sendResponseHeaders(code, body.size.toLong())
                exchange.responseBody.write(body, 0, if (!api && cut) body.size / 2 else body.size)
            }
            exchange.close()
        }
        server.start()
        // Before the page of this app gives way to a pretend one.
        declared = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().map { it.removePrefix("android.permission.") }
        shadowOf(app.packageManager).installPackage(info(4, "aa"))
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        archive()
        jobs.cancelAll()
    }

    @After
    fun close() = server.stop(0)

    private fun info(code: Long, signature: String, name: String = app.packageName, version: String = "0.5.0") = PackageInfo().apply {
        packageName = name
        longVersionCode = code
        versionName = version
        signingInfo = Shadow.newInstanceOf(SigningInfo::class.java).also { shadowOf(it).setSignatures(arrayOf(Signature(signature))) }
        applicationInfo = app.applicationInfo
    }

    /** What Android reads in the downloaded file. */
    private fun archive(code: Long = 5, signature: String = "aa", name: String = app.packageName, version: String = "0.5.0") =
        shadowOf(app.packageManager).setPackageArchiveInfo(file.path, info(code, signature, name, version))

    private fun updates(version: String = "0.4.0") = Updates(
        app, scope,
        UpdateSetup(
            "Sindry Launcher", version, "burnout293/Sindry-Launcher", edition::file, R.drawable.g_download, edition::versionName, { visible }, { lit },
            { PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE) },
            relays = { relayed }, relayed = { false },
        ),
    ) { URL("http://127.0.0.1:${server.address.port}/" + it.removePrefix("https://")).openConnection() as HttpURLConnection }

    /** The work goes from thread to thread: turns the main one until it is over. */
    private fun wait(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (true) {
            ShadowLooper.idleMainLooper()
            if (done()) return
            assertTrue("too long", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private fun Updates.day(): Updates {
        val job = scope.launch { work(Updates.CHECK) }
        wait { job.isCompleted }
        return this
    }

    private fun over() = wait { scope.coroutineContext[Job]!!.children.none() }

    private fun Updates.look() = apply {
        checkNow()
        over()
    }

    private fun Updates.install() = apply {
        installNow()
        // Android's answer goes to the app itself: here, the work is over once the file is given.
        over()
    }

    @Test
    fun versionsAreComparedByNumbers() {
        assertTrue(Release.newer("0.10.0", "0.9.0"))
        assertTrue(Release.newer("1.0", "0.9.9"))
        assertTrue(Release.newer("0.4.0.1", "0.4.0"))
        assertFalse(Release.newer("0.4.0", "0.4.0"))
        assertFalse(Release.newer("0.4", "0.4.0"))
        assertFalse(Release.newer("0.3.9", "0.4.0"))
        assertFalse(Release.newer("0.5.0-beta", "0.4.0"))
        assertFalse(Release.newer("", "0.4.0"))
    }

    @Test
    fun aNewVersionIsFoundAndRemembered() {
        val updates = updates().look()
        assertEquals("0.5.0", updates.state.value.found?.version)
        assertEquals("Des nouveautés", updates.state.value.found?.notes)
        assertEquals("only one request", listOf("/api.github.com/repos/burnout293/Sindry-Launcher/releases/latest"), asked)
        assertEquals("nothing about the phone", setOf("SindryLauncher"), agents)
        // The app starts again, then becomes that version.
        assertEquals("0.5.0", updates().state.value.found?.version)
        file.parentFile!!.mkdirs()
        file.writeText("x")
        updates("0.5.0").run {
            start()
            assertNull(state.value.found)
        }
        assertFalse(file.exists())
    }

    @Test
    fun nothingNewer() {
        for (old in listOf("v0.4.0", "v0.3.0", "v0.0.9")) {
            tag = old
            assertNull(old, updates().look().state.value.found)
            assertEquals("Tu as la dernière version.", updates().look().state.value.message)
        }
        tag = "v0.5.0"
        code = 404 // Nothing was ever published.
        assertEquals("Tu as la dernière version.", updates().look().state.value.message)
        for (limit in listOf(403, 429)) {
            code = limit
            assertEquals("GitHub limite les demandes. Réessaie demain.", updates().look().state.value.message)
        }
        server.stop(0)
        assertEquals("GitHub ne répond pas. Vérifie ta connexion.", updates().look().state.value.message)
        assertTrue(sessions.isEmpty())
    }

    private fun refused(why: String, loads: Boolean = true) {
        asked.clear()
        val updates = updates().look().install()
        assertEquals("Mise à jour refusée : $why. Rien n’a été installé.", updates.state.value.message)
        assertEquals("downloaded", loads, asked.size > 1)
        assertFalse("the file is gone", file.exists())
        assertTrue("nothing given to Android", sessions.isEmpty())
    }

    @Test
    fun refusesAnotherAddress() {
        for (bad in listOf("https://example.org/a.apk", "https://github.com/autre/Sindry-Launcher/releases/download/v0.5.0/a.apk", HOME + "../../../../autre/a.apk", HOME.replace("https", "http") + "a.apk")) {
            address = bad
            refused("elle ne vient pas du bon dépôt", loads = false)
        }
    }

    @Test
    fun refusesAnotherSize() {
        size = 39_999
        refused("le fichier n’a pas la bonne taille")
        size = 40_001
        refused("le fichier n’a pas la bonne taille")
        size = 151L * 1024 * 1024
        refused("le fichier n’a pas la bonne taille", loads = false)
    }

    @Test
    fun refusesAnotherContent() {
        digest = "sha256:" + "0".repeat(64)
        refused("le fichier est abîmé ou a été modifié")
    }

    @Test
    fun refusesAnotherAppAndOlderCodes() {
        archive(name = "org.example.other")
        refused("le fichier contient une autre appli")
        for (code in listOf(4L, 3L)) {
            archive(code = code)
            refused("elle n’est pas plus récente que la tienne")
        }
    }

    @Test
    fun refusesAnotherSignature() {
        archive(signature = "bb")
        refused("elle n’est pas signée par le même auteur")
    }

    @Test
    fun aGoodFileIsHandedToAndroid() {
        digest = null // GitHub does not always give it.
        val updates = updates().look()
        assertTrue("nothing before the touch", sessions.isEmpty() && !file.exists())
        updates.install()
        assertEquals(UpdateStep.INSTALLING, updates.state.value.step)
        assertEquals(app.packageName, sessions.single().appPackageName)
        updates.answered(PackageInstaller.STATUS_FAILURE_ABORTED, null)
        assertEquals("Installation annulée.", updates.state.value.message)
        // Again: the file is already there, and the old session is not left behind.
        asked.clear()
        updates.install()
        assertTrue(asked.isEmpty())
        assertEquals(1, sessions.size)
    }

    @Test
    fun aCutDownloadLeavesNothing() {
        cut = true
        val updates = updates().look().install()
        assertEquals("Le téléchargement a échoué. Réessaie plus tard.", updates.state.value.message)
        assertFalse(file.exists())
        cut = false
        assertEquals(UpdateStep.INSTALLING, updates.install().state.value.step)
    }

    @Test
    fun tellingDownloadsNothing() {
        val updates = updates()
        assertEquals("the first choice", UpdateMode.TELL, updates.state.value.mode)
        updates.day()
        assertEquals("Sindry Launcher 0.5.0 est disponible", notices.single().extras.getString("android.title"))
        assertEquals(1, asked.size)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        updates.day()
        assertTrue("told once", notices.isEmpty())
        assertTrue(sessions.isEmpty())
        tag = "v0.6.0"
        updates.day()
        assertEquals("Sindry Launcher 0.6.0 est disponible", notices.single().extras.getString("android.title"))
    }

    @Test
    fun nothingWhileAnotherAppTakesCare() {
        val updates = updates()
        updates.choose(UpdateMode.TELL)
        updates.day()
        assertEquals(1, notices.size)
        asked.clear()
        relayed = true
        updates.start()
        over()
        assertTrue(updates.state.value.relayed)
        assertTrue("what was said is taken back", notices.isEmpty())
        updates.choose(UpdateMode.AUTO)
        updates.day().look().install()
        assertTrue(asked.isEmpty() && sessions.isEmpty() && notices.isEmpty() && !file.exists())
        // The other app left: everything goes on as chosen.
        relayed = false
        assertNotNull(jobs.getPendingJob(Updates.CHECK))
        assertEquals(UpdateMode.AUTO, updates.day().state.value.mode)
        assertFalse(updates.state.value.relayed)
        assertEquals(1, sessions.size)
    }

    @Test
    fun doingNothingAsksNothing() {
        val updates = updates()
        updates.start()
        assertNotNull(jobs.getPendingJob(Updates.CHECK))
        updates.choose(UpdateMode.OFF)
        assertNull(jobs.getPendingJob(Updates.CHECK))
        updates.day()
        assertTrue(asked.isEmpty())
        updates.look() // Except by hand.
        assertEquals("0.5.0", updates.state.value.found?.version)
        updates().start()
        assertNull("remembered", jobs.getPendingJob(Updates.CHECK))
    }

    @Test
    fun aloneItWaitsForTheScreenToBeOff() {
        val updates = updates()
        updates.choose(UpdateMode.AUTO)
        lit = true
        updates.day()
        assertTrue(sessions.isEmpty())
        assertTrue("already there", file.exists())
        assertNotNull(jobs.getPendingJob(Updates.INSTALL))
        lit = false
        updates.day()
        assertEquals(1, sessions.size)
        assertTrue(notices.isEmpty())
        // Android wants a confirmation: asked once, not every day.
        updates.answered(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))
        assertEquals("Sindry Launcher 0.5.0 est prête", notices.single().extras.getString("android.title"))
        app.packageManager.packageInstaller.run { mySessions.forEach { abandonSession(it.sessionId) } }
        updates.day()
        assertTrue(sessions.isEmpty())
        updates.choose(UpdateMode.TELL)
        assertNull(jobs.getPendingJob(Updates.INSTALL))
    }

    @Test
    fun aRefusedFileIsNotDownloadedEveryDay() {
        archive(signature = "bb")
        val updates = updates()
        updates.choose(UpdateMode.AUTO)
        updates.day()
        asked.clear()
        updates.day()
        assertEquals(listOf("/api.github.com/repos/burnout293/Sindry-Launcher/releases/latest"), asked)
    }

    @Test
    @Suppress("DEPRECATION")
    fun mobileDataOnlyWhenAllowed() {
        fun network() = jobs.getPendingJob(Updates.CHECK)!!.networkType
        val updates = updates()
        updates.choose(UpdateMode.AUTO)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, network())
        updates.useMobile(true)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, network())
        assertTrue(updates().state.value.mobile)
        updates.useMobile(false)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, network())
        updates.choose(UpdateMode.TELL)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, network())
        assertEquals("once a day", 24 * 3_600_000L, jobs.getPendingJob(Updates.CHECK)!!.intervalMillis)
    }

    @Test
    fun oneEditionNeverBecomesTheOther() {
        assertEquals("sindry-launcher-0.5.0.apk", Edition.COMPLETE.file("0.5.0"))
        assertEquals("sindry-launcher-0.5.0-legere.apk", Edition.LIGHT.file("0.5.0"))
        assertEquals("0.4.0", Edition.version("0.4.0-legere"))
        assertEquals("0.4.0", Edition.version("0.4.0"))
        for ((mine, other) in listOf(Edition.COMPLETE to Edition.LIGHT, Edition.LIGHT to Edition.COMPLETE)) {
            edition = mine
            names = listOf("", "-legere")
            assertTrue(updates().look().state.value.found!!.address.endsWith("/" + mine.file("0.5.0")))
            // Published alone, the other one is not a new version.
            names = listOf(other.file("0.5.0").removePrefix("sindry-launcher-0.5.0").removeSuffix(".apk"))
            assertNull(updates().look().state.value.found)
            // Published under the wrong name, it is refused.
            names = listOf("", "-legere")
            archive(version = other.versionName("0.5.0"))
            refused("le fichier contient une autre version ou une autre édition de l’appli")
            archive(version = mine.versionName("0.5.0"))
            assertEquals(UpdateStep.INSTALLING, updates().look().install().state.value.step)
            app.packageManager.packageInstaller.run { mySessions.forEach { abandonSession(it.sessionId) } }
            file.delete()
        }
    }

    @Test
    fun aQuestionOnlyOpensInFrontOfTheUser() {
        val updates = updates().look().install()
        visible = true
        lit = true
        updates.answered(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))
        assertEquals("question", shadowOf(app).nextStartedActivity.action)
        assertTrue(notices.isEmpty())
        visible = false // The screen is on, but another app is there.
        updates.answered(PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("question"))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals("Sindry Launcher 0.5.0 est prête", notices.single().extras.getString("android.title"))
    }

    @Test
    fun withoutNotificationsHomeSaysItOnce() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val updates = updates().day()
        assertTrue(notices.isEmpty())
        assertEquals("Sindry Launcher 0.5.0 est disponible", updates.state.value.unsaid)
        assertEquals("kept until it is read", "Sindry Launcher 0.5.0 est disponible", updates().state.value.unsaid)
        updates.heard()
        updates.day()
        assertNull(updates.state.value.unsaid)
        assertNull(updates().state.value.unsaid)
        tag = "v0.6.0"
        updates.day()
        updates.choose(UpdateMode.OFF)
        assertNull(updates.state.value.unsaid)
    }

    @Test
    fun aloneItNeedsTheAgreementFirst() {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        val updates = updates()
        updates.choose(UpdateMode.AUTO)
        updates.day()
        assertTrue(sessions.isEmpty())
        assertEquals("nothing downloaded", 1, asked.size)
        assertEquals("Sindry Launcher 0.5.0 est disponible", notices.single().extras.getString("android.title"))
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        updates.day()
        assertEquals(1, sessions.size)
    }

    @Test
    fun plannedAgainAfterARestart() {
        updates().start()
        assertFalse("would need one more permission", jobs.getPendingJob(Updates.CHECK)!!.isPersisted)
        val planned = jobs.getPendingJob(Updates.CHECK)
        updates().start()
        assertSame("the app starts again: its day goes on", planned, jobs.getPendingJob(Updates.CHECK))
        jobs.cancelAll() // The phone restarts.
        updates().start()
        assertNotNull(jobs.getPendingJob(Updates.CHECK))
    }

    /** With this Android, the application of the test itself started before the first line. */
    @Test
    @Config(shadows = [StrictJobs::class])
    fun aRefusedJobDoesNotStopTheApp() {
        assertNull(jobs.getPendingJob(Updates.CHECK))
        val updates = updates()
        updates.start()
        updates.choose(UpdateMode.AUTO)
        updates.useMobile(true)
        assertEquals("0.5.0", updates.look().state.value.found?.version)
    }

    /** Keeps a session until Android has answered, as a phone does. The usual one forgets it at once. */
    @Implements(PackageInstaller::class)
    class Installer : ShadowPackageInstaller() {
        override fun setSessionSucceeds(sessionId: Int) = Unit
    }

    /** Android 14 refuses this way a job that waits for the network, without the right permission. */
    @Implements(className = "android.app.JobSchedulerImpl", isInAndroidSdk = false)
    class StrictJobs : ShadowJobScheduler.ShadowJobSchedulerImpl() {
        @Implementation
        override fun schedule(job: JobInfo): Int = throw SecurityException("a rule of a newer Android")
    }

    @Test
    fun onlyTheNeededPermissions() {
        // Android 14 refuses the daily job without ACCESS_NETWORK_STATE.
        val needed = listOf("INTERNET", "ACCESS_NETWORK_STATE", "REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION", "POST_NOTIFICATIONS")
        assertEquals(needed, needed.filter { it in declared })
        listOf("RECEIVE_BOOT_COMPLETED", "RECEIVE_SMS", "READ_SMS").forEach { assertFalse(it, it in declared) }
    }

    private companion object {
        const val HOME = "https://github.com/burnout293/Sindry-Launcher/releases/download/"
    }
}
