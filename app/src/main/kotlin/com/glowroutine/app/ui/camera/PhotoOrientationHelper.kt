package com.glowroutine.app.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

object PhotoOrientationHelper {

    fun normalizeAndOptionalFlip(photoPath: String, flipHorizontally: Boolean): Boolean {
        return runCatching {
            val file = File(photoPath)
            if (!file.exists()) return false

            val exif = ExifInterface(photoPath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
            }

            if (flipHorizontally) {
                matrix.postScale(-1f, 1f)
            }

            if (matrix.isIdentity) return true

            val rawBitmap = BitmapFactory.decodeFile(photoPath) ?: return false
            val transformed = Bitmap.createBitmap(
                rawBitmap,
                0,
                0,
                rawBitmap.width,
                rawBitmap.height,
                matrix,
                true,
            )
            if (transformed != rawBitmap) {
                rawBitmap.recycle()
            }

            FileOutputStream(file).use { out ->
                transformed.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            transformed.recycle()

            val updatedExif = ExifInterface(photoPath)
            updatedExif.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString(),
            )
            updatedExif.saveAttributes()
            true
        }.getOrDefault(false)
    }
}
