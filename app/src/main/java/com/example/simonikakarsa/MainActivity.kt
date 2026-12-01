package com.example.simonikakarsa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.simonikakarsa.ui.screens.LoginScreen
import com.example.simonikakarsa.ui.screens.PresensiScreen
import com.example.simonikakarsa.ui.screens.RekanScreen
import com.example.simonikakarsa.ui.screens.RiwayatScreen
import com.example.simonikakarsa.ui.theme.SIMONIKAKarsaTheme
import com.example.simonikakarsa.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SIMONIKAKarsaTheme {
                SimonikaApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimonikaApp(viewModel: MainViewModel = viewModel()) {
    val uiState = viewModel.uiState
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (uiState.isLoggedIn) {
                TopAppBar(
                    title = {
                        Column {
                            Text("SIMONIKA Karsa", fontWeight = FontWeight.Bold)
                            Text(
                                "${uiState.userName} (${uiState.userRole})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    actions = {
                        TextButton(onClick = { viewModel.logout() }) {
                            Text("Logout")
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (uiState.isLoggedIn) {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Text("📍") },
                        label = { Text("Presensi") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            viewModel.loadRekanHariIni()
                        },
                        icon = { Text("👥") },
                        label = { Text("Rekan") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = {
                            selectedTab = 2
                            viewModel.loadRiwayatDanRekap()
                        },
                        icon = { Text("📋") },
                        label = { Text("Riwayat") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!uiState.isLoggedIn) {
                LoginScreen(
                    isLoading = uiState.isLoading,
                    onLogin = { u, p -> viewModel.login(u, p) }
                )
            } else {
                when (selectedTab) {
                    0 -> PresensiScreen(viewModel)
                    1 -> RekanScreen(viewModel)
                    2 -> RiwayatScreen(viewModel)
                }
            }
        }
    }
}