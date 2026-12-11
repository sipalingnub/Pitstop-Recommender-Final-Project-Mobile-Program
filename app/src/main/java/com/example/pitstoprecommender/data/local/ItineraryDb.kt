package com.example.pitstoprecommender.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "itinerary_stops")
data class ItineraryStopEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val routeFraction: Double,
    val orderIndex: Int,
    val addedAt: Long,
)

@Dao
interface ItineraryDao {
    @Query("SELECT * FROM itinerary_stops ORDER BY orderIndex ASC, addedAt ASC")
    fun observeAll(): Flow<List<ItineraryStopEntity>>

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM itinerary_stops")
    suspend fun maxOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stop: ItineraryStopEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(stops: List<ItineraryStopEntity>)

    @Query("DELETE FROM itinerary_stops WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM itinerary_stops")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(stops: List<ItineraryStopEntity>) {
        clear()
        upsertAll(stops)
    }
}

@Database(entities = [ItineraryStopEntity::class], version = 1, exportSchema = false)
abstract class PitstopDatabase : RoomDatabase() {
    abstract fun itineraryDao(): ItineraryDao
}
