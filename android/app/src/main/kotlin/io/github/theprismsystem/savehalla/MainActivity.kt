package io.github.theprismsystem.savehalla

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import io.github.theprismsystem.savehalla.service.SyncStatusService

@DeviceOnly
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncStatusService.startIfWanted(this)
        setContent {
            Surface(modifier = Modifier.fillMaxSize()) {}
        }
    }
}
