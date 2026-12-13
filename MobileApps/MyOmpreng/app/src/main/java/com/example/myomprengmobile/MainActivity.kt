package com.example.myomprengmobile

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : AppCompatActivity() {

    private var cameraImageUri: Uri? = null

    private val pickGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val localUri = salinGambarKeCache(uri)
            if (localUri != null) {
                bukaHalamanHasil(localUri)
            } else {
                Toast.makeText(this, "Gagal menyalin gambar dari galeri", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val uri = cameraImageUri
        if (success && uri != null) {
            bukaHalamanHasil(uri)
        } else {
            Toast.makeText(this, "Pengambilan foto dibatalkan", Toast.LENGTH_SHORT).show()
        }
    }

    private val requestCameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            luncurkanKamera()
        } else {
            Toast.makeText(this, "Izin kamera diperlukan untuk mengambil foto", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnKamera = findViewById<Button>(R.id.btnKamera)
        val btnGaleri = findViewById<Button>(R.id.btnGaleri)

        btnKamera.setOnClickListener {
            cekIzinDanBukaKamera()
        }

        btnGaleri.setOnClickListener {
            pickGalleryLauncher.launch("image/*")
        }
    }

    private fun cekIzinDanBukaKamera() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            luncurkanKamera()
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun luncurkanKamera() {
        val imagesFolder = File(cacheDir, "images")
        if (!imagesFolder.exists()) {
            imagesFolder.mkdirs()
        }
        val imageFile = File(imagesFolder, "ompreng_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${packageName}.fileprovider",
            imageFile
        )
        cameraImageUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun bukaHalamanHasil(imageUri: Uri) {
        val intent = Intent(this, ResultActivity::class.java).apply {
            putExtra(ResultActivity.EXTRA_IMAGE_URI, imageUri.toString())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(contentResolver, "image", imageUri)
        }
        startActivity(intent)
    }

    private fun salinGambarKeCache(sourceUri: Uri): Uri? {
        return try {
            val imagesFolder = File(cacheDir, "gallery")
            if (!imagesFolder.exists()) {
                imagesFolder.mkdirs()
            }

            val extension = contentResolver.getType(sourceUri)
                ?.substringAfterLast('/', "jpg")
                ?.takeIf { it.isNotBlank() }
                ?: "jpg"
            val imageFile = File(
                imagesFolder,
                "gallery_${System.currentTimeMillis()}.$extension"
            )

            contentResolver.openInputStream(sourceUri)?.use { input ->
                imageFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                imageFile
            )
        } catch (error: Exception) {
            error.printStackTrace()
            null
        }
    }
}