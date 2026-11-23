package com.kodaic.gpsmapcamera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

object MapTileHelper {

    /**
     * Fetches a satellite/hybrid map tile around the given coordinates (using Esri World Imagery
     * public tiles as a zero-API-key default) and draws a red location pin in the center.
     * Falls back cleanly to a stylized dark mini-map if offline.
     */
    suspend fun fetchMapThumbnail(lat: Double, lng: Double, sizePx: Int): Bitmap = withContext(Dispatchers.IO) {
        val zoom = 16
        val (tileX, tileY) = latLngToTile(lat, lng, zoom)
        val tileUrl = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$zoom/$tileY/$tileX"

        val baseBitmap = try {
            val conn = (URL(tileUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "GPSMapCameraAndroid/1.0")
            }
            conn.inputStream.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }

        val result = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        if (baseBitmap != null) {
            val scaled = Bitmap.createScaledBitmap(baseBitmap, sizePx, sizePx, true)
            canvas.drawBitmap(scaled, 0f, 0f, null)
            baseBitmap.recycle()
            if (scaled != result) scaled.recycle()
        } else {
            // Offline fallback grid background
            canvas.drawColor(Color.parseColor("#2B3A42"))
            val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#3E525D")
                strokeWidth = sizePx * 0.015f
            }
            for (i in 1..3) {
                val pos = sizePx * (i / 4f)
                canvas.drawLine(pos, 0f, pos, sizePx.toFloat(), gridPaint)
                canvas.drawLine(0f, pos, sizePx.toFloat(), pos, gridPaint)
            }
        }

        // Draw red map pin at center
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val pinRadius = sizePx * 0.085f

        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EA4335")
            style = Paint.Style.FILL
        }
        val pointerPath = Path().apply {
            moveTo(cx - pinRadius * 0.85f, cy - pinRadius * 0.3f)
            lineTo(cx + pinRadius * 0.85f, cy - pinRadius * 0.3f)
            lineTo(cx, cy + pinRadius * 1.45f)
            close()
        }
        canvas.drawPath(pointerPath, pinPaint)
        canvas.drawCircle(cx, cy - pinRadius * 0.45f, pinRadius, pinPaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#811411")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy - pinRadius * 0.45f, pinRadius * 0.38f, dotPaint)

        // Bottom-left attribution text
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = sizePx * 0.13f
            isFakeBoldText = true
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
        }
        canvas.drawText("Map", sizePx * 0.06f, sizePx * 0.92f, labelPaint)

        result
    }

    private fun latLngToTile(lat: Double, lng: Double, zoom: Int): Pair<Int, Int> {
        val n = 1 shl zoom
        val x = floor((lng + 180.0) / 360.0 * n).toInt()
        val latRad = Math.toRadians(lat)
        val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / Math.PI) / 2.0 * n).toInt()
        return Pair(x, y)
    }
}
