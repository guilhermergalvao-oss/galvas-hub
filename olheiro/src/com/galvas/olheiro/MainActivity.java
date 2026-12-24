package com.galvas.olheiro;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;

public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final int REQ_PERM = 1, REQ_FILE = 2;
    WebView web;
    File media;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pending;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        media = new File(getFilesDir(), "media");
        media.mkdirs();
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Nativo");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        setContentView(web);
        if (hasCam()) load();
        else requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, REQ_PERM);
    }

    boolean loaded;
    void load() { if (!loaded) { loaded = true; web.loadUrl("https://" + HOST + "/index.html"); } }
    boolean hasCam() { return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }
    boolean hasMic() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != REQ_PERM) return;
        load();
        if (pending != null) { PermissionRequest q = pending; pending = null; answer(q); }
    }

    void answer(PermissionRequest q) {
        List<String> ok = new ArrayList<String>();
        for (String r : q.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && hasCam()) ok.add(r);
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && hasMic()) ok.add(r);
        }
        if (ok.isEmpty()) q.deny(); else q.grant(ok.toArray(new String[0]));
    }

    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.voltar?window.voltar():false", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"true".equals(v)) moveTaskToBack(true); }
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req != REQ_FILE || fileCb == null) return;
        Uri[] out = null;
        if (res == RESULT_OK && d != null) {
            ClipData c = d.getClipData();
            if (c != null) {
                out = new Uri[c.getItemCount()];
                for (int i = 0; i < out.length; i++) out[i] = c.getItemAt(i).getUri();
            } else if (d.getData() != null) out = new Uri[]{d.getData()};
        }
        fileCb.onReceiveValue(out);
        fileCb = null;
    }

    static String mime(String n) {
        n = n.toLowerCase();
        if (n.endsWith(".html")) return "text/html";
        if (n.endsWith(".js")) return "text/javascript";
        if (n.endsWith(".css")) return "text/css";
        if (n.endsWith(".wasm")) return "application/wasm";
        if (n.endsWith(".woff2")) return "font/woff2";
        if (n.endsWith(".jpg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".webm")) return "video/webm";
        return "application/octet-stream";
    }

    class Chrome extends WebChromeClient {
        @Override public void onPermissionRequest(final PermissionRequest q) {
            runOnUiThread(new Runnable() { @Override public void run() {
                if (!HOST.equals(q.getOrigin().getHost())) { q.deny(); return; }
                boolean needMic = false, needCam = false;
                for (String r : q.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) needMic = true;
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) needCam = true;
                }
                if ((needCam && !hasCam()) || (needMic && !hasMic())) {
                    pending = q;
                    requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, REQ_PERM);
                } else answer(q);
            }});
        }
        @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCb != null) fileCb.onReceiveValue(null);
            fileCb = cb;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
            try { startActivityForResult(i, REQ_FILE); }
            catch (Exception e) { fileCb = null; return false; }
            return true;
        }
    }

    /** Tudo sai de dentro do APK ou da galeria do app; qualquer outro endereco recebe 404. */
    class Client extends WebViewClient {
        WebResourceResponse none() {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }
        @Override public boolean shouldOverrideUrlLoading(WebView w, String url) { return true; }
        @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest q) {
            Uri u = q.getUrl();
            String sch = u.getScheme();
            if ("blob".equals(sch) || "data".equals(sch)) return null;
            if (!HOST.equals(u.getHost())) return none();
            String path = u.getPath();
            if (path == null || path.contains("..")) return none();
            try {
                if (path.startsWith("/media/")) return serve(path.substring(7), q.getRequestHeaders());
                Map<String, String> h = new HashMap<String, String>();
                h.put("Cache-Control", "no-cache");
                String m = mime(path);
                return new WebResourceResponse(m, m.startsWith("text/") ? "utf-8" : null, 200, "OK", h,
                    getAssets().open("www" + path));
            } catch (IOException e) { return none(); }
        }
        WebResourceResponse serve(String name, Map<String, String> req) throws IOException {
            if (!name.matches("[A-Za-z0-9_.-]+")) return none();
            File f = new File(media, name);
            if (!f.isFile()) return none();
            long len = f.length(), a = 0, z = len - 1;
            String range = null;
            for (Map.Entry<String, String> e : req.entrySet())
                if ("range".equalsIgnoreCase(e.getKey())) range = e.getValue();
            Map<String, String> h = new HashMap<String, String>();
            h.put("Accept-Ranges", "bytes");
            boolean part = false;
            if (range != null && range.startsWith("bytes=")) {
                try {
                    String[] p = range.substring(6).split(",")[0].trim().split("-", 2);
                    if (p[0].isEmpty()) a = Math.max(0, len - Long.parseLong(p[1]));
                    else { a = Long.parseLong(p[0]); if (p.length > 1 && !p[1].isEmpty()) z = Math.min(z, Long.parseLong(p[1])); }
                    part = a <= z;
                } catch (NumberFormatException e) { a = 0; z = len - 1; }
                if (!part) { a = 0; z = len - 1; }
            }
            FileInputStream in = new FileInputStream(f);
            if (a > 0) in.getChannel().position(a);
            h.put("Content-Length", String.valueOf(z - a + 1));
            if (part) h.put("Content-Range", "bytes " + a + "-" + z + "/" + len);
            return new WebResourceResponse(mime(name), null, part ? 206 : 200, part ? "Partial Content" : "OK", h,
                new Limited(in, z - a + 1));
        }
    }

    static class Limited extends FilterInputStream {
        long left;
        Limited(InputStream i, long n) { super(i); left = n; }
        @Override public int read() throws IOException {
            if (left <= 0) return -1;
            int r = super.read(); if (r >= 0) left--; return r;
        }
        @Override public int read(byte[] b, int o, int n) throws IOException {
            if (left <= 0) return -1;
            int r = super.read(b, o, (int) Math.min(n, left)); if (r > 0) left -= r; return r;
        }
        @Override public int available() throws IOException { return (int) Math.min(super.available(), left); }
    }

    static void copy(InputStream i, OutputStream o) throws IOException {
        byte[] b = new byte[65536]; int n;
        while ((n = i.read(b)) > 0) o.write(b, 0, n);
    }

    class Bridge {
        File f(String n) {
            if (n == null || !n.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9]+")) throw new IllegalArgumentException("nome");
            return new File(media, n);
        }
        @JavascriptInterface public boolean gravar(String n, String b64, boolean inicio) {
            try {
                FileOutputStream o = new FileOutputStream(f(n), !inicio);
                try { o.write(Base64.decode(b64, Base64.NO_WRAP)); } finally { o.close(); }
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public boolean apagar(String n) { return f(n).delete(); }
        @JavascriptInterface public String lerIndice() {
            try {
                File x = new File(getFilesDir(), "indice.json");
                if (!x.isFile()) return "[]";
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                FileInputStream i = new FileInputStream(x);
                try { copy(i, o); } finally { i.close(); }
                return o.toString("UTF-8");
            } catch (Exception e) { return "[]"; }
        }
        @JavascriptInterface public synchronized boolean gravarIndice(String j) {
            try {
                File t = new File(getFilesDir(), "indice.tmp");
                FileOutputStream o = new FileOutputStream(t);
                try { o.write(j.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
                return t.renameTo(new File(getFilesDir(), "indice.json"));
            } catch (Exception e) { return false; }
        }
        /** Reempacota o video num MP4 comum (sem recomprimir), que o Instagram aceita. */
        @JavascriptInterface public String finalizarVideo(String n, int giro) {
            File in = f(n);
            String base = n.substring(0, n.lastIndexOf('.'));
            File tmp = new File(getCacheDir(), base + ".tmp");
            MediaExtractor ex = new MediaExtractor();
            MediaMuxer mx = null;
            try {
                ex.setDataSource(in.getAbsolutePath());
                mx = new MediaMuxer(tmp.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                int[] map = new int[ex.getTrackCount()];
                int max = 4 << 20;
                boolean video = false;
                for (int i = 0; i < map.length; i++) {
                    MediaFormat m = ex.getTrackFormat(i);
                    String mm = m.getString(MediaFormat.KEY_MIME);
                    map[i] = -1;
                    if (!mm.startsWith("video/") && !mm.startsWith("audio/")) continue;
                    if (mm.startsWith("video/")) video = true;
                    if (m.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) max = Math.max(max, m.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                    map[i] = mx.addTrack(m);
                    ex.selectTrack(i);
                }
                if (!video) throw new IOException("sem video");
                mx.setOrientationHint(((giro % 360) + 360) % 360);
                mx.start();
                ByteBuffer buf = ByteBuffer.allocateDirect(max);
                MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
                while (true) {
                    int sz = ex.readSampleData(buf, 0);
                    if (sz < 0) break;
                    int t = ex.getSampleTrackIndex();
                    int fl = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    bi.set(0, sz, Math.max(0, ex.getSampleTime()), fl);
                    if (map[t] >= 0) mx.writeSampleData(map[t], buf, bi);
                    ex.advance();
                }
                mx.stop(); mx.release(); mx = null;
                File out = new File(media, base + ".mp4");
                FileInputStream i = new FileInputStream(tmp);
                FileOutputStream o = new FileOutputStream(new File(media, base + ".parte"));
                try { copy(i, o); } finally { i.close(); o.close(); }
                if (!new File(media, base + ".parte").renameTo(out)) return n;
                if (!in.equals(out)) in.delete();
                return out.getName();
            } catch (Exception e) {
                return n;
            } finally {
                ex.release();
                if (mx != null) try { mx.release(); } catch (Exception e) { /* nada */ }
                tmp.delete();
            }
        }
        /** Copia para a galeria do celular, na pasta Olheiro. */
        @JavascriptInterface public boolean salvarNoCelular(String n) {
            Uri u = null;
            try {
                File x = f(n);
                String m = mime(n);
                boolean vid = m.startsWith("video/");
                ContentValues v = new ContentValues();
                v.put("_display_name", "olheiro_" + n);
                v.put("mime_type", m);
                v.put("relative_path", (vid ? "Movies" : "Pictures") + "/Olheiro");
                v.put("is_pending", 1);
                u = getContentResolver().insert(vid ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                OutputStream o = getContentResolver().openOutputStream(u);
                FileInputStream i = new FileInputStream(x);
                try { copy(i, o); } finally { i.close(); o.close(); }
                ContentValues d = new ContentValues();
                d.put("is_pending", 0);
                getContentResolver().update(u, d, null, null);
                return true;
            } catch (Exception e) {
                if (u != null) try { getContentResolver().delete(u, null, null); } catch (Exception e2) { /* nada */ }
                return false;
            }
        }
        /** Abre o menu de compartilhar; quem publica e o usuario, no app que escolher. */
        @JavascriptInterface public void compartilhar(final String nomes) {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    JSONArray a = new JSONArray(nomes);
                    ArrayList<Uri> us = new ArrayList<Uri>();
                    ClipData clip = null;
                    for (int i = 0; i < a.length(); i++) {
                        Uri u = Uri.parse("content://com.galvas.olheiro.media/" + f(a.getString(i)).getName());
                        us.add(u);
                        if (clip == null) clip = ClipData.newRawUri("", u); else clip.addItem(new ClipData.Item(u));
                    }
                    if (us.isEmpty()) return;
                    Intent s = new Intent(us.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
                    s.setType(mime(a.getString(0)));
                    if (us.size() > 1) s.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
                    else s.putExtra(Intent.EXTRA_STREAM, us.get(0));
                    s.setClipData(clip);
                    s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent c = Intent.createChooser(s, "Postar em");
                    c.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(c);
                } catch (Exception e) { /* nada a compartilhar */ }
            }});
        }
    }
}
