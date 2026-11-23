package com.kodaic.gpsmapcamera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.openlocationcode.OpenLocationCode
import com.kodaic.gpsmapcamera.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentLocation: Location? = null
    private var currentMetadata: LocationMetadata? = null
    private var watermarkedBitmap: Bitmap? = null
    private var tempCameraUri: Uri? = null

    private val fusedLocationClient by lazy {
        LocationServices.getFusedLocationProviderClient(this)
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineGranted || coarseGranted) {
            fetchCurrentLocation()
        } else {
            binding.tvLocationStatus.text = "Location permission denied. Enable GPS permission."
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && tempCameraUri != null) {
            processImageUri(tempCameraUri!!)
        }
    }

    private val pickGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            processImageUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkPermissionsAndFetchLocation()

        binding.btnCapture.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.CAMERA,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            } else {
                launchCamera()
            }
        }

        binding.btnPickGallery.setOnClickListener {
            pickGalleryLauncher.launch("image/*")
        }

        binding.btnSave.setOnClickListener {
            watermarkedBitmap?.let { bmp ->
                saveBitmapToGallery(bmp)
            }
        }
    }

    private fun checkPermissionsAndFetchLocation() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.CAMERA)
        }

        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            fetchCurrentLocation()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentLocation() {
        binding.tvLocationStatus.text = "Acquiring GPS coordinates..."
        val cts = CancellationTokenSource()
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    currentLocation = loc
                    resolveAddressMetadata(loc)
                } else {
                    fusedLocationClient.lastLocation.addOnSuccessListener { last ->
                        if (last != null) {
                            currentLocation = last
                            resolveAddressMetadata(last)
                        } else {
                            binding.tvLocationStatus.text = "Unable to get GPS fix. Turn on Location."
                        }
                    }
                }
            }
            .addOnFailureListener {
                binding.tvLocationStatus.text = "Location error: ${it.message}"
            }
    }

    private fun resolveAddressMetadata(location: Location) {
        lifecycleScope.launch {
            val meta = withContext(Dispatchers.IO) {
                buildMetadata(location.latitude, location.longitude)
            }
            currentMetadata = meta
            binding.tvLocationStatus.text =
                "${meta.headerTitle} | Lat ${String.format(Locale.US, "%.6f", meta.latitude)}°, Long ${String.format(Locale.US, "%.6f", meta.longitude)}°"
        }
    }

    @Suppress("DEPRECATION")
    private fun buildMetadata(lat: Double, lng: Double): LocationMetadata {
        val fullPlusCode = OpenLocationCode.encode(lat, lng, 10)
        val shortPlusCode = if (fullPlusCode.length >= 6) fullPlusCode.substring(4) else fullPlusCode

        var header = "Unknown Location"
        var fullAddress = String.format(Locale.US, "%.6f, %.6f", lat, lng)

        try {
            val geocoder = Geocoder(this, Locale.getDefault())
            val addresses = geocoder.getFromLocation(lat, lng, 1)
            if (!addresses.isNullOrEmpty()) {
                val addr = addresses[0]
                val city = addr.locality ?: addr.subAdminArea ?: ""
                val state = addr.adminArea ?: ""
                val country = addr.countryName ?: ""
                header = listOf(city, state, country)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                    .ifBlank { "Location Tagged" }

                fullAddress = addr.getAddressLine(0) ?: header
            }
        } catch (_: Exception) {
        }

        val now = Date()
        val dateFormat = SimpleDateFormat("EEEE, dd/MM/yyyy hh:mm a", Locale.ENGLISH)
        val tz = TimeZone.getDefault()
        val offsetMillis = tz.getOffset(now.time)
        val sign = if (offsetMillis >= 0) "+" else "-"
        val absMinutes = kotlin.math.abs(offsetMillis) / 60000
        val hours = absMinutes / 60
        val mins = absMinutes % 60
        val gmtString = String.format(Locale.US, "GMT %s%02d:%02d", sign, hours, mins)

        val timestamp = "${dateFormat.format(now)} $gmtString"

        return LocationMetadata(
            latitude = lat,
            longitude = lng,
            headerTitle = header,
            fullAddress = fullAddress,
            plusCode = shortPlusCode,
            formattedTimestamp = timestamp
        )
    }

    private fun launchCamera() {
        val photoFile = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            this,
            "${packageName}.fileprovider",
            photoFile
        )
        tempCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun processImageUri(uri: Uri) {
        val meta = currentMetadata
        if (meta == null) {
            Toast.makeText(this, "Waiting for GPS lock. Try again in a moment.", Toast.LENGTH_SHORT).show()
            fetchCurrentLocation()
            return
        }

        binding.tvLocationStatus.text = "Generating watermark..."
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val rawBitmap = decodeCorrectedBitmap(uri) ?: return@withContext null
                val mapThumb = MapTileHelper.fetchMapThumbnail(meta.latitude, meta.longitude, 320)
                val stamped = WatermarkGenerator.applyWatermark(rawBitmap, meta, mapThumb)
                rawBitmap.recycle()
                mapThumb.recycle()
                stamped
            }

            if (result != null) {
                watermarkedBitmap?.recycle()
                watermarkedBitmap = result
                binding.ivPreview.setImageBitmap(result)
                binding.btnSave.isEnabled = true
                binding.tvLocationStatus.text = "Watermark applied: ${meta.headerTitle}"
            } else {
                Toast.makeText(this@MainActivity, "Failed to load image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun decodeCorrectedBitmap(uri: Uri): Bitmap? {
        val input1 = contentResolver.openInputStream(uri) ?: return null
        val bitmap = input1.use { BitmapFactory.decodeStream(it) } ?: return null

        val input2 = contentResolver.openInputStream(uri) ?: return bitmap
        val orientation = input2.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return bitmap
        }

        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {
        lifecycleScope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                val filename = "GPS_IMG_${System.currentTimeMillis()}.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GPSMapCamera")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext null

                contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                }
                uri
            }

            if (savedUri != null) {
                Toast.makeText(this@MainActivity, "Saved to Pictures/GPSMapCamera", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@MainActivity, "Failed to save image", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
