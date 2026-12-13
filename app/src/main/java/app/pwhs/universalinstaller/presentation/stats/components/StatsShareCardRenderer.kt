package app.pwhs.universalinstaller.presentation.stats.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.Formatter
import android.widget.Toast
import androidx.core.content.FileProvider
import app.pwhs.universalinstaller.BuildConfig
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.MilestoneProgress
import app.pwhs.universalinstaller.domain.stats.MilestoneRarity
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders high-DPI shareable PNG cards (Wrapped Trading Card & Single Collectible Trophy Card)
 * using Android Canvas and shares them via FileProvider.
 */
object StatsShareCardRenderer {

    suspend fun shareWrappedCard(
        context: Context,
        summary: UserStatsSummary,
        hideAppNames: Boolean,
    ) {
        val file = withContext(Dispatchers.Default) {
            runCatching { renderWrappedBitmap(context, summary, hideAppNames) }
                .mapCatching { bmp -> saveBitmapToShareCache(context, bmp, "sideload_wrapped.png") }
                .onFailure { Timber.w(it, "Failed to render wrapped share card") }
                .getOrNull()
        }
        launchImageShare(context, file)
    }

    suspend fun shareMilestoneCard(
        context: Context,
        item: MilestoneProgress,
    ) {
        val file = withContext(Dispatchers.Default) {
            runCatching { renderMilestoneBitmap(context, item) }
                .mapCatching { bmp -> saveBitmapToShareCache(context, bmp, "trophy_${item.id.name.lowercase()}.png") }
                .onFailure { Timber.w(it, "Failed to render milestone share card") }
                .getOrNull()
        }
        launchImageShare(context, file)
    }

    private fun renderWrappedBitmap(
        context: Context,
        summary: UserStatsSummary,
        hideAppNames: Boolean,
    ): Bitmap {
        val width = 1080
        val height = 1440
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val (accentInt, secondaryInt) = rarityColorsInt(summary.persona.rarity)
        val year = Calendar.getInstance().get(Calendar.YEAR)

        // Outer holographic gradient border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(accentInt, secondaryInt, Color.parseColor("#38BDF8")),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), 64f, 64f, borderPaint)

        // Inner dark card body
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
        canvas.drawRoundRect(RectF(18f, 18f, width - 18f, height - 18f), 52f, 52f, bodyPaint)

        // Header: Rarity + Clean Rate
        val rarityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rarityLabel = "★ ${context.getString(summary.persona.rarity.labelRes).uppercase()} • RECAP $year"
        canvas.drawText(rarityLabel, 72f, 118f, rarityPaint)

        val hpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22C55E")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("${summary.successRatePercent}% CLEAN", width - 72f, 118f, hpPaint)

        // Persona Title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(context.getString(summary.persona.titleRes), 72f, 214f, titlePaint)

        // Framed Crest Window
        val windowRect = RectF(64f, 260f, width - 64f, 650f)
        val windowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B") }
        canvas.drawRoundRect(windowRect, 36f, 36f, windowPaint)
        drawMascot(
            context = context,
            canvas = canvas,
            resId = app.pwhs.core.R.drawable.mascot_stats_wrapped,
            cx = 240f,
            cy = 455f,
            sizePx = 290f,
        )

        val bigStatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 64f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 34f
        }
        val volFormatted = Formatter.formatShortFileSize(context, summary.totalBytesInstalled)
        val (floppies, _) = formatFunVolume(context, summary.totalBytesInstalled, unitMode = 1)
        canvas.drawText("${summary.totalSuccessInstalls} ${context.getString(R.string.stats_category_install)}", 420f, 415f, bigStatPaint)
        canvas.drawText(volFormatted, 420f, 480f, rarityPaint.apply { textSize = 46f })
        canvas.drawText("≈ $floppies", 420f, 545f, subPaint)

