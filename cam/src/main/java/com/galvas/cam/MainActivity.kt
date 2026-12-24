package com.galvas.cam

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.galvas.cam.camera.CameraScreen
import com.galvas.cam.gallery.Filter
import com.galvas.cam.gallery.GalleryScreen
import com.galvas.cam.gallery.ViewerScreen
import com.galvas.cam.media.Library
import com.galvas.cam.post.PostScreen
import com.galvas.cam.post.Studio
import com.galvas.cam.refs.Refs
import com.galvas.cam.refs.RefsScreen
import com.galvas.cam.refs.Use
import com.galvas.cam.ui.Cam
import com.galvas.cam.ui.CamTheme
import com.galvas.cam.ui.Pill
import kotlinx.coroutines.flow.MutableSharedFlow

class CamApp : Application(), ImageLoaderFactory {
    override fun newImageLoader() = ImageLoader.Builder(this).components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build()
}

class MainActivity : ComponentActivity() {
    private val volume = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var onCamera = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(0), androidx.activity.SystemBarStyle.dark(0))
        setContent { CamTheme { Root(volume) { onCamera = it } } }
    }

    // botão de volume também tira a foto
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (onCamera && (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)) { if (e.repeatCount == 0) volume.tryEmit(Unit); return true }
        return super.onKeyDown(code, e)
    }
    override fun onKeyUp(code: Int, e: KeyEvent) =
        if (onCamera && (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)) true else super.onKeyUp(code, e)
}

private sealed interface Screen {
    data object Camera : Screen
    data object Gallery : Screen
    data class Viewer(val uri: Uri, val filter: Filter) : Screen
    data class Post(val uris: List<Uri>) : Screen
    data object Refs : Screen
}

@Composable
private fun Root(volume: MutableSharedFlow<Unit>, onCamera: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val studio: Studio = viewModel()
    val stack = remember { mutableStateListOf<Screen>(Screen.Camera) }
    fun has() = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(has()) }
    val here = stack.last()
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    LaunchedEffect(Unit) { Library.refresh(ctx) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = has() }
    SideEffect { onCamera(here == Screen.Camera && allowed) }
    BackHandler(stack.size > 1, back)

    Crossfade(here, Modifier.fillMaxSize().background(Cam.Bg), label = "tela") { s ->
        when (s) {
            Screen.Camera -> if (allowed) CameraScreen(volume, { stack.add(Screen.Gallery) }, { stack.add(Screen.Post(emptyList())) }, { stack.add(Screen.Refs) }) { f, u -> val same = Refs.recipe(f)?.takeIf { !it.scene }; if (same != null) studio.like(ctx, same.template, same.accent, listOf(u)) else studio.swapInto(ctx, Uri.fromFile(f), u); stack.add(Screen.Post(emptyList())) } else Permission({ allowed = has() }) { stack.add(Screen.Post(emptyList())) }
            Screen.Gallery -> GalleryScreen(back, { m, f -> stack.add(Screen.Viewer(m.uri, f)) }) { stack.add(Screen.Post(it)) }
            is Screen.Viewer -> ViewerScreen(s.uri, s.filter, back) { stack.add(Screen.Post(it)) }
            is Screen.Post -> PostScreen(studio, s.uris, back) { stack.add(Screen.Refs) }
            Screen.Refs -> RefsScreen(back) { use, f, mine ->
                val ref = Uri.fromFile(f)
                when (use) {
                    Use.Pose -> { Refs.ghost = f; Refs.taken = null; stack.clear(); stack.add(Screen.Camera) }
                    Use.Swap, Use.Dress, Use.Like -> {
                        val same = Refs.recipe(f)
                        if (use == Use.Swap) studio.swapInto(ctx, ref, mine[0]) else if (use == Use.Dress) studio.dress(ctx, ref, mine[0]) else if (same != null) studio.like(ctx, same.template, same.accent, mine)
                        stack.removeAll { it is Screen.Post }; stack.add(Screen.Post(emptyList())) }
                    Use.Post -> { stack.removeAll { it is Screen.Post }; stack.add(Screen.Post(listOf(ref))) }
                }
            }
        }
    }
}

@Composable
private fun Permission(done: () -> Unit, create: () -> Unit) {
    val ctx = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { denied = it[Manifest.permission.CAMERA] != true; done() }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), Arrangement.Bottom) {
        Text("Foto boa, mesmo com câmera simples", fontSize = 36.sp, lineHeight = 39.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(14.dp))
        Text(
            if (denied) "Sem a permissão da câmera não dá para fotografar. Toque abaixo, entre em Permissões e libere Câmera e Microfone."
            else "O app mostra como enquadrar, melhora a imagem e monta o post. Para começar, libere a câmera e o microfone (o microfone é só para os vídeos).",
            color = Cam.Muted, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(28.dp))
        Pill(
            if (denied) "Abrir configurações" else "Liberar câmera",
            { if (denied) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) else ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
            Modifier.fillMaxWidth().height(56.dp), filled = true,
        )
        Spacer(Modifier.height(10.dp))
        Pill("Só criar um post", create, Modifier.fillMaxWidth().height(56.dp))
    }
}
