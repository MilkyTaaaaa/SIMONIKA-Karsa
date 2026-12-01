package com.example.simonikakarsa.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.simonikakarsa.utils.FileUtils
import com.example.simonikakarsa.viewmodel.MainViewModel
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PresensiScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState = viewModel.uiState
    val fusedClient = remember { LocationServices.getFusedLocationProviderClient(context) }

    var activeForm by remember { mutableStateOf("datang") } // datang | izin | pulang_awal

    // State Form Datang / Tugas Luar
    var presensiType by remember { mutableStateOf("datang") } // datang | tugas_luar
    var buktiType by remember { mutableStateOf("selfie") } // selfie | surat_tugas
    var latitude by remember { mutableStateOf<Double?>(null) }
    var longitude by remember { mutableStateOf<Double?>(null) }
    var gpsStatus by remember { mutableStateOf("Belum mengambil lokasi GPS") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // State Form Izin & Pulang Awal
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var izinDate by remember { mutableStateOf(today) }
    var izinKet by remember { mutableStateOf("") }
    var pulangAwalKet by remember { mutableStateOf("") }

    @SuppressLint("MissingPermission")
    fun fetchGps() {
        gpsStatus = "Mengambil koordinat GPS..."
        fusedClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            CancellationTokenSource().token
        ).addOnSuccessListener { loc ->
            if (loc != null) {
                latitude = loc.latitude
                longitude = loc.longitude
                gpsStatus = String.format(Locale.US, "Lat: %.7f, Lng: %.7f", loc.latitude, loc.longitude)
            } else {
                fusedClient.lastLocation.addOnSuccessListener { last ->
                    if (last != null) {
                        latitude = last.latitude
                        longitude = last.longitude
                        gpsStatus = String.format(Locale.US, "Lat: %.7f, Lng: %.7f (cache)", last.latitude, last.longitude)
                    } else {
                        gpsStatus = "Lokasi tidak tersedia. Set koordinat di Extended Controls Emulator."
                    }
                }
            }
        }.addOnFailureListener {
            gpsStatus = "Gagal mengambil GPS: ${it.localizedMessage}"
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.any { it }) {
            fetchGps()
        } else {
            gpsStatus = "Izin lokasi ditolak"
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            selectedUri = pendingCameraUri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = FileUtils.createCameraImageUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) selectedUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pemilih Mode Endpoint Presensi
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = activeForm == "datang",
                onClick = { activeForm = "datang" },
                label = { Text("Datang / TL") }
            )
            FilterChip(
                selected = activeForm == "izin",
                onClick = { activeForm = "izin" },
                label = { Text("Izin") }
            )
            FilterChip(
                selected = activeForm == "pulang_awal",
                onClick = { activeForm = "pulang_awal" },
                label = { Text("Pulang Awal") }
            )
        }

        when (activeForm) {
            "datang" -> {
                Text("Presensi Kehadiran", fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = presensiType == "datang",
                        onClick = { presensiType = "datang" },
                        label = { Text("Hadir Kantor") }
                    )
                    FilterChip(
                        selected = presensiType == "tugas_luar",
                        onClick = { presensiType = "tugas_luar" },
                        label = { Text("Tugas Luar") }
                    )
                }

                if (presensiType == "tugas_luar") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = buktiType == "selfie",
                            onClick = { buktiType = "selfie" },
                            label = { Text("Bukti: Selfie") }
                        )
                        FilterChip(
                            selected = buktiType == "surat_tugas",
                            onClick = { buktiType = "surat_tugas" },
                            label = { Text("Bukti: Surat Tugas") }
                        )
                    }
                }

                // Kartu GPS
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Koordinat GPS", fontWeight = FontWeight.SemiBold)
                        Text(gpsStatus, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.ACCESS_FINE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) fetchGps()
                                else locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Ambil Lokasi GPS")
                        }
                    }
                }

                // Kartu Upload Bukti
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Lampiran Bukti (Maks 5 MB)", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val camOk = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (camOk) {
                                        val uri = FileUtils.createCameraImageUri(context)
                                        pendingCameraUri = uri
                                        cameraLauncher.launch(uri)
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Kamera")
                            }
                            OutlinedButton(
                                onClick = {
                                    val mime = if (presensiType == "tugas_luar" && buktiType == "surat_tugas") "*/*" else "image/*"
                                    filePickerLauncher.launch(mime)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Pilih Berkas")
                            }
                        }

                        if (selectedUri != null) {
                            val mime = context.contentResolver.getType(selectedUri!!) ?: "image/jpeg"
                            if (mime.startsWith("image/")) {
                                AsyncImage(
                                    model = selectedUri,
                                    contentDescription = "Preview Bukti",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                )
                            } else {
                                Text("Berkas siap unggah: ${selectedUri!!.lastPathSegment}")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.draftAgenda,
                    onValueChange = { viewModel.updateDraftAgenda(it) },
                    label = {
                        Text(
                            if (presensiType == "tugas_luar") "Lokasi / Keterangan Tugas Luar"
                            else "Agenda Hari Ini (tersimpan otomatis sebagai draft)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        viewModel.submitPresensiDatang(
                            type = presensiType,
                            latitude = latitude,
                            longitude = longitude,
                            buktiType = if (presensiType == "tugas_luar") buktiType else null,
                            keterangan = uiState.draftAgenda,
                            buktiUri = selectedUri
                        )
                    },
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(if (uiState.isLoading) "Mengirim..." else "Kirim Presensi")
                }
            }

            "izin" -> {
                Text("Pengajuan Izin (POST /presensi/izin)", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = izinDate,
                    onValueChange = { izinDate = it },
                    label = { Text("Tanggal (YYYY-MM-DD, Senin–Jumat)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = izinKet,
                    onValueChange = { izinKet = it },
                    label = { Text("Alasan Izin / Sakit") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitIzin(izinDate, izinKet) },
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(if (uiState.isLoading) "Mengirim..." else "Ajukan Izin")
                }
            }

            "pulang_awal" -> {
                Text("Catat Pulang Awal (POST /presensi/pulang-awal)", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = pulangAwalKet,
                    onValueChange = { pulangAwalKet = it },
                    label = { Text("Alasan Pulang Awal") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitPulangAwal(pulangAwalKet) },
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(if (uiState.isLoading) "Mengirim..." else "Kirim Pulang Awal")
                }
            }
        }
    }
}