package com.glowroutine.app.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.DailyTask
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.PhotoQueueItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

class GlowDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val json = Json { ignoreUnknownKeys = true }

    val recordsFlow: Flow<Map<String, DailyRecord>> = sharedRecordsFlow.asStateFlow()
    val photosFlow: Flow<List<PhotoQueueItem>> = sharedPhotosFlow.asStateFlow()

    init {
        refreshFlows()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_RECORDS (
                date TEXT PRIMARY KEY,
                completed_steps_json TEXT NOT NULL,
                selected_choices_json TEXT NOT NULL,
                photo_paths_json TEXT NOT NULL,
                synced_to_drive INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                planned_tasks_json TEXT NOT NULL DEFAULT '[]'
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_PHOTOS (
                local_path TEXT PRIMARY KEY,
                date TEXT NOT NULL,
                drive_file_id TEXT,
                uploaded INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching {
                db.execSQL(
                    "ALTER TABLE $TABLE_RECORDS ADD COLUMN planned_tasks_json TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }
    }

    @Synchronized
    fun getOrCreateRecord(date: String): DailyRecord {
        return getRecord(date) ?: DailyRecord(
            date = date,
            updatedAtEpochMs = System.currentTimeMillis(),
        ).also { upsertRecord(it) }
    }

    @Synchronized
    fun getRecord(date: String): DailyRecord? {
        readableDatabase.rawQuery(
            "SELECT date, completed_steps_json, selected_choices_json, photo_paths_json, synced_to_drive, updated_at, planned_tasks_json FROM $TABLE_RECORDS WHERE date = ?",
            arrayOf(date),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return DailyRecord(
                date = cursor.getString(0),
                completedStepIds = json.decodeFromString<Set<String>>(cursor.getString(1)),
                selectedChoices = json.decodeFromString<Map<String, String>>(cursor.getString(2)),
                photoPaths = json.decodeFromString<List<String>>(cursor.getString(3)),
                syncedToDrive = cursor.getInt(4) == 1,
                updatedAtEpochMs = cursor.getLong(5),
                plannedTasks = decodeTasks(cursor.getString(6)),
            )
        }
    }

    @Synchronized
    fun getAllRecords(): List<DailyRecord> {
        val list = mutableListOf<DailyRecord>()
        readableDatabase.rawQuery(
            "SELECT date, completed_steps_json, selected_choices_json, photo_paths_json, synced_to_drive, updated_at, planned_tasks_json FROM $TABLE_RECORDS ORDER BY date DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    DailyRecord(
                        date = cursor.getString(0),
                        completedStepIds = json.decodeFromString<Set<String>>(cursor.getString(1)),
                        selectedChoices = json.decodeFromString<Map<String, String>>(cursor.getString(2)),
                        photoPaths = json.decodeFromString<List<String>>(cursor.getString(3)),
                        syncedToDrive = cursor.getInt(4) == 1,
                        updatedAtEpochMs = cursor.getLong(5),
                        plannedTasks = decodeTasks(cursor.getString(6)),
                    )
                )
            }
        }
        return list
    }

    private fun decodeTasks(raw: String?): List<DailyTask> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<DailyTask>>(raw) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun upsertRecord(record: DailyRecord) {
        val values = ContentValues().apply {
            put("date", record.date)
            put("completed_steps_json", json.encodeToString(record.completedStepIds))
            put("selected_choices_json", json.encodeToString(record.selectedChoices))
            put("photo_paths_json", json.encodeToString(record.photoPaths))
            put("synced_to_drive", if (record.syncedToDrive) 1 else 0)
            put("updated_at", record.updatedAtEpochMs)
            put("planned_tasks_json", json.encodeToString(record.plannedTasks))
        }
        writableDatabase.insertWithOnConflict(TABLE_RECORDS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        refreshFlows()
    }

    @Synchronized
    fun toggleTask(date: String, taskId: String): DailyRecord {
        val current = getOrCreateRecord(date)
        val fullList = DailyTaskPolicy.tasksForDisplay(current.plannedTasks)
        val updated = fullList.map { task ->
            if (task.id == taskId) task.copy(isCompleted = !task.isCompleted) else task
        }
        val next = current.copy(
            plannedTasks = updated,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun addCustomTask(date: String, title: String): DailyRecord {
        val trimmed = title.trim()
        val current = getOrCreateRecord(date)
        if (trimmed.isEmpty()) return current
        val fullList = DailyTaskPolicy.tasksForDisplay(current.plannedTasks)
        val newTask = DailyTask(
            id = "task_${UUID.randomUUID()}",
            title = trimmed,
            isCompleted = false,
            isPinned = false,
            isPriority = false,
        )
        val next = current.copy(
            plannedTasks = fullList + newTask,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun updateCustomTask(date: String, taskId: String, newTitle: String): DailyRecord {
        val trimmed = newTitle.trim()
        val current = getOrCreateRecord(date)
        if (trimmed.isEmpty()) return current
        val updated = DailyTaskPolicy.tasksForDisplay(current.plannedTasks).map { task ->
            if (task.id == taskId && !task.isPinned) task.copy(title = trimmed) else task
        }
        val next = current.copy(
            plannedTasks = updated,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun deleteCustomTask(date: String, taskId: String): DailyRecord {
        val current = getOrCreateRecord(date)
        val updated = DailyTaskPolicy.tasksForDisplay(current.plannedTasks).filterNot { task ->
            task.id == taskId && !task.isPinned
        }
        val next = current.copy(
            plannedTasks = updated,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun toggleStep(date: String, stepId: String): DailyRecord {
        val current = getOrCreateRecord(date)
        val updated = current.completedStepIds.toMutableSet().apply {
            if (contains(stepId)) remove(stepId) else add(stepId)
        }
        val next = current.copy(
            completedStepIds = updated,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun selectChoice(date: String, stepId: String, choiceId: String): DailyRecord {
        val current = getOrCreateRecord(date)
        val nextChoices = current.selectedChoices.toMutableMap().apply {
            put(stepId, choiceId)
        }
        val next = current.copy(
            selectedChoices = nextChoices,
            syncedToDrive = false,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(next)
        return next
    }

    @Synchronized
    fun addPhoto(date: String, localPath: String) {
        val now = System.currentTimeMillis()
        val current = getOrCreateRecord(date)
        val updatedPaths = (current.photoPaths + localPath).distinct()
        upsertRecord(
            current.copy(
                photoPaths = updatedPaths,
                syncedToDrive = false,
                updatedAtEpochMs = now,
            )
        )
        val values = ContentValues().apply {
            put("local_path", localPath)
            put("date", date)
            putNull("drive_file_id")
            put("uploaded", 0)
            put("created_at", now)
        }
        writableDatabase.insertWithOnConflict(TABLE_PHOTOS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        refreshFlows()
    }

    @Synchronized
    fun getPendingPhotos(): List<PhotoQueueItem> =
        getAllPhotos().filter { !it.uploaded }

    @Synchronized
    fun getAllPhotos(): List<PhotoQueueItem> {
        val list = mutableListOf<PhotoQueueItem>()
        readableDatabase.rawQuery(
            "SELECT local_path, date, drive_file_id, uploaded, created_at FROM $TABLE_PHOTOS ORDER BY created_at DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    PhotoQueueItem(
                        localPath = cursor.getString(0),
                        date = cursor.getString(1),
                        driveFileId = cursor.getString(2),
                        uploaded = cursor.getInt(3) == 1,
                        createdAtEpochMs = cursor.getLong(4),
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun markPhotoUploaded(localPath: String, driveFileId: String) {
        val values = ContentValues().apply {
            put("drive_file_id", driveFileId)
            put("uploaded", 1)
        }
        writableDatabase.update(TABLE_PHOTOS, values, "local_path = ?", arrayOf(localPath))
        refreshFlows()
    }

    @Synchronized
    fun deletePhoto(date: String, localPath: String) {
        writableDatabase.delete(TABLE_PHOTOS, "local_path = ?", arrayOf(localPath))
        val record = getRecord(date)
        if (record != null && record.photoPaths.contains(localPath)) {
            upsertRecord(
                record.copy(
                    photoPaths = record.photoPaths.filterNot { it == localPath },
                    syncedToDrive = false,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        } else {
            refreshFlows()
        }
    }

    @Synchronized
    fun mergeRemoteRecords(remoteRecords: List<DailyRecord>) {
        remoteRecords.forEach { remote ->
            val local = getRecord(remote.date)
            if (local == null) {
                upsertRecord(remote.copy(syncedToDrive = true))
            } else if (remote.updatedAtEpochMs > local.updatedAtEpochMs) {
                val mergedPhotos = (local.photoPaths + remote.photoPaths).distinct()
                upsertRecord(remote.copy(photoPaths = mergedPhotos, syncedToDrive = true))
            } else {
                upsertRecord(local.copy(syncedToDrive = true))
            }
        }
    }

    @Synchronized
    fun ensureTodayExists() {
        getOrCreateRecord(LocalDate.now().toString())
    }

    private fun refreshFlows() {
        sharedRecordsFlow.value = getAllRecords().associateBy { it.date }
        sharedPhotosFlow.value = getAllPhotos()
    }

    companion object {
        private const val DB_NAME = "glow_routine.db"
        private const val DB_VERSION = 2
        private const val TABLE_RECORDS = "daily_records"
        private const val TABLE_PHOTOS = "photo_sync_queue"

        private val sharedRecordsFlow = MutableStateFlow<Map<String, DailyRecord>>(emptyMap())
        private val sharedPhotosFlow = MutableStateFlow<List<PhotoQueueItem>>(emptyList())
    }
}
