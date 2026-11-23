package com.kodaic.gpsmapcamera

data class LocationMetadata(
    val latitude: Double,
    val longitude: Double,
    val headerTitle: String,
    val fullAddress: String,
    val plusCode: String,
    val formattedTimestamp: String
)
