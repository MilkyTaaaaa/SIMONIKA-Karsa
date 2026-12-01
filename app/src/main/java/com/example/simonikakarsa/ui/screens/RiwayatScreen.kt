package com.example.simonikakarsa.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.simonikakarsa.viewmodel.MainViewModel

@Composable
fun RiwayatScreen(viewModel: MainViewModel) {
    val uiState = viewModel.uiState

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Filter Bulan (YYYY-MM)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = uiState.selectedBulan,
                onValueChange = { viewModel.updateSelectedBulan(it) },
                label = { Text("Bulan (YYYY-MM)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { viewModel.loadRiwayatDanRekap(uiState.selectedBulan) },
                enabled = !uiState.isLoading
            ) {
                Text("Muat")
            }
        }

        // Indikator Cache Offline SQLite
        if (uiState.isOfflineCache) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Mode Offline: menampilkan data terakhir dari cache SQLite lokal.",
                    modifier = Modifier.padding(10.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Ringkasan Rekap Bulanan (GET /presensi/rekap)
        uiState.rekapItem?.let { rekap ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Rekap ${uiState.selectedBulan} — Kehadiran: ${rekap.persentaseKehadiran}%",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Hari Kerja: ${rekap.hariKerjaEfektif} | Hadir: ${rekap.jumlahHadir} | Izin: ${rekap.izin} | Terlambat: ${rekap.terlambat}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Text("Riwayat Presensi (${uiState.riwayatList.size})", fontWeight = FontWeight.Bold)

        if (uiState.riwayatList.isEmpty()) {
            Text(
                "Belum ada catatan presensi.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.riwayatList) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${item.date} • ${item.time}", fontWeight = FontWeight.Bold)
                                Text(
                                    item.type.uppercase(),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            val statusInfo = buildList {
                                item.jarakMeter?.let { add("Jarak: ${it}m") }
                                item.isInRadius?.let { add(if (it) "Dalam Radius" else "Luar Radius") }
                                if (item.isTerlambat) add("TERLAMBAT")
                            }.joinToString(" • ")

                            if (statusInfo.isNotBlank()) {
                                Text(statusInfo, style = MaterialTheme.typography.bodySmall)
                            }
                            if (!item.keterangan.isNullOrBlank()) {
                                Text("Ket: ${item.keterangan}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}