package com.galvas.hub.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.galvas.hub.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * "Ligar notebook" pelo celular (Wake-on-LAN): manda um "pacote mágico" na rede Wi-Fi de casa.
 * Funciona se o notebook estiver em suspensão/hibernação (ou desligado, se a placa de rede e a BIOS
 * permitirem) e na MESMA rede do celular. O ajudante do Windows avisa o MAC do notebook sozinho.
 */
object WakePc {
    fun macs(ctx: Context) = Store(ctx).getString("pcMacs", "").split(',').filter { it.isNotBlank() }
    fun name(ctx: Context) = Store(ctx).getString("pcName", "").ifBlank { "notebook" }

    suspend fun wake(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        val list = macs(ctx)
        if (list.isEmpty()) return@withContext false
        val targets = buildList {
            add(InetAddress.getByName("255.255.255.255"))
            DesktopLink.localIp(ctx)?.let { ip -> // broadcast da sub-rede (ex.: 192.168.0.255)
                runCatching { add(InetAddress.getByName(ip.substringBeforeLast('.') + ".255")) }
            }
            Store(ctx).getString("pcIp", "").takeIf { it.isNotBlank() && !it.startsWith("127.") }?.let { runCatching { add(InetAddress.getByName(it)) } }
        }
        runCatching {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                list.forEach { mac ->
                    val m = mac.split(':').map { it.toInt(16).toByte() }
                    val pkt = ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { m[it % 6] }
                    repeat(3) { targets.forEach { t -> listOf(9, 7).forEach { port -> sock.send(DatagramPacket(pkt, pkt.size, t, port)) } } }
                }
            }
            true
        }.getOrDefault(false)
    }

    /** Copia a imagem escolhida como papel de parede da página do notebook (reduzida para até 2560 px). */
    suspend fun setWallpaper(ctx: Context, uri: Uri?): Boolean = withContext(Dispatchers.IO) {
        val f = File(ctx.filesDir, "desktop_wall.jpg")
        if (uri == null) { f.delete(); return@withContext true }
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (maxOf(opts.outWidth, opts.outHeight) / sample > 2560) sample *= 2
            val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching false
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            Store(ctx).putLong("wallV", System.currentTimeMillis())
            true
        }.getOrDefault(false)
    }

    fun hasWallpaper(ctx: Context) = File(ctx.filesDir, "desktop_wall.jpg").exists()
}
