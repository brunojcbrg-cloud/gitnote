package io.github.wiiznokes.gitnote.avisospx

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wiiznokes.gitnote.ui.theme.GitNoteTheme

/**
 * Tela do alarme, mostrada por cima do bloqueio. So tem o aviso e dois botoes:
 * nenhuma nota aparece aqui, entao a trava do Life SO continua valendo.
 */
class AlarmeSpxActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        tratar(intent)
        val texto = intent.getStringExtra(EXTRA_TEXTO).orEmpty()
        setContent {
            GitNoteTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Chegou algo do SPX", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Text(texto, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(40.dp))
                        Button(onClick = ::abrirSpx, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Abrir SPX") }
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { AvisosSpx.silenciar(this@AlarmeSpxActivity); finish() },
                            modifier = Modifier.fillMaxWidth().height(64.dp),
                        ) { Text("Silenciar") }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tratar(intent)
    }

    private fun tratar(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_ABRIR_SPX, false)) abrirSpx()
    }

    private fun abrirSpx() {
        AvisosSpx.silenciar(this)
        val abrir = {
            packageManager.getLaunchIntentForPackage(PACOTE_SPX)?.let(::startActivity)
            finish()
        }
        val trava = getSystemService(KeyguardManager::class.java)
        if (!trava.isKeyguardLocked) return abrir()
        trava.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = abrir()
        })
    }
}
