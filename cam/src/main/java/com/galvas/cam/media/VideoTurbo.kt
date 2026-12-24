package com.galvas.cam.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.galvas.cam.core.Recipe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Turbo para vídeo: a mesma receita das fotos, rodando na placa de vídeo do celular, quadro por quadro. Sem IA. */
@OptIn(UnstableApi::class)
object VideoTurbo {
    /** A receita sai de um quadro do meio, e vale para o vídeo todo (assim a cor não fica piscando). */
    private fun recipe(ctx: Context, uri: Uri): Recipe? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val f = r.getFrameAtTime(ms * 500, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@runCatching null
            Photos.recipe(if (f.config == Bitmap.Config.ARGB_8888) f else f.copy(Bitmap.Config.ARGB_8888, false))
        } finally { r.release() }
    }.getOrNull()

    /** Devolve o endereço do vídeo novo, ou null se o celular não conseguir processar. O original nunca é mexido. */
    suspend fun run(ctx: Context, uri: Uri, strength: Float = 1f, onProgress: (Float) -> Unit): Uri? {
        val recipe = withContext(Dispatchers.IO) { recipe(ctx, uri) } ?: return null
        val tmp = File(ctx.cacheDir, "turbo_${System.nanoTime()}.mp4")
        try {
            val ok = withContext(Dispatchers.Main) {
                val done = CompletableDeferred<Boolean>()
                val t = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(true) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { done.complete(false) }
                }).build()
                val effects = Effects(emptyList<AudioProcessor>(), listOf<Effect>(TurboEffect(recipe, strength)))
                t.start(EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(effects).build(), tmp.path)
                val p = ProgressHolder()
                try {
                    while (!done.isCompleted) {
                        if (t.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(p.progress / 100f)
                        delay(250)
                    }
                    done.await()
                } finally { if (!done.isCompleted) t.cancel() }
            }
            if (!ok) return null
            return withContext(Dispatchers.IO) { Library.saveFile(ctx, tmp, "VID_TURBO_${Library.stamp()}", true) }
        } finally { tmp.delete() }
    }
}

@OptIn(UnstableApi::class)
private class TurboEffect(private val r: Recipe, private val k: Float) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = TurboShader(r, k, useHdr)
}

@OptIn(UnstableApi::class)
private class TurboShader(r: Recipe, k: Float, hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
    private val program: GlProgram = try { GlProgram(VERTEX, FRAGMENT) } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
    private var w = 1; private var h = 1

    init {
        program.setBufferAttribute("aPos", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        program.setFloatUniform("uK", k)
        program.setFloatUniform("uNoise", r.noise)
        program.setFloatsUniform("uTone", floatArrayOf(r.black * k, 1f - (1f - r.white) * k, 1f + (r.gamma - 1f) * k))
        program.setFloatsUniform("uGain", floatArrayOf(1f + (r.gainR - 1f) * k, 1f + (r.gainG - 1f) * k, 1f + (r.gainB - 1f) * k))
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size { w = inputWidth; h = inputHeight; return Size(w, h) }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTex", inputTexId, 0)
            program.setFloatsUniform("uPx", floatArrayOf(1f / w, 1f / h))
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
    }

    override fun release() {
        super.release()
        try { program.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
    }

    private companion object {
        const val VERTEX = """
attribute vec4 aPos;
varying vec2 vUv;
void main() { gl_Position = aPos; vUv = aPos.xy * 0.5 + 0.5; }
"""
        // mesmos passos do Enhance.strip: limpar, nitidez, sombra, contraste, cor
        const val FRAGMENT = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uPx;
uniform float uK;
uniform float uNoise;
uniform vec3 uTone;
uniform vec3 uGain;
varying vec2 vUv;
const vec3 Y = vec3(0.299, 0.587, 0.114);
vec3 acc; float n; float near; float l0; float thr;
void tap(vec2 d, float isNear) {
  vec3 q = texture2D(uTex, vUv + d * uPx).rgb;
  float l = dot(q, Y);
  near += l * isNear;
  float a = abs(l - l0);
  float wt = (1.0 - a / thr * 0.6) * step(a, thr);
  acc += q * wt; n += wt;
}
void main() {
  vec3 c0 = texture2D(uTex, vUv).rgb;
  l0 = dot(c0, Y);
  thr = uNoise * (1.2 + 1.8 * uK);
  acc = c0; n = 1.0; near = 0.0;
  tap(vec2(-1.0,-1.0),1.0); tap(vec2(0.0,-1.0),1.0); tap(vec2(1.0,-1.0),1.0);
  tap(vec2(-1.0,0.0),1.0); tap(vec2(1.0,0.0),1.0);
  tap(vec2(-1.0,1.0),1.0); tap(vec2(0.0,1.0),1.0); tap(vec2(1.0,1.0),1.0);
  float m = near / 8.0;
  l0 = abs(m - l0) < thr ? (l0 + 2.0 * m) / 3.0 : l0;
  tap(vec2(-2.5,0.0),0.0); tap(vec2(2.5,0.0),0.0); tap(vec2(0.0,-2.5),0.0); tap(vec2(0.0,2.5),0.0);
  vec3 sm = acc / n;
  float sl = dot(sm, Y);
  l0 = dot(c0, Y);
  float clean = clamp(uK * uNoise / 0.012, 0.0, 1.0);
  float l = mix(l0, sl, clean * 0.95);
  vec3 col = mix(c0 - l0, sm - sl, clean);
  float d = l0 - near / 8.0;
  d = sign(d) * max(abs(d) - uNoise * 0.9, 0.0);
  float sh = clamp(d * 1.0 * uK * (1.0 - min(0.75, uNoise * 14.0)), -0.06, 0.06);
  float s = clamp((0.45 - l) / 0.45, 0.0, 1.0);
  float lift = 1.0 + uK * 0.32 * s * s * min(1.0, l * 12.0);
  float x = clamp(((l + sh) * lift - uTone.x) / (uTone.y - uTone.x), 0.0, 1.0);
  x = pow(x, uTone.z);
  x = mix(x, x * x * (3.0 - 2.0 * x), 0.22 * uK);
  float gain = clamp(x / max(l, 0.02), 0.4, 2.4);
  vec3 cc = l + col;
  float hi = max(cc.r, max(cc.g, cc.b)); float lo = min(cc.r, min(cc.g, cc.b));
  float sat = hi > 0.02 ? (hi - lo) / hi : 0.0;
  float skin = step(cc.g, cc.r) * step(cc.b, cc.g) * step(0.15, sat) * step(sat, 0.62);
  float vib = 1.0 + uK * mix(0.24, 0.05, skin) * (1.0 - clamp(sat, 0.0, 1.0));
  gl_FragColor = vec4(clamp((x + col * (0.35 + 0.65 * gain) * vib) * uGain, 0.0, 1.0), 1.0);
}
"""
    }
}
