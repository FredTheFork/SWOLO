package uk.swolo.app

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "post_drafts")
data class PostDraftEntity(
    @PrimaryKey val id: String,
    val scope: String,
    val content: String,
    val state: String = "draft",
    val attempts: Int = 0,
    val lastError: String = "",
    val serverId: String = "",
    val created: Long = System.currentTimeMillis()
)
@Dao interface DraftDao {
    @Insert suspend fun insert(draft: PostDraftEntity)
    @Query("SELECT * FROM post_drafts WHERE scope = :scope ORDER BY created,id") suspend fun list(scope: String): List<PostDraftEntity>
    @Query("UPDATE post_drafts SET content = :content WHERE id = :id AND scope = :scope AND state = 'draft'") suspend fun edit(scope: String, id: String, content: String): Int
    @Query("UPDATE post_drafts SET state = 'sending', attempts = attempts + 1, lastError = '' WHERE id = :id AND scope = :scope AND state IN ('draft','failed','sending')") suspend fun sending(scope: String, id: String): Int
    @Query("UPDATE post_drafts SET state = :state, lastError = :error WHERE id = :id AND scope = :scope AND state = 'sending'") suspend fun failed(scope: String, id: String, error: String, state: String): Int
    @Query("UPDATE post_drafts SET state = 'confirmed', serverId = :serverId, lastError = '' WHERE id = :id AND scope = :scope AND state = 'sending'") suspend fun confirmed(scope: String, id: String, serverId: String): Int
    @Query("DELETE FROM post_drafts WHERE scope = :scope AND id = :id") suspend fun remove(scope: String, id: String)
    @Query("DELETE FROM post_drafts WHERE scope = :scope") suspend fun clear(scope: String)
}
@Database(entities = [PostDraftEntity::class], version = 1, exportSchema = false)
abstract class DraftDatabase : RoomDatabase() {
    abstract fun drafts(): DraftDao
    companion object {
        @Volatile private var instance: DraftDatabase? = null
        fun get(context: Context): DraftDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, DraftDatabase::class.java, "swolo-drafts.db")
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) { db.execSQL("PRAGMA secure_delete=ON") }
                }).build().also { instance = it }
        }
    }
}
