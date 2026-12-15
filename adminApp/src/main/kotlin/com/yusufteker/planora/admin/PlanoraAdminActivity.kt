package com.yusufteker.planora.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.yusufteker.planora.admin.ui.AdminMainScreen
import com.yusufteker.planora.admin.ui.AdminViewModel
import com.yusufteker.planora.admin.ui.PlanoraAdminTheme

/**
 * Planora Admin Uygulaması Başlangıç Aktivitesi.
 */
class PlanoraAdminActivity : ComponentActivity() {

    private val viewModel: AdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewModel.initSession(getSharedPreferences("planora_admin_prefs", MODE_PRIVATE))
        setContent {
            PlanoraAdminTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AdminMainScreen(viewModel = viewModel)
                }
            }
        }
    }
}
