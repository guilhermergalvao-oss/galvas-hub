package com.galvas.hub

import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.galvas.hub.data.HomeLayout
import com.galvas.hub.data.Store
import com.galvas.hub.system.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33, 34], application = Application::class)
class LogicTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun ordemDaTelaInicial() {
        assertEquals(HomeLayout(), HomeLayout.parse("", ""))
        val h = HomeLayout.parse("musica,sumiu,clima,musica", "tela,sumiu")
        assertEquals(listOf("musica", "clima"), h.order.take(2)); assertEquals(HomeLayout.DEFAULT.toSet(), h.order.toSet())
        assertEquals(HomeLayout.DEFAULT.size, h.order.size); assertFalse("tela" in h.visible)
        assertEquals("clima", h.move(1, 0).order.first()); assertEquals(h, h.move(0, -1)); assertEquals(h, h.toggle("clima").toggle("clima"))
    }

    @Test fun avisosDoSpotify() {
        Music.now.value = null; Music.start(ctx)
        val m = Intent("com.spotify.music.metadatachanged").putExtra("id", "spotify:track:abc").putExtra("track", "Canção").putExtra("artist", "Fulano").putExtra("length", 200_000)
        val p = Music.merge(null, m, 1000)!!
        assertEquals("Canção", p.title); assertEquals(200_000, p.durationMs); assertTrue(p.playing)
        assertEquals(200_000, Music.merge(null, Intent(m).putExtra("length", 200), 0)!!.durationMs) // versões que mandam em segundos
        val pause = Music.merge(p, Intent("com.spotify.music.playbackstatechanged").putExtra("playing", false).putExtra("playbackPosition", 30_000), 5000)!!
        assertEquals("Canção", pause.title); assertFalse(pause.playing); assertEquals(30_000, pause.positionNow(99_000)); assertEquals(200_000, pause.durationMs)
        assertEquals(200_000, p.positionNow(10_000_000)) // não passa do fim
        assertNull(Music.merge(null, Intent("com.spotify.music.playbackstatechanged").putExtra("playing", true), 0))
        val other = Music.merge(pause, Intent(m).putExtra("track", "Outra").putExtra("artist", "Beltrano"), 6000)!!
        assertEquals(0, other.positionNow(6000)); assertTrue(other.playing)
    }

    @Test fun reconheceBancos() {
        for ((p, l) in listOf("com.nu.production" to "Nubank", "com.itau" to "Itaú", "br.com.bb.android" to "Banco do Brasil", "br.com.gabba.Caixa" to "CAIXA", "br.com.intermedium" to "Inter", "x.y" to "Mercado Pago"))
            assertTrue(l, Turbo.isBank(p, l))
        for ((p, l) in listOf("com.whatsapp" to "WhatsApp", "com.instagram.android" to "Instagram", "com.spotify.music" to "Spotify", "com.galvas.hub" to "Galvas Hub", "com.android.chrome" to "Chrome"))
            assertFalse(l, Turbo.isBank(p, l))
    }

    /** O manifesto nunca pode voltar a ter as duas coisas que travam o banco. */
    @Test fun semPermissoesQueTravamOBanco() {
        val i = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_PERMISSIONS)
        val needs = i.services.orEmpty().mapNotNull { it.permission } + i.requestedPermissions.orEmpty()
        assertTrue("$needs", needs.none { it.contains("ACCESSIBILITY") || it.contains("NOTIFICATION_LISTENER") || it.contains("SMS") })
    }

    @Test fun barraSomeNoBancoEVolumeTroca() {
        ShadowSettings.setCanDrawOverlays(true)
        val s = Store(ctx); s.putBool("turboOn", true); AppVolume.save(s, mapOf("com.whatsapp" to 20, "com.spotify.music" to 80))
        val pm = shadowOf(ctx.packageManager)
        for (p in listOf("com.whatsapp", "com.spotify.music", "com.nu.production")) {
            val c = android.content.ComponentName(p, "$p.Main"); pm.addActivityIfNotPresent(c)
            pm.addIntentFilterForActivity(c, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        val us = shadowOf(ctx.getSystemService(UsageStatsManager::class.java))
        val am = ctx.getSystemService(android.media.AudioManager::class.java); val max = am.getStreamMaxVolume(3)
        val svc = Robolectric.buildService(HubService::class.java).create().startCommand(0, 1); idle()
        val wm = shadowOf(ctx.getSystemService(WindowManager::class.java))
        fun open(pkg: String) {
            us.addEvent(pkg, System.currentTimeMillis(), UsageEvents.Event.MOVE_TO_FOREGROUND)
            repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300)); Thread.sleep(40) }
        }
        fun edge() = HubService::class.java.getDeclaredField("edge").run { isAccessible = true; (get(svc.get()) as EdgeBar?)?.isShowing }
        assertTrue(Turbo.running.value); assertEquals(true, edge())
        open("com.whatsapp"); assertEquals(Math.round(20 * max / 100f), am.getStreamVolume(3)); assertEquals(true, edge())
        open("com.nu.production"); assertEquals("a barra tem que sumir no banco", false, edge())
        open("com.spotify.music"); assertEquals(true, edge()); assertEquals(Math.round(80 * max / 100f), am.getStreamVolume(3))
        svc.destroy(); idle(); assertFalse(Turbo.running.value)
    }
}
