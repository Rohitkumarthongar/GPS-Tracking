package com.kodaic.gpsmapcamera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.util.Locale

object WatermarkGenerator {
    private const val STAMP_SCALE = 0.70f

    fun applyWatermark(
        source: Bitmap,
        meta: LocationMetadata,
        mapThumbnail: Bitmap
    ): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)

        val width = output.width.toFloat()
        val height = output.height.toFloat()

        // Scale dimensions proportionally so watermark looks sharp on any resolution
        val outerMargin = width * 0.025f
        val gap = width * 0.018f
        val innerPadding = width * 0.022f
        val cornerRadius = width * 0.018f

        val titleSize = width * 0.036f
        val bodySize = width * 0.023f
        val badgeTextSize = width * 0.019f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = titleSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F2F2F2")
            textSize = bodySize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        // Compute provisional card height first to size the square map thumbnail
        val provisionalCardHeight = width * 0.21f
        val mapSize = provisionalCardHeight

        val rightCardLeft = outerMargin + mapSize + gap
        val rightCardRight = width - outerMargin
        val textAvailableWidth = (rightCardRight - rightCardLeft - (innerPadding * 2)).toInt().coerceAtLeast(100)

        val addressLine = if (meta.plusCode.isNotBlank()) {
            "${meta.plusCode}, ${meta.fullAddress}"
        } else {
            meta.fullAddress
        }
        val coordsLine = String.format(
            Locale.US,
            "Lat %.6f° Long %.6f°",
            meta.latitude,
            meta.longitude
        )
        val timeLine = meta.formattedTimestamp

        val titleLayout = buildStaticLayout(meta.headerTitle, titlePaint, textAvailableWidth)
        val addressLayout = buildStaticLayout(addressLine, bodyPaint, textAvailableWidth)
        val coordsLayout = buildStaticLayout(coordsLine, bodyPaint, textAvailableWidth)
        val timeLayout = buildStaticLayout(timeLine, bodyPaint, textAvailableWidth)

        val lineSpacing = width * 0.006f
        val contentHeight = titleLayout.height +
                addressLayout.height +
                coordsLayout.height +
                timeLayout.height +
                (lineSpacing * 3)

        val cardHeight = maxOf(mapSize, contentHeight + innerPadding * 2)
        val cardBottom = height - outerMargin
        val cardTop = cardBottom - cardHeight

        // Keep the existing inset while scaling the whole stamp, not the photo.
        canvas.save()
        canvas.scale(STAMP_SCALE, STAMP_SCALE, rightCardRight, cardBottom)

        // 1. Draw Left Map Thumbnail with rounded corners
        val mapRect = RectF(outerMargin, cardTop, outerMargin + cardHeight, cardBottom)
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(mapRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(mapThumbnail, null, mapRect, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()

        // 2. Draw Right Semi-Transparent Dark Card
        val actualRightCardLeft = outerMargin + cardHeight + gap
        val cardRect = RectF(actualRightCardLeft, cardTop, rightCardRight, cardBottom)
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8181818")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, cardBgPaint)

        // 3. Draw "GPS Map Camera" pill badge above top-right of card
        val badgeText = "GPS Map Camera"
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = badgeTextSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val badgePadH = width * 0.015f
        val badgePadV = width * 0.007f
        val badgeWidth = badgePaint.measureText(badgeText) + badgePadH * 2
        val badgeHeight = badgeTextSize + badgePadV * 2
        val badgeRect = RectF(
            rightCardRight - badgeWidth,
            cardTop - badgeHeight - (width * 0.006f),
            rightCardRight,
            cardTop - (width * 0.006f)
        )
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C8181818")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(badgeRect, cornerRadius * 0.6f, cornerRadius * 0.6f, badgeBgPaint)
        canvas.drawText(
            badgeText,
            badgeRect.left + badgePadH,
            badgeRect.bottom - badgePadV - (badgeTextSize * 0.15f),
            badgePaint
        )

        // 4. Draw Text Lines Inside Right Card
        var currentY = cardTop + (cardHeight - contentHeight) / 2f
        val textX = actualRightCardLeft + innerPadding

        drawLayoutAt(canvas, titleLayout, textX, currentY)
        currentY += titleLayout.height + lineSpacing

        drawLayoutAt(canvas, addressLayout, textX, currentY)
        currentY += addressLayout.height + lineSpacing

        drawLayoutAt(canvas, coordsLayout, textX, currentY)
        currentY += coordsLayout.height + lineSpacing

        drawLayoutAt(canvas, timeLayout, textX, currentY)

        canvas.restore()
        return output
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.05f)
            .setIncludePad(false)
            .build()
    }

    private fun drawLayoutAt(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
}
