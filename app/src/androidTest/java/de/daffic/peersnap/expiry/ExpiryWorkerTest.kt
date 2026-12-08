package de.daffic.peersnap.expiry

import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import de.daffic.peersnap.AppContainer
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class ExpiryWorkerTest {
    private val context = DbTestUtil.context
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = DbTestUtil.inMemoryDb()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After fun tearDown() {
        AppContainer.cleaner = null
        db.close()
    }

    private suspend fun insertExpired(): Long {
        val cid = db.contactDao().insert(DbTestUtil.contact())
        return db.messageDao().insert(
            DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = 1, ttl = 1),
        )
    }

    @Test fun worker_withoutCleaner_succeedsAndDoesNothing() = runBlocking {
        val id = insertExpired()
        AppContainer.cleaner = null
        val result = TestListenableWorkerBuilder<ExpiryWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertNotNull(db.messageDao().getById(id))
    }

    @Test fun worker_withCleaner_removesExpired() = runBlocking {
        val id = insertExpired()
        AppContainer.cleaner = ExpiryCleaner(db.messageDao(), OverwriteFileShredder())
        val result = TestListenableWorkerBuilder<ExpiryWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertNull(db.messageDao().getById(id))
    }

    @Test fun scheduler_enqueuesOnePeriodicWork_evenWhenCalledTwice() {
        ExpiryScheduler.schedule(context)
        ExpiryScheduler.schedule(context)
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ExpiryScheduler.UNIQUE_NAME).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
    }
}
