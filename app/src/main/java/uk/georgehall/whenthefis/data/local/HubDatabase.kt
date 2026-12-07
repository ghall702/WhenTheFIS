package uk.georgehall.whenthefis.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val list = ListSerializer(String.serializer())
    @TypeConverter fun fromList(v: List<String>): String = Json.encodeToString(list, v)
    @TypeConverter fun toList(v: String): List<String> = runCatching { Json.decodeFromString(list, v) }.getOrDefault(emptyList())
}

@Database(
    entities = [SlotEntity::class, TaskEntity::class, PersonEntity::class, CategoryEntity::class, PendingOpEntity::class, MetaEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class HubDatabase : RoomDatabase() {
    abstract fun dao(): HubDao

    companion object {
        /** 1.2.0: who-did-this on queued ticks, reminder offsets and pause dates on tasks. Keeps the offline queue. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending_ops ADD COLUMN completedBy TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderOffsets TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN pauseFrom TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN pauseUntil TEXT")
            }
        }
    }
}
