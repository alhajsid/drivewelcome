package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream

/** User images (car photo, logo) stored in app-private files. Zero dependencies. */
object Photos {
    fun carFile(ctx: Context) = File(ctx.filesDir, "car_photo.jpg")
    fun logoFile(ctx: Context) = File(ctx.filesDir, "logo_photo.png")

    fun loadCar(ctx: Context): Bitmap? = decodeFile(carFile(ctx), 1600)
    fun loadLogo(ctx: Context): Bitmap? = decodeFile(logoFile(ctx), 800)

    private fun decodeFile(f: File, maxDim: Int): Bitmap? {
        if (!f.exists() || f.length() == 0L) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) { null }
    }

    /** Decode bytes (any common image), fix EXIF rotation, downscale, save as JPEG. */
    fun saveCarFromBytes(ctx: Context, bytes: ByteArray): Boolean =
        saveFromBytes(bytes, carFile(ctx), 1920, Bitmap.CompressFormat.JPEG)

    fun saveLogoFromBytes(ctx: Context, bytes: ByteArray): Boolean =
        saveFromBytes(bytes, logoFile(ctx), 1024, Bitmap.CompressFormat.PNG)

    private fun saveFromBytes(bytes: ByteArray, dest: File, maxDim: Int,
                              format: Bitmap.CompressFormat): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return false
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }) ?: return false
            bmp = applyExifRotation(bytes, bmp)
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest
                bmp = Bitmap.createScaledBitmap(bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1), true)
            }
            FileOutputStream(dest).use { bmp.compress(format, 90, it) }
            dest.exists() && dest.length() > 0
        } catch (_: Exception) { false }
    }

    private fun applyExifRotation(bytes: ByteArray, bmp: Bitmap): Bitmap {
        return try {
            val exif = android.media.ExifInterface(ByteArrayInputStream(bytes))
            val orientation = exif.getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL)
            val degrees = when (orientation) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) bmp
            else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height,
                Matrix().apply { postRotate(degrees) }, true)
        } catch (_: Exception) { bmp }
    }

    fun deleteCar(ctx: Context) { carFile(ctx).delete() }
    fun deleteLogo(ctx: Context) { logoFile(ctx).delete() }
}
