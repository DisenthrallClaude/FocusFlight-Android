package com.focusflight.core.data

import kotlinx.coroutines.flow.Flow

/*
 * Data layer contract. Phase 2 backs these with Room (FlightEntity / AirportEntity / ScenarioEntity)
 * and DataStore preferences; Phase 1 only fixes the shapes so feature modules can depend on them.
 */

data class Airport(val iata: String, val city: String, val name: String, val lat: Double, val lon: Double)

enum class FlightStatus { Scheduled, Boarding, InFlight, Completed, Canceled }

data class Flight(
    val id: Long,
    val from: Airport,
    val to: Airport,
    val distanceKm: Int,
    val plannedMinutes: Int,
    val focusedMinutes: Int,
    val seat: String?,
    val cabin: String?,
    val scenario: String?,
    val status: FlightStatus,
    val departedAtEpochMs: Long,
)

interface FlightRepository {
    fun flights(): Flow<List<Flight>>
    fun focusMinutesByDay(days: Int): Flow<Map<Long, Int>>
    suspend fun upsert(flight: Flight): Long
}

interface AirportRepository {
    /** Airports reachable within [radiusKm] of a point, nearest first (OurAirports subset, Phase 3). */
    suspend fun near(lat: Double, lon: Double, radiusKm: Int): List<Airport>
}
