package com.galvas.cam.post

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.cam.media.Library
import com.galvas.cam.ui.*

@Composable
fun PostScreen(studio: Studio, initial: List<Uri>, onBack: () -> Unit, openRefs: () -> Unit = {}) {
    studio.failure?.let { m -> val c = LocalContext.current; LaunchedEffect(m) { Toast.makeText(c, m, Toast.LENGTH_LONG).show(); studio.failure = null } }
    val ctx = LocalContext.current
    val renderer = remember { Renderer(ctx.applicationContext) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Studio.MAX)) { if (it.isNotEmpty()) studio.start(ctx, it) }
    LaunchedEffect(initial) { if (initial.isNotEmpty()) studio.start(ctx, initial) }
    val open = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    when {
        studio.loading -> Box(Modifier.fillMaxSize().background(Cam.Bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Cam.Sun); Spacer(Modifier.height(16.dp)); Text("Montando seu post")
            }
        }
        studio.page == null -> Welcome(renderer, onBack, open, openRefs)
        else -> Editor(studio, renderer, onBack, open)
    }
}

@Composable
private fun Welcome(renderer: Renderer, onBack: () -> Unit, open: () -> Unit, openRefs: () -> Unit) {
    val recent = Library.items.filter { !it.video && !it.isPost }.take(4)
    Column(Modifier.fillMaxSize().background(Cam.Bg).navigationBarsPadding()) {
        TopBar("Criar post", onBack)
        Spacer(Modifier.weight(0.5f))
        // amostra dos modelos, sem foto, só para mostrar a ideia
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
            listOf("papel" to 0xFFB51222.toInt(), "estrela" to 0xFF1D4E9E.toInt(), "reveladas" to 0xFF2F6B4A.toInt()).forEach { (t, c) ->
                PagePreview(renderer, Page(0, t, emptyList(), c, 5), emptyMap(), Format.Feed, Modifier.weight(1f).aspectRatio(3f / 4f).clip(RoundedCornerShape(10.dp)))
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp)) {
            Text("Escolha as fotos, eu monto o resto", fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(10.dp))
            Text("O app acha a cor que combina com elas e cria um carrossel pronto. Depois você muda o que quiser. Com 4 fotos ou mais fica melhor.", color = Cam.Muted, lineHeight = 21.sp)
        }
        Spacer(Modifier.weight(1f))
        Pill(if (recent.isEmpty()) "Escolher fotos do celular" else "Escolher fotos", open, Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(56.dp), icon = CamIcons.Gallery, filled = true)
        Pill("Minhas referências", openRefs, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).height(56.dp), icon = CamIcons.Pose)
    }
}

@Composable
fun PagePreview(r: Renderer, page: Page, shots: Map<Long, Shot>, f: Format, modifier: Modifier, selected: String? = null, version: Int = 0) {
    Canvas(modifier) {
        version // lido de propósito: redesenha quando um recorte fica pronto
        drawIntoCanvas { r.draw(it.nativeCanvas, page, shots, size.width, f.units, selected) }
    }
}

fun share(ctx: Context, uris: List<Uri>, type: String) {
    val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    i.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Postar em"))
}
