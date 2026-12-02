package dev.metzook.teleprompter

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.metzook.teleprompter.ui.importing.ScriptImports

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TeleprompterApp()
        }
        // A share (text or a file) becomes a new script; the app opens it once
        // imported. Only on a fresh start: a recreated activity already took it.
        if (savedInstanceState == null) ScriptImports.get(this).receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ScriptImports.get(this).receive(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (KeyCommandBus.active) {
            val slot = KeyCommandBus.slotForKeyCode(keyCode)
            if (slot != null) {
                KeyCommandBus.emit(slot)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