        // Passive Ability Block
        val abilityRect = RectF(64f, 690f, width - 64f, 920f)
        canvas.drawRoundRect(abilityRect, 32f, 32f, windowPaint)
        val abilityTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            "${context.getString(R.string.stats_wrapped_ability_tag)}: ${context.getString(summary.persona.abilityTitleRes)}",
            104f,
            765f,
            abilityTitlePaint,
        )
        drawWrappedText(
            canvas = canvas,
            text = context.getString(summary.persona.abilityDescRes),
            x = 104f,
            startY = 825f,
            maxWidth = width - 208f,
            paint = subPaint.apply { color = Color.parseColor("#CBD5E1"); textSize = 34f },
            lineHeight = 46f,
        )

        // 3 Footer Stat Tiles
        val topApp = when {
            hideAppNames -> context.getString(R.string.stats_wrapped_hidden_app)
            summary.topUpdatedApps.isNotEmpty() -> summary.topUpdatedApps.first().appName
            else -> "—"
        }
        val bestStreak = summary.longestCleanStreak.coerceAtLeast(summary.cleanInstallStreak).toString()
        val weakness = context.getString(summary.persona.weaknessRes)
        val tileW = (width - 128f - 40f) / 3f
        val tiles = listOf(
            Triple(context.getString(R.string.stats_wrapped_top_app_label), topApp, Color.WHITE),
            Triple(context.getString(R.string.stats_wrapped_streak_label), bestStreak, Color.parseColor("#F97316")),
            Triple(context.getString(R.string.stats_wrapped_weakness_label), weakness, Color.parseColor("#F87171")),
        )
        tiles.forEachIndexed { i, (label, value, color) ->
            val left = 64f + i * (tileW + 20f)
            val rect = RectF(left, 960f, left + tileW, 1170f)
            canvas.drawRoundRect(rect, 28f, 28f, windowPaint)
            val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.parseColor("#94A3B8")
                textSize = 28f
                textAlign = Paint.Align.CENTER
            }
            val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(label, rect.centerX(), 1030f, labelP)
            val clippedVal = if (value.length > 14) value.take(13) + "…" else value
            canvas.drawText(clippedVal, rect.centerX(), 1105f, valP)
        }

        // Footer Branding
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 30f
        }
        canvas.drawText("🔒 ${context.getString(R.string.stats_wrapped_on_device_footer)}", 72f, height - 86f, footerPaint)
        footerPaint.textAlign = Paint.Align.RIGHT
        footerPaint.color = Color.WHITE
        footerPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Universal Installer", width - 72f, height - 86f, footerPaint)

        return bmp
    }

    private fun renderMilestoneBitmap(
        context: Context,
        item: MilestoneProgress,
    ): Bitmap {
        val size = 1080
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val (accentInt, secondaryInt) = rarityColorsInt(item.id.rarity)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(accentInt, secondaryInt),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 64f, 64f, borderPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
        canvas.drawRoundRect(RectF(18f, 18f, size - 18f, size - 18f), 52f, 52f, bodyPaint)

        val mascotRes = when (item.id.category) {
            app.pwhs.universalinstaller.domain.stats.MilestoneCategory.SECURITY ->
                if (item.id.rarity == MilestoneRarity.EPIC || item.id.rarity == MilestoneRarity.LEGENDARY) {
                    app.pwhs.core.R.drawable.mascot_appshield_pro
                } else {
                    app.pwhs.core.R.drawable.mascot_appshield_safe
                }
            app.pwhs.universalinstaller.domain.stats.MilestoneCategory.STORAGE ->
                app.pwhs.core.R.drawable.mascot_stats_storage
            else -> app.pwhs.core.R.drawable.mascot_stats_milestone
        }
        drawMascot(
            context = context,
            canvas = canvas,
            resId = mascotRes,
            cx = size / 2f,
            cy = 340f,
            sizePx = 360f,
        )

        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("★ ${context.getString(item.id.rarity.labelRes).uppercase()}", size / 2f, 610f, centerPaint)

        centerPaint.color = Color.WHITE
        centerPaint.textSize = 64f
        canvas.drawText(context.getString(item.id.titleRes), size / 2f, 700f, centerPaint)

        val descPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 36f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(context.getString(item.id.descRes), size / 2f, 775f, descPaint)

        val dateText = item.unlockedAtMillis?.let {
            context.getString(R.string.stats_milestone_unlocked_on, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)))
        } ?: context.getString(R.string.milestone_unlocked_label)
        descPaint.color = Color.parseColor("#94A3B8")
        descPaint.textSize = 32f
        canvas.drawText("$dateText • Universal Installer", size / 2f, size - 88f, descPaint)

        return bmp
    }

    private fun drawHexagon(canvas: Canvas, cx: Float, cy: Float, radius: Float, accentInt: Int) {
        val hexPath = Path().apply {
            for (i in 0 until 6) {
                val angle = PI / 3.0 * i - PI / 2.0
                val x = cx + radius * cos(angle).toFloat()
                val y = cy + radius * sin(angle).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            alpha = 46
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        canvas.drawPath(hexPath, fillPaint)
        canvas.drawPath(hexPath, strokePaint)

        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = radius * 0.72f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("★", cx, cy + radius * 0.26f, starPaint)
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
    ) {
        val words = text.split(" ")
        var line = ""
        var y = startY
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line = candidate
            } else {
                canvas.drawText(line, x, y, paint)
                line = word
                y += lineHeight
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, x, y, paint)
        }
    }

    private fun drawMascot(
        context: Context,
        canvas: Canvas,
        resId: Int,
        cx: Float,
        cy: Float,
        sizePx: Float,
    ) {
        val mascot = runCatching { BitmapFactory.decodeResource(context.resources, resId) }.getOrNull() ?: return
        val half = sizePx / 2f
        val dst = RectF(cx - half, cy - half, cx + half, cy + half)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(mascot, null, dst, paint)
        mascot.recycle()
    }

    private fun rarityColorsInt(rarity: MilestoneRarity): Pair<Int, Int> = when (rarity) {
        MilestoneRarity.COMMON -> Color.parseColor("#94A3B8") to Color.parseColor("#CBD5E1")
        MilestoneRarity.RARE -> Color.parseColor("#38BDF8") to Color.parseColor("#2563EB")
        MilestoneRarity.EPIC -> Color.parseColor("#C084FC") to Color.parseColor("#9333EA")
        MilestoneRarity.LEGENDARY -> Color.parseColor("#EAB308") to Color.parseColor("#F97316")
    }

    private fun saveBitmapToShareCache(context: Context, bmp: Bitmap, fileName: String): File {
        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        val outFile = File(shareDir, fileName)
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bmp.recycle()
        return outFile
    }

    private fun launchImageShare(context: Context, file: File?) {
        if (file == null || !file.exists()) {
            Toast.makeText(context, R.string.stats_share_card_failed, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.stats_share_card_chooser)),
            )
        }.onFailure {
            Timber.w(it, "Failed to launch share chooser")
            Toast.makeText(context, R.string.stats_share_card_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
