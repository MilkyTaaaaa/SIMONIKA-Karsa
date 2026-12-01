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
fun RekanScreen(viewModel: MainViewModel) {
    val uiState = viewModel.uiState

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Status Rekan Hari Ini", fontWeight = FontWeight.Bold)
                Text(
                    "Tanggal: ${uiState.tanggalHariIni.ifBlank { "-" }}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(onClick = { viewModel.loadRekanHariIni() }) {
                Text("Refresh")
            }
        }

        if (uiState.rekanList.isEmpty()) {
            Text(
                "Belum ada data rekan hari ini.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.rekanList) { rekan ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(rekan.nama, fontWeight = FontWeight.Bold)
                                Text(
                                    rekan.status,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text(
                                "${rekan.jabatan ?: "-"} • ${rekan.padukuhan ?: "-"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!rekan.jamPresensi.isNullOrBlank()) {
                                Text("Jam: ${rekan.jamPresensi}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (!rekan.agenda.isNullOrBlank()) {
                                Text("Keterangan: ${rekan.agenda}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}