package com.galvas.hub

import android.app.Activity
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.galvas.hub.system.HubService

/** Janela invisível: mostra o aviso do Android "capturar a tela?" e entrega a resposta para o serviço. */
class ShotActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            HubService.shot(this, r.resultCode, data, intent.getBooleanExtra("analyze", false), intent.getStringExtra("question"))
        } else HubService.hideForShot(false)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // já perguntou (a tela só girou)
        HubService.hideForShot(true) // a barra não aparece no print
        val m = getSystemService(MediaProjectionManager::class.java)
        ask.launch(
            if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else m.createScreenCaptureIntent(),
        )
    }
}
