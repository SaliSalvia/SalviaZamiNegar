package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.model.FieldReportItem
import com.example.data.model.ReviewDecision
import com.example.domain.CandidateReviewRecord
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "candidate_reviews",
    primaryKeys = ["surveyId", "candidateKey"]
)
data class CandidateReviewEntity(
    val surveyId: Long,
    val candidateKey: String,
    val decisionName: String,
    val reason: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "field_reports")
data class FieldReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val clientUuid: String,
    val surveyId: Long,
    val candidateKey: String,
    val lat: Double,
    val lon: Double,
    val findingTypeFa: String,
    val observationFa: String,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedToServer: Boolean = false
)

@Dao
interface ReviewAndReportDao {
    @Query("SELECT * FROM candidate_reviews WHERE surveyId = :surveyId")
    fun observeReviews(surveyId: Long): Flow<List<CandidateReviewEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReview(entity: CandidateReviewEntity)

    @Query("SELECT * FROM field_reports WHERE surveyId = :surveyId ORDER BY createdAt DESC")
    fun observeFieldReports(surveyId: Long): Flow<List<FieldReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFieldReport(entity: FieldReportEntity): Long

    @Query("UPDATE field_reports SET syncedToServer = 1 WHERE id = :id")
    suspend fun markReportSynced(id: Long)

    @Query("DELETE FROM candidate_reviews WHERE surveyId = :surveyId")
    suspend fun deleteReviewsForSurvey(surveyId: Long)

    @Query("DELETE FROM field_reports WHERE surveyId = :surveyId")
    suspend fun deleteReportsForSurvey(surveyId: Long)
}

fun CandidateReviewEntity.toRecord(): CandidateReviewRecord {
    return CandidateReviewRecord(
        candidateKey = candidateKey,
        decision = runCatching { ReviewDecision.valueOf(decisionName) }.getOrDefault(ReviewDecision.PENDING),
        reason = reason,
        updatedAt = updatedAt
    )
}

fun FieldReportEntity.toItem(): FieldReportItem {
    return FieldReportItem(
        id = id,
        clientUuid = clientUuid,
        surveyId = surveyId,
        candidateKey = candidateKey,
        lat = lat,
        lon = lon,
        observationFa = observationFa,
        findingTypeFa = findingTypeFa,
        createdAt = createdAt,
        syncedToServer = syncedToServer
    )
}
