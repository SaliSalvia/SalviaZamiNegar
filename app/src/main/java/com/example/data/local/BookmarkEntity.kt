package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.model.BookmarkCategory
import com.example.data.model.BookmarkedPoint
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "bookmarked_points")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val note: String = "",
    val categoryName: String = BookmarkCategory.HISTORIC.name,
    val lat: Double,
    val lon: Double,
    val zoom: Double = 15.0,
    val pitch: Double = 50.0,
    val elevationMeters: Float? = null,
    val slopeDeg: Float? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarked_points ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BookmarkEntity): Long

    @Query("DELETE FROM bookmarked_points WHERE id = :id")
    suspend fun deleteById(id: Long)
}

fun BookmarkEntity.toModel(): BookmarkedPoint {
    return BookmarkedPoint(
        id = id,
        name = name,
        note = note,
        category = runCatching { BookmarkCategory.valueOf(categoryName) }.getOrDefault(BookmarkCategory.OTHER),
        lat = lat,
        lon = lon,
        zoom = zoom,
        pitch = pitch,
        elevationMeters = elevationMeters,
        slopeDeg = slopeDeg,
        createdAt = createdAt
    )
}
