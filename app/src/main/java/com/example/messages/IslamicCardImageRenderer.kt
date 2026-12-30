package com.example.messages

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object IslamicCardImageRenderer {
    private const val CARD_SIZE_PX = 1080
    private const val SHARED_SUBDIR = "shared_cards"
    private const val MAX_CACHED_CARDS = 8

    suspend fun renderAndShareCard(
        context: Context,
        message: IslamicMessageItem
    ) {
        val outputFile = withContext(Dispatchers.IO) {
            renderCardPng(context.applicationContext, message)
        } ?: return

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outputFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, message.toShareableText())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(shareIntent, "مشاركة البطاقة كصورة"))
        } catch (_: Exception) {
        }
    }

    private fun renderCardPng(context: Context, message: IslamicMessageItem): File? {
        val dir = File(context.cacheDir, SHARED_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        cleanupOldCards(dir)

        val bitmap = Bitmap.createBitmap(CARD_SIZE_PX, CARD_SIZE_PX, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            drawIslamicCard(context, canvas, message)
            val file = File(dir, "mihrabi_card_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            return file
        } catch (_: Exception) {
            return null
        } finally {
            bitmap.recycle()
        }
    }

    private fun cleanupOldCards(dir: File) {
        try {
            val files = dir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            if (files.size > MAX_CACHED_CARDS) {
                files.drop(MAX_CACHED_CARDS).forEach { it.delete() }
            }
        } catch (_: Exception) {
        }
    }

    private fun drawIslamicCard(context: Context, canvas: Canvas, message: IslamicMessageItem) {
        val size = CARD_SIZE_PX.toFloat()

        // Rich emerald Islamic gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size, size,
                intArrayOf(
                    Color.parseColor("#0B3B3E"),
                    Color.parseColor("#0F5257"),
                    Color.parseColor("#0A2F32")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size, size, bgPaint)

        // Subtle ornate outer & inner gold frames
        val outerFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.parseColor("#D4AF37")
        }
        canvas.drawRoundRect(RectF(44f, 44f, size - 44f, size - 44f), 38f, 38f, outerFrame)

        val innerFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#66D4AF37")
        }
        canvas.drawRoundRect(RectF(62f, 62f, size - 62f, size - 62f), 28f, 28f, innerFrame)

        val amiriBold: Typeface = try {
            ResourcesCompat.getFont(context, R.font.amiri_bold) ?: Typeface.DEFAULT_BOLD
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }
        val amiriRegular: Typeface = try {
            ResourcesCompat.getFont(context, R.font.amiri) ?: Typeface.DEFAULT
        } catch (_: Exception) {
            Typeface.DEFAULT
        }

        // Category pill header
        val pillText = if (message.category == IslamicMessageCategory.FRIDAY) {
            "✦ جمعة مباركة • ${message.category.titleAr} ✦"
        } else {
            "✦ ${message.category.titleAr} ✦"
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F3D98B")
            textSize = 36f
            textAlign = Paint.Align.CENTER
            typeface = amiriBold
        }
        canvas.drawText(pillText, size / 2f, 148f, headerPaint)

        // Thin gold divider under header
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#88D4AF37")
            strokeWidth = 2.5f
        }
        canvas.drawLine(size * 0.28f, 180f, size * 0.72f, 180f, dividerPaint)

        // Centered RTL Arabic message body
        val contentWidth = (size - 200f).toInt()
        val fontSizePx = when {
            message.text.length <= 90 -> 58f
            message.text.length <= 160 -> 50f
            message.text.length <= 240 -> 44f
            else -> 38f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDF8EC")
            textSize = fontSizePx
            typeface = amiriBold
        }
        val layout = StaticLayout.Builder
            .obtain(message.text.trim(), 0, message.text.trim().length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(14f, 1.18f)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .build()

        val bodyTop = ((size - layout.height) / 2f) - 18f
        canvas.save()
        canvas.translate(100f, bodyTop.coerceAtLeast(210f))
        layout.draw(canvas)
        canvas.restore()

        // Optional attribution line
        if (message.attribution.isNotBlank()) {
            val attrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E6D5A7")
                textSize = 30f
                textAlign = Paint.Align.CENTER
                typeface = amiriRegular
            }
            val attrY = (bodyTop + layout.height + 68f).coerceAtMost(size - 165f)
            canvas.drawText("— ${message.attribution}", size / 2f, attrY, attrPaint)
        }

        // Subtle footer branding
        canvas.drawLine(size * 0.34f, size - 128f, size * 0.66f, size - 128f, dividerPaint)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D4AF37")
            textSize = 30f
            textAlign = Paint.Align.CENTER
            typeface = amiriBold
        }
        canvas.drawText("تطبيق محرابي", size / 2f, size - 86f, footerPaint)
    }
}
