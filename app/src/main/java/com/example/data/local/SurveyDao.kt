package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SurveyDao {
    @Query("SELECT * FROM survey_projects ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SurveyEntity>>

    @Query("SELECT * FROM survey_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SurveyEntity?

    @Query("SELECT COUNT(*) FROM survey_projects")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SurveyEntity): Long

    @Query("UPDATE survey_projects SET notes = :notes WHERE id = :id")
    suspend fun updateNotes(id: Long, notes: String)

    @Query("DELETE FROM survey_projects WHERE id = :id")
    suspend fun deleteById(id: Long)
}
