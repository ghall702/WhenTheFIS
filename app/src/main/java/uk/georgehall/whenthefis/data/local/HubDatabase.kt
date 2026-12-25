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
    version = 5,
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

        /** 1.6.0: completed one-offs and what reminders will do. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isComplete INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN willRemind INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderText TEXT")
            }
        }

        /** 1.3.3: repeat reminders ("every 2 hours until done"). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderRepeatMinutes INTEGER")
            }
        }

        /** 1.3.0: The Good Stuff flags on cached slots and tasks. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE slots ADD COLUMN isGoodStuff INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN isGoodStuff INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN displayOnIdle INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
