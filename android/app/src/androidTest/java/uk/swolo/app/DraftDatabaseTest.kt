package uk.swolo.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DraftDatabaseTest {
    @Test fun draftsSurviveReopenAndRemainAccountScoped() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "draft-test-${java.util.UUID.randomUUID()}.db"
        try {
            var db = Room.databaseBuilder(context, DraftDatabase::class.java, name).build()
            db.drafts().insert(PostDraftEntity(id="id-a",scope="server|a",content="Draft A"))
            db.drafts().insert(PostDraftEntity(id="id-b",scope="server|b",content="Draft B"))
            db.close()
            db = Room.databaseBuilder(context, DraftDatabase::class.java, name).build()
            var dao = db.drafts()
            assertEquals("Draft A", dao.list("server|a").single().content)
            assertEquals(0, dao.edit("server|b", "id-a", "Wrong account"))
            assertEquals(1, dao.sending("server|a", "id-a"))
            db.close()
            db = Room.databaseBuilder(context, DraftDatabase::class.java, name).build()
            dao = db.drafts()
            assertEquals("sending", dao.list("server|a").single().state)
            assertEquals(0, dao.edit("server|a", "id-a", "Cannot edit attempted post"))
            assertEquals(1, dao.failed("server|a", "id-a", "Network unavailable", "failed"))
            assertEquals(1, dao.sending("server|a", "id-a"))
            assertEquals(1, dao.confirmed("server|a", "id-a", "server-post-id"))
            assertEquals("server-post-id", dao.list("server|a").single().serverId)
            dao.clear("server|a")
            assertTrue(dao.list("server|a").isEmpty())
            assertEquals("Draft B", dao.list("server|b").single().content)
            db.close()
        } finally { context.deleteDatabase(name) }
    }
}
