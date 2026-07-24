package com.javboss.tv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.javboss.tv.navigation.JavBossNavGraph
import com.javboss.tv.ui.player.PlayerRemoteControls
import com.javboss.tv.ui.theme.JavBossTheme

class MainActivity : ComponentActivity() {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (PlayerRemoteControls.handler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as JavBossApp
        setContent {
            JavBossTheme {
                JavBossNavGraph(startWithSession = app.container.session.hasSession)
            }
        }
    }
}
