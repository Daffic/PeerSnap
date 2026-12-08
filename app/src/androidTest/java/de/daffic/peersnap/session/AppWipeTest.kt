package de.daffic.peersnap.session

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.security.KeystoreSecretWrapper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.security.KeyStore

class AppWipeTest {
    private val context = DbTestUtil.context
    private val base = File(context.cacheDir, "wipe-test")
    private val secrets = File(base, "secrets")
    private val media = File(base, "media")
    private val dbName = "wipe-test.db"
    private val alias = "peersnap-wipe-test"

    private val wipe = AppWipe(context, secrets, media, dbName, alias)

    @After fun tearDown() { base.deleteRecursively(); context.deleteDatabase(dbName) }

    private fun keystoreHasKey() =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(alias)

    @Test fun wipe_removesEverything() = runBlocking {
        secrets.mkdirs(); File(secrets, "db.secret").writeText("x")
        media.mkdirs(); File(media, "a.enc").writeText("x")
        AppDatabase.create(context, "p".toByteArray(), dbName).apply { contactDao().insert(DbTestUtil.contact()); close() }
        KeystoreSecretWrapper(alias).wrap(ByteArray(32))

        wipe.wipeAll()

        assertFalse(secrets.exists())
        assertFalse(media.exists())
        assertFalse(context.getDatabasePath(dbName).exists())
        assertFalse(keystoreHasKey())
    }

    @Test fun wipe_whenNothingExists_doesNotThrow_andIsIdempotent() {
        wipe.wipeAll()
        wipe.wipeAll()
        assertFalse(secrets.exists())
        assertFalse(keystoreHasKey())
    }
}
