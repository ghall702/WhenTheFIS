package uk.georgehall.whenthefis.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HubDao {
    // ---- Slots ----
    @Query("SELECT * FROM slots WHERE boardDate = :date ORDER BY section, position")
    fun observeBoard(date: String): Flow<List<SlotEntity>>

    @Query("SELECT * FROM slots WHERE boardDate = :date ORDER BY section, position")
    suspend fun board(date: String): List<SlotEntity>

    @Query("SELECT * FROM slots WHERE section = 'today' AND boardDate BETWEEN :from AND :to ORDER BY boardDate, position")
    fun observeRange(from: String, to: String): Flow<List<SlotEntity>>

    @Query("DELETE FROM slots WHERE boardDate = :date AND section IN (:sections)")
    suspend fun clearBoard(date: String, sections: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlots(slots: List<SlotEntity>)

    @Transaction
    suspend fun replaceBoard(date: String, sections: List<String>, slots: List<SlotEntity>) {
        clearBoard(date, sections); insertSlots(slots)
    }

    @Transaction
    suspend fun replaceRange(days: Map<String, List<SlotEntity>>) {
        days.forEach { (d, s) -> clearBoard(d, listOf("today")); insertSlots(s) }
    }

    /** Optimistic tick: every cached copy of this occurrence (it can appear on several boards). */
    @Query("UPDATE slots SET completed = :done, pending = 1, status = CASE WHEN :done THEN 'done' ELSE :fallbackStatus END, completedBy = CASE WHEN :done THEN COALESCE(:completedByName, completedBy) ELSE NULL END WHERE taskId = :taskId AND dueDate = :dueDate AND (:ownerId IS NULL OR ownerId = :ownerId)")
    suspend fun markSlot(taskId: String, dueDate: String, ownerId: String?, done: Boolean, fallbackStatus: String, completedByName: String? = null)

    /** The due time of an occurrence, from whichever cached board has it. */
    @Query("SELECT dueTime FROM slots WHERE taskId = :taskId AND dueDate = :dueDate AND dueTime IS NOT NULL LIMIT 1")
    suspend fun dueTimeFor(taskId: String, dueDate: String): String?

    @Query("DELETE FROM slots WHERE boardDate < :before")
    suspend fun pruneBefore(before: String)

    // ---- Reference data ----
    @Query("SELECT * FROM people ORDER BY sort") fun observePeople(): Flow<List<PersonEntity>>
    @Query("SELECT * FROM people ORDER BY sort") suspend fun people(): List<PersonEntity>
    @Query("SELECT * FROM categories ORDER BY sort, name") fun observeCategories(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM tasks ORDER BY archived, title COLLATE NOCASE") fun observeTasks(): Flow<List<TaskEntity>>
    @Query("SELECT * FROM tasks WHERE id = :id") fun observeTask(id: String): Flow<TaskEntity?>
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun task(id: String): TaskEntity?
    @Upsert suspend fun upsertTask(t: TaskEntity)
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteTask(id: String)
    @Query("DELETE FROM slots WHERE taskId = :id") suspend fun deleteSlotsForTask(id: String)

    @Query("DELETE FROM people") suspend fun clearPeople()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM tasks") suspend fun clearTasks()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPeople(p: List<PersonEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCategories(c: List<CategoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTasks(t: List<TaskEntity>)

    @Transaction
    suspend fun replaceReference(people: List<PersonEntity>, categories: List<CategoryEntity>, tasks: List<TaskEntity>) {
        clearPeople(); insertPeople(people)
        clearCategories(); insertCategories(categories)
        clearTasks(); insertTasks(tasks)
    }

    // ---- Outbox ----
    @Insert suspend fun enqueue(op: PendingOpEntity): Long
    @Query("SELECT * FROM pending_ops ORDER BY id") suspend fun pendingOps(): List<PendingOpEntity>
    @Query("SELECT COUNT(*) FROM pending_ops") fun observePendingCount(): Flow<Int>
    @Query("DELETE FROM pending_ops WHERE id = :id") suspend fun removeOp(id: Long)
    @Query("UPDATE pending_ops SET attempts = attempts + 1 WHERE id = :id") suspend fun bumpOp(id: Long)
    /** Ticking then unticking offline cancels out: drop the earlier opposite op instead of sending both. */
    @Query("SELECT * FROM pending_ops WHERE taskId = :taskId AND dueDate = :dueDate AND ((:profileId IS NULL AND profileId IS NULL) OR profileId = :profileId) AND type IN ('complete','undo') ORDER BY id DESC LIMIT 1")
    suspend fun lastTickOp(taskId: String, dueDate: String, profileId: String?): PendingOpEntity?

    // ---- Meta ----
    @Query("SELECT value FROM meta WHERE `key` = :key") suspend fun meta(key: String): String?
    @Query("SELECT value FROM meta WHERE `key` = :key") fun observeMeta(key: String): Flow<String?>
    @Upsert suspend fun putMeta(m: MetaEntity)

    @Query("DELETE FROM slots") suspend fun clearSlots()
    @Query("DELETE FROM pending_ops") suspend fun clearOps()
    @Query("DELETE FROM meta") suspend fun clearMeta()
    @Transaction
    suspend fun wipe() { clearSlots(); clearPeople(); clearCategories(); clearTasks(); clearOps(); clearMeta() }
}
