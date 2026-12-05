package com.focusflight.core.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "flights", indices = [Index("startedAt"), Index("status")])
data class FlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromIata: String,
    val fromCity: String,
    val fromName: String,
    val fromLat: Double,
    val fromLon: Double,
    val toIata: String,
    val toCity: String,
    val toName: String,
    val toLat: Double,
    val toLon: Double,
    val seat: String,
    val cabin: String,
    val plannedMinutes: Int,
    val focusedSeconds: Int,
    val distanceKm: Int,
    val startedAt: Long,
    val endedAt: Long,
    val status: String,
    val scenario: String?,
    val sample: Boolean = false,
)

@Entity(tableName = "airport_visits")
data class AirportVisitEntity(
    @PrimaryKey val iata: String,
    val city: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val visits: Int,
    val firstVisit: Long,
    val lastVisit: Long,
)

@Dao
abstract class FlightDao {
    @Query("SELECT * FROM flights ORDER BY startedAt DESC")
    abstract fun all(): Flow<List<FlightEntity>>

    @Query("SELECT * FROM flights WHERE id = :id")
    abstract fun byId(id: Long): Flow<FlightEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(f: FlightEntity): Long

    @Update
    abstract suspend fun update(f: FlightEntity)

    @Query("DELETE FROM flights WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM flights WHERE sample = 1")
    abstract suspend fun deleteSamples()

    @Query("DELETE FROM flights")
    abstract suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM flights")
    abstract suspend fun count(): Int

    @Query("SELECT * FROM airport_visits ORDER BY lastVisit DESC")
    abstract fun visits(): Flow<List<AirportVisitEntity>>

    @Query("SELECT * FROM airport_visits WHERE iata = :iata")
    abstract suspend fun visit(iata: String): AirportVisitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putVisit(v: AirportVisitEntity)

    @Query("DELETE FROM airport_visits")
    abstract suspend fun clearVisits()

    @Query("SELECT * FROM flights WHERE status = 'COMPLETED' ORDER BY startedAt ASC")
    abstract suspend fun completedOnce(): List<FlightEntity>

    /** Rebuilds the visit table from completed flights (after edits / deletes). */
    @Transaction
    open suspend fun rebuildVisits() {
        clearVisits()
        val map = LinkedHashMap<String, AirportVisitEntity>()
        for (f in completedOnce()) {
            // an airport counts as visited once you have landed there
            for ((iata, city, name, lat, lon) in listOf(Quint(f.toIata, f.toCity, f.toName, f.toLat, f.toLon))) {
                val cur = map[iata]
                map[iata] = if (cur == null) AirportVisitEntity(iata, city, name, lat, lon, 1, f.endedAt, f.endedAt)
                else cur.copy(visits = cur.visits + 1, lastVisit = maxOf(cur.lastVisit, f.endedAt))
            }
        }
        map.values.forEach { putVisit(it) }
    }
}

data class Quint(val a: String, val b: String, val c: String, val d: Double, val e: Double)

@Database(entities = [FlightEntity::class, AirportVisitEntity::class], version = 1, exportSchema = false)
abstract class FocusFlightDb : RoomDatabase() {
    abstract fun flights(): FlightDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): FocusFlightDb {
            val b = if (inMemory) Room.inMemoryDatabaseBuilder(context, FocusFlightDb::class.java).allowMainThreadQueries()
            else Room.databaseBuilder(context, FocusFlightDb::class.java, "focusflight.db")
            return b.fallbackToDestructiveMigration().build()
        }
    }
}
