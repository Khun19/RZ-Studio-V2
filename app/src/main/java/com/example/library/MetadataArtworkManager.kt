package com.example.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class AudioMetadataPayload(
    val title: String,
    val artist: String,
    val album: String,
    val dateIso: String,
    val genre: String,
    val aiStyle: String,
    val instrumentsCsv: String,
    val tempoBpm: Int,
    val musicalKey: String,
    val qualityLabel: String
)

object MetadataArtworkManager {

    fun buildAutoFileName(meta: AudioMetadataPayload): String {
        val t = meta.title.trim().ifBlank { "Untitled" }.replace(Regex("\\s+"), "_")
        val a = meta.artist.trim().ifBlank { "Artist" }.replace(Regex("\\s+"), "_")
        val s = meta.aiStyle.trim().ifBlank { "Original" }.replace(Regex("\\s+"), "_")
        val d = meta.dateIso.trim().ifBlank { "2026-12-01" }
        return "${t}_${a}_${s}_${d}".take(64)
    }

    fun createCameraOutputUri(context: Context): Pair<File, Uri> {
        val dir = File(context.filesDir, "artwork").apply { mkdirs() }
        val file = File(dir, "cam_cover_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    fun cropAndSaveArtwork(
        context: Context,
        sourceUri: Uri?,
        drawableResId: Int?,
        zoom: Float = 1f,
        rotationDegrees: Float = 0f
    ): Pair<Uri, ByteArray>? {
        val rawBitmap: Bitmap = when {
            sourceUri != null -> context.contentResolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it)
            }
            drawableResId != null -> BitmapFactory.decodeResource(context.resources, drawableResId)
            else -> null
        } ?: return null

        val minDim = minOf(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
        val cropSize = (minDim / zoom.coerceIn(1f, 3f)).toInt().coerceAtLeast(32)
        val left = ((rawBitmap.width - cropSize) / 2).coerceAtLeast(0)
        val top = ((rawBitmap.height - cropSize) / 2).coerceAtLeast(0)

        val matrix = Matrix().apply {
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
        }
        val cropped = Bitmap.createBitmap(rawBitmap, left, top, cropSize, cropSize, matrix, true)
        val scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true)

        val dir = File(context.filesDir, "artwork").apply { mkdirs() }
        val outFile = File(dir, "cover_${System.currentTimeMillis()}.jpg")
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
        val bytes = baos.toByteArray()
        FileOutputStream(outFile).use { it.write(bytes) }

        return Uri.fromFile(outFile) to bytes
    }
}
