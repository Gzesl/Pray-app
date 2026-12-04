package com.example.prayer

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * AlAdhan REST API client using Method 4 (Umm Al-Qura University, Makkah).
 */
interface AlAdhanApiService {
    @GET("v1/timings/{date}")
    suspend fun getTimings(
        @Path("date") ddMmYyyy: String,
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("method") method: Int = 4,
    ): AlAdhanTimingsResponse
}

@JsonClass(generateAdapter = true)
data class AlAdhanTimingsResponse(
    val code: Int,
    val data: AlAdhanData?,
)

@JsonClass(generateAdapter = true)
data class AlAdhanData(
    val timings: AlAdhanTimingsDto,
    val date: AlAdhanDateDto?,
)

@JsonClass(generateAdapter = true)
data class AlAdhanTimingsDto(
    @Json(name = "Fajr") val fajr: String,
    @Json(name = "Dhuhr") val dhuhr: String,
    @Json(name = "Asr") val asr: String,
    @Json(name = "Maghrib") val maghrib: String,
    @Json(name = "Isha") val isha: String,
)

@JsonClass(generateAdapter = true)
data class AlAdhanDateDto(
    val hijri: AlAdhanHijriDto?,
)

@JsonClass(generateAdapter = true)
data class AlAdhanHijriDto(
    val day: String?,
    val month: AlAdhanHijriMonthDto?,
    val year: String?,
)

@JsonClass(generateAdapter = true)
data class AlAdhanHijriMonthDto(
    val ar: String?,
)
