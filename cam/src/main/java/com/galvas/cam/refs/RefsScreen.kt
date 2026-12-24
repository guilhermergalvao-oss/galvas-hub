package com.galvas.cam.refs

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.galvas.cam.ui.*
import kotlinx.coroutines.launch
import java.io.File

/** O que fazer com uma referência. */
enum class Use { Pose, Swap, Dress, Post, Like }

@Composable
fun RefsScreen(onBack: () -> Unit, use: (Use, File, List<Uri>) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { Refs.load(ctx) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { list ->
        if (list.isNotEmpty()) scope.launch { val n = Refs.add(ctx, list); Toast.makeText(ctx, if (n == list.size) (if (n == 1) "Referência salva" else "$n referências salvas") else "${list.size - n} não puderam ser abertas", Toast.LENGTH_LONG).show() }
    }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val now = open
    if (now != null) { Detail(now, { open = null }, { scope.launch { Refs.delete(ctx, now); open = null } }) { u, mine -> use(u, now, mine) }; return }

    Box(Modifier.fillMaxSize().background(Cam.Bg)) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Referências", onBack)
            if (Refs.items.isEmpty()) Column(Modifier.fillMaxSize().padding(36.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Nenhuma referência ainda", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold); Spacer(Modifier.height(8.dp))
                Text("Salve aqui poses, montagens e looks que você curtiu. Depois dá para copiar a pose, entrar no lugar da pessoa ou vestir a roupa.", color = Cam.Muted, textAlign = TextAlign.Center, lineHeight = 21.sp)
            } else LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 110.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(Refs.items, key = { it.name }) { f ->
                    AsyncImage(f, "Referência", Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Cam.Panel).clickable(role = Role.Button) { open = f }, contentScale = ContentScale.Crop)
                }
            }
        }
        Pill("Adicionar referências", { pick.launch(image) }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp).height(56.dp), icon = CamIcons.Add, filled = true)
    }
}

@Composable
private fun Detail(f: File, close: () -> Unit, delete: () -> Unit, use: (Use, List<Uri>) -> Unit) {
    var next by remember { mutableStateOf(Use.Swap) }; var sure by remember { mutableStateOf(false) }
    val mine = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) use(next, listOf(it)) }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { if (it.isNotEmpty()) use(Use.Like, it) }
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var ready by remember { mutableStateOf<List<File>?>(null) }
    val me = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Remake.MAX)) { l ->
        if (l.isNotEmpty()) scope.launch { ready = Remake.files(ctx, f, l); if (ready == null) Toast.makeText(ctx, "Não consegui abrir uma das fotos.", Toast.LENGTH_LONG).show() }
    }
    val same = Refs.recipe(f); val need = same?.let { com.galvas.cam.post.Templates.byId(it.template).photos } ?: 0
    BackHandler(onBack = close)
    fun pick(u: Use) { next = u; mine.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Column(Modifier.fillMaxSize().background(Cam.Bg).navigationBarsPadding()) {
        TopBar("Referência", close) { RoundButton(CamIcons.Delete, "Apagar referência", { sure = true }, bg = Color.Transparent) }
        AsyncImage(f, "Referência aberta", Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentScale = ContentScale.Fit)
        Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (same != null) Action(CamIcons.Create, "Fazer igual com as minhas fotos", if (need == 1) "Escolha 1 foto sua" else "Escolha até $need fotos suas", true) { many.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Action(CamIcons.Pose, "Copiar a pose", "Ela aparece apagada na câmera e você imita", same == null) { use(Use.Pose, emptyList()) }
            Action(CamIcons.Turbo, "Refazer comigo (com IA)", "Uma foto nova sua nesse estilo") { me.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (same == null || same.scene) Action(CamIcons.Swap, "Colar meu recorte", "Montagem: a pessoa sai e a sua foto entra") { pick(Use.Swap) }
            if (same == null || same.scene || same.template == "cabide") Action(CamIcons.Shirt, "Vestir este look", "Escolha uma foto sua de corpo inteiro") { pick(Use.Dress) }
            Action(CamIcons.Create, "Usar em um post", "Entra como foto na montagem") { use(Use.Post, emptyList()) }
        }
    }
    ready?.let { files -> RemakeDialog({ ready = null }) { ready = null; Remake.open(ctx, files) } }
    if (sure) AlertDialog({ sure = false }, containerColor = Cam.Panel, title = { Text("Apagar esta referência?") }, text = { Text("Ela sai só do app. A foto da sua galeria continua lá.", color = Cam.Muted) },
        confirmButton = { TextButton({ sure = false; delete() }) { Text("Apagar", color = Cam.Red) } }, dismissButton = { TextButton({ sure = false }) { Text("Cancelar", color = Cam.Text) } })
}

@Composable
fun RemakeDialog(close: () -> Unit, open: () -> Unit) = AlertDialog(close, containerColor = Cam.Panel, title = { Text("Pedido pronto") },
    text = { Text("1. Toque em Abrir na IA e escolha o app, como o Gemini ou o ChatGPT.\n\n2. Se o texto não aparecer, segure no campo de escrever e toque em Colar.\n\n3. Envie. Quando a foto ficar pronta, salve e use em Criar post.\n\nSuas fotos e a referência vão para o app que você escolher. Use só fotos suas.", color = Cam.Muted, lineHeight = 21.sp) },
    confirmButton = { TextButton(open) { Text("Abrir na IA", color = Cam.Red) } }, dismissButton = { TextButton(close) { Text("Cancelar", color = Cam.Text) } })

@Composable
private fun Action(icon: ImageVector, title: String, text: String, main: Boolean = false, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (main) Cam.Red else Cam.Panel).clickable(role = Role.Button, onClick = click).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(14.dp))
        Column { Text(title, fontWeight = FontWeight.ExtraBold, color = Color.White); Text(text, fontSize = 13.sp, color = if (main) Color.White.copy(alpha = 0.88f) else Cam.Muted) }
    }
}
