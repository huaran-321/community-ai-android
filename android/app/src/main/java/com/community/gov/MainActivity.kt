package com.community.gov

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.community.gov.app.AppContainer
import com.community.gov.navigation.AppNavHost
import com.community.gov.ui.theme.CommunityTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(this)
        enableEdgeToEdge()
        setContent {
            CommunityTheme {
                AppNavHost()
            }
        }
    }
}
