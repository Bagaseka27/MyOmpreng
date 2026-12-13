package com.example.myomprengmobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface

class ResultActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_IMAGE_URI = "extra_image_uri"
        private const val MAX_IMAGE_DIMENSION = 1600
    }

    private lateinit var detector: ObjectDetector
    private lateinit var nutritionCalculator: NutritionCalculator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_result)

        val ivHasilDeteksi = findViewById<ImageView>(R.id.ivHasilDeteksi)
        val tvSkorKelengkapan = findViewById<TextView>(R.id.tvSkorKelengkapan)
        val tvStatusKelengkapan = findViewById<TextView>(R.id.tvStatusKelengkapan)
        val tvRingkasanGizi = findViewById<TextView>(R.id.tvRingkasanGizi)
        val tvDaftarDeteksi = findViewById<TextView>(R.id.tvDaftarDeteksi)
        val btnDeteksiUlang = findViewById<Button>(R.id.btnDeteksiUlang)

        btnDeteksiUlang.setOnClickListener {
            finish()
        }

        val uriString = intent.getStringExtra(EXTRA_IMAGE_URI)
        if (uriString.isNullOrEmpty()) {
            Toast.makeText(this, "Gambar tidak ditemukan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val imageUri = Uri.parse(uriString)
        val bitmap = muatBitmapDenganRotasi(imageUri)
        if (bitmap == null) {
            Toast.makeText(this, "Gagal memuat gambar", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        try {
            detector = ObjectDetector(this)
            nutritionCalculator = NutritionCalculator(this)

            // 1. Jalankan deteksi objek YOLOv11 TFLite
            val detections = detector.detect(bitmap)

            // 2. Gambar bounding box beserta Kategori, Nama Item, dan Confidence (%)
            val bitmapDenganBox = detector.drawDetections(bitmap, detections, nutritionCalculator)
            ivHasilDeteksi.setImageBitmap(bitmapDenganBox)

            // 3. Hitung kelengkapan Isi Piringku & total estimasi nilai gizi
            val evaluasi = nutritionCalculator.hitungEvaluasi(detections)

        tvSkorKelengkapan.text = "Skor Kelengkapan: ${evaluasi.skorKelengkapan}/5 (${evaluasi.persentaseKelengkapan}%)"
        tvStatusKelengkapan.text = buildString {
            if (evaluasi.daftarItem.isEmpty()) {
                append("Status: Tidak ada komponen makanan yang terdeteksi.")
            } else if (evaluasi.kategoriKurang.isEmpty()) {
                append("Status: Lengkap sesuai pedoman Isi Piringku")
            } else {
                append("Komponen Kurang: ${evaluasi.kategoriKurang.joinToString(", ")}")
            }
            if (evaluasi.adaSusu) {
                append("\nPelengkap: Susu terdeteksi (+)")
            }
        }

        tvRingkasanGizi.text = buildString {
            appendLine("• Energi      : ${"%.1f".format(evaluasi.totalEnergi)} kkal")
            appendLine("• Karbohidrat : ${"%.1f".format(evaluasi.totalKarbohidrat)} g")
            appendLine("• Protein     : ${"%.1f".format(evaluasi.totalProtein)} g")
            append("• Lemak       : ${"%.1f".format(evaluasi.totalLemak)} g")
        }

        if (detections.isEmpty()) {
            tvDaftarDeteksi.text = "Tidak ada objek terdeteksi di atas ambang confidence."
        } else {
            val rincian = detections.mapIndexed { index, det ->
                val info = nutritionCalculator.getInfoItem(det.label)
                val kategori = info?.kategori ?: "Lainnya"
                val confPersen = "%.1f".format(det.confidence * 100f)
                val detailGizi = if (info != null) {
                    "   Porsi acuan: ${info.porsi}\n" +
                            "   Gizi: ${info.energi} kkal | Karbo ${info.karbohidrat}g | Protein ${info.protein}g | Lemak ${info.lemak}g"
                } else {
                    "   Data gizi tidak tersedia"
                }
                "${index + 1}. [$kategori] ${det.label} — Confidence: $confPersen%\n$detailGizi"
            }.joinToString("\n\n")
            tvDaftarDeteksi.text = rincian
        }
        } catch (oom: OutOfMemoryError) {
            oom.printStackTrace()
            Log.e("MyOmprengTFL", "OutOfMemory saat memproses gambar", oom)
            Toast.makeText(this, "Memori tidak cukup untuk memproses gambar", Toast.LENGTH_LONG).show()
            finish()
        } catch (error: Exception) {
            error.printStackTrace()
            Log.e("MyOmprengTFL", "Gagal memproses: ${error.javaClass.simpleName}: ${error.message}", error)
            Toast.makeText(
                this,
                "Gagal memproses gambar: ${error.message ?: "kesalahan tidak diketahui"}",
                Toast.LENGTH_LONG
            ).show()
            finish()
        }
    }

    private fun muatBitmapDenganRotasi(uri: Uri): Bitmap? {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsLoaded = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } != null

            if (!boundsLoaded && (bounds.outWidth <= 0 || bounds.outHeight <= 0)) {
                return null
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inSampleSize = hitungInSampleSize(bounds.outWidth, bounds.outHeight)
            }
            var rawBitmap = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }

            if (rawBitmap == null) {
                rawBitmap = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
            val decodedBitmap = rawBitmap ?: return null

            val exifRotation = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (e: Exception) {
                e.printStackTrace()
                0f
            }

            val rotatedBitmap = if (exifRotation != 0f) {
                val matrix = Matrix().apply { postRotate(exifRotation) }
                Bitmap.createBitmap(
                    decodedBitmap,
                    0,
                    0,
                    decodedBitmap.width,
                    decodedBitmap.height,
                    matrix,
                    true
                )
            } else {
                decodedBitmap
            }

            val largestDimension = maxOf(rotatedBitmap.width, rotatedBitmap.height)
            if (largestDimension <= MAX_IMAGE_DIMENSION) {
                return rotatedBitmap
            }

            val scale = MAX_IMAGE_DIMENSION.toFloat() / largestDimension.toFloat()
            val scaledWidth = (rotatedBitmap.width * scale).toInt().coerceAtLeast(1)
            val scaledHeight = (rotatedBitmap.height * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(rotatedBitmap, scaledWidth, scaledHeight, true)
        } catch (oom: OutOfMemoryError) {
            oom.printStackTrace()
            return null
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    private fun hitungInSampleSize(width: Int, height: Int): Int {
        var inSampleSize = 1
        var scaledWidth = width
        var scaledHeight = height

        while (scaledWidth / inSampleSize > MAX_IMAGE_DIMENSION ||
            scaledHeight / inSampleSize > MAX_IMAGE_DIMENSION
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::detector.isInitialized) {
            detector.close()
        }
    }
}