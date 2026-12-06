package uk.georgehall.whenthefis.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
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
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class HubDatabase : RoomDatabase() {
    abstract fun dao(): HubDao
}
