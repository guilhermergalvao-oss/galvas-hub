import * as S from './store.js';
import { Motor, tela, dim, ajustes, ruido, luma, piramide, deslocamento, medirNitidez, impressao, distancia, nota } from './melhorar.js';
import { rostos as acharRostos } from './rosto.js';
import { decidir, icone, nome, Calma } from './dicas.js';
import { montar, escolher, FORMATOS } from './montagem.js';

const $ = id => document.getElementById(id), espera = ms => new Promise(r => setTimeout(r, ms));
const E = { modo: 'foto', frente: false, stream: null, track: null, caps: {}, zoom: 1, zCss: 1, dicas: true, auto: false, gx: 0, gy: 9.8, gz: 0, gt: 0, rot: 0, torto: null, tremor: 0, rostos: [], alvo: null, gravando: null, ocupado: false, tela: 'camera', sel: new Set(), filtro: 'todas' };
const video = $('video'), visor = $('visor'); let motor;
const M = () => motor ||= new Motor();
const falha = (t, e) => { console.error(t, e); avisar(t); };

// ---------- telas ----------
let avT; function avisar(t) { $('aviso').textContent = t; $('aviso').hidden = false; clearTimeout(avT); avT = setTimeout(() => $('aviso').hidden = true, 2600); }
function perguntar(t, ops) { return new Promise(ok => { $('dlgT').textContent = t; $('dlgB').replaceChildren(...ops.map(([k, l, f]) => { const b = document.createElement('button'); b.textContent = l; if (f) b.className = 'cheio'; b.onclick = () => { $('dlg').close(); ok(k); }; return b; })); $('dlg').oncancel = () => ok(null); $('dlg').showModal(); }); }
const pilha = [];
function ir(t, volta) { if (!volta && E.tela !== t) pilha.push(E.tela); E.tela = t; document.querySelectorAll('.tela').forEach(x => x.classList.toggle('on', x.id === t)); if (t === 'camera') { pilha.length = 0; ligar(); } else { desligar(); if (t !== 'ver') $('palco').replaceChildren(); } if (t === 'galeria') desenhar(); }
window.voltar = () => {
  if ($('dlg').open) { $('dlg').close(); $('dlg').oncancel?.(); return true; }
  if (!$('proc').hidden) return true;
  if (E.gravando) { parar(); return true; }
  if (E.tela === 'galeria' && E.sel.size) { E.sel.clear(); desenhar(); return true; }
  if (E.tela === 'camera') return false; ir(pilha.pop() || 'camera', true); return true;
};
document.querySelectorAll('.volta').forEach(b => { if (b.tagName === 'BUTTON') b.onclick = window.voltar; });

// ---------- câmera ----------
let ligando = 0;
async function ligar() {
  const n = ++ligando; soltarCam(); $('semCam').hidden = true; const v = E.modo === 'video';
  const base = { facingMode: { ideal: E.frente ? 'user' : 'environment' }, frameRate: { ideal: 30, max: 30 } };
  const tent = v ? [{ width: { ideal: 1920 }, height: { ideal: 1080 } }, {}] : [{ width: { ideal: 2560 }, height: { ideal: 1920 }, aspectRatio: { ideal: 4 / 3 } }, { width: { ideal: 1280 }, height: { ideal: 960 } }, {}];
  let st, er; for (const t of tent) { try { st = await navigator.mediaDevices.getUserMedia({ audio: false, video: { ...base, ...t } }); break; } catch (e) { er = e; if (e.name === 'NotAllowedError') break; } }
  if (n !== ligando || E.tela !== 'camera' || document.hidden) { st?.getTracks().forEach(t => t.stop()); return; }
  if (!st) { $('semCam').hidden = false; $('semCam').textContent = er?.name === 'NotAllowedError' ? 'O Olheiro precisa da permissão da câmera. Libere em Configurações › Apps › Olheiro › Permissões.' : 'Não consegui abrir a câmera. Feche outros apps que estejam usando ela e toque aqui.'; return; }
  E.stream = st; E.track = st.getVideoTracks()[0]; E.caps = E.track.getCapabilities?.() || {}; visor.classList.toggle('fr', E.frente); video.srcObject = st; video.play().catch(() => { });
  E.track.onended = () => { if (E.track && E.tela === 'camera') ligar(); };
  $('btTocha').hidden = !E.caps.torch; $('btTocha').classList.remove('lig'); E.rostos = []; zoom(1);
}
function soltarCam() { E.stream?.getTracks().forEach(t => { t.onended = null; t.stop(); }); E.stream = E.track = null; video.srcObject = null; }
function desligar() { ligando++; soltarCam(); }
document.addEventListener('visibilitychange', () => { if (document.hidden) { if (E.gravando) parar(); desligar(); $('palco').querySelector('video')?.pause(); } else if (E.tela === 'camera') ligar(); });
$('semCam').onclick = ligar;
let zEsp = false;
function zoom(z) {
  const c = E.caps.zoom, mn = Math.max(1, c?.min || 1); z = E.zoom = Math.max(mn, Math.min(6, z)); const nat = c ? Math.min(c.max, z) : 1; E.zCss = z / nat; visor.style.setProperty('--z', E.zCss); $('zoom').textContent = (z < 1.05 ? '1' : z.toFixed(1).replace('.', ',').replace(',0', '')) + '×';
  if (c && !zEsp) { zEsp = true; setTimeout(() => { zEsp = false; E.track?.applyConstraints({ advanced: [{ zoom: Math.min(c.max, E.zoom) }] }).catch(() => { }); }, 60); }
}
$('zoom').onclick = () => zoom(E.zoom < 1.45 ? 1.5 : E.zoom < 1.95 ? 2 : 1);
const dedos = new Map(); let pin; visor.addEventListener('pointerdown', e => { dedos.set(e.pointerId, e); if (dedos.size === 2) pin = { d: afast(), z: E.zoom }; });
const afast = () => { const [a, b] = [...dedos.values()]; return Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY); };
visor.addEventListener('pointermove', e => { if (!dedos.has(e.pointerId)) return; dedos.set(e.pointerId, e); if (pin && dedos.size === 2) zoom(pin.z * afast() / pin.d); });
for (const t of ['pointerup', 'pointercancel']) window.addEventListener(t, e => { dedos.delete(e.pointerId); if (dedos.size < 2) pin = null; });
$('btTocha').onclick = () => { const l = $('btTocha').classList.toggle('lig'); E.track?.applyConstraints({ advanced: [{ torch: l }] }).catch(() => avisar('A lanterna não abriu')); };
$('btVirar').onclick = () => { E.frente = !E.frente; ligar(); };
$('modos').onclick = e => { const m = e.target.dataset.m; if (!m || m === E.modo) return; E.modo = m; document.querySelectorAll('#modos button').forEach(b => b.classList.toggle('on', b.dataset.m === m)); $('camera').classList.toggle('mvideo', m === 'video'); ligar(); };
$('btDicas').onclick = () => { E.dicas = $('btDicas').classList.toggle('lig'); avisar(E.dicas ? 'Dicas ligadas' : 'Dicas desligadas'); };
$('btAuto').onclick = () => { E.auto = $('btAuto').classList.toggle('lig'); avisar(E.auto ? 'Dispara sozinho quando ficar bom' : 'Disparo automático desligado'); };
$('bolha').onclick = () => { $('legenda').hidden = false; clearTimeout($('legenda').t); $('legenda').t = setTimeout(() => $('legenda').hidden = true, 2200); };

// ---------- sensores: x para a direita, y para cima ----------
let gAnt; window.addEventListener('devicemotion', e => { const a = e.accelerationIncludingGravity; if (!a || a.x == null) return; const k = .18; E.gx += (a.x - E.gx) * k; E.gy += (a.y - E.gy) * k; E.gz += (a.z - E.gz) * k; E.gt = performance.now();
  if (gAnt) { const j = Math.hypot(a.x - gAnt[0], a.y - gAnt[1], a.z - gAnt[2]); E.tremor += (j / 1.6 - E.tremor) * .12; } gAnt = [a.x, a.y, a.z];
  const p = Math.hypot(E.gx, E.gy); if (p < 4.5) { E.torto = null; return; } const t = Math.atan2(E.gx, E.gy) * 180 / Math.PI; let s = Math.round(t / 90) * 90; if (Math.abs(t - E.rot) < 58) s = E.rot; if (s === -180) s = 180; E.rot = s; E.torto = ((t - s + 540) % 360) - 180; $('ico').style.transform = `rotate(${s}deg)`; });
const girar = () => (E.frente ? -E.rot : E.rot); // quanto a imagem está girada em relação ao mundo
/** Quadro já em pé e com o zoom digital aplicado. extra: endireitar o horizonte (graus). */
function emPe(src, larg, extra = 0) {
  const [w, h] = dim(src), z = E.zCss, r = girar(), deit = Math.abs(r) === 90, cw = w / z, ch = h / z; let W = deit ? ch : cw, H = deit ? cw : ch; const lim = larg ? larg / W : Math.min(1, 3264 / Math.max(W, H)); W *= lim; H *= lim;
  const c = tela(W, H, larg ? { willReadFrequently: true } : undefined), g = c.g; g.imageSmoothingQuality = 'high'; g.translate(c.width / 2, c.height / 2); g.rotate((-r - extra) * Math.PI / 180);
  const a = Math.abs(extra) * Math.PI / 180, k = 1 + Math.tan(a) * Math.max(W / H, H / W); g.scale(lim * k, lim * k); g.drawImage(src, -w / 2, -h / 2); return c;
}

// ---------- dicas ao vivo ----------
const calma = new Calma(); let bomDesde = 0, refez = true, facT = 0;
async function olhar() {
  for (; ;) { await espera(200); try {
    if (E.tela !== 'camera' || !E.stream || video.readyState < 2 || E.ocupado || document.hidden) { $('bolha').hidden = true; continue; }
    const q = emPe(video, girar() % 180 ? 320 : 240), agora = performance.now(); if (agora - facT > (E.gravando ? 900 : 420)) { facT = agora; const r = await acharRostos(q); facT = performance.now(); E.rostos = r; }
    if (!E.dicas && !E.auto) { $('bolha').hidden = true; continue; }
    const temS = performance.now() - E.gt < 1000, d = calma.ver(decidir({ quadro: q, rostos: E.rostos, zoom: E.zoom, torto: temS ? E.torto : null, tremor: temS ? E.tremor : 0, alvo: E.alvo, frente: E.frente }));
    if (!d) continue; $('bolha').hidden = !E.dicas; if ($('ico').d !== d) { $('ico').d = d; $('ico').innerHTML = icone(d); $('ico').classList.remove('troca'); void $('ico').offsetWidth; $('ico').classList.add('troca'); $('legenda').textContent = nome[d]; $('bolha').setAttribute('aria-label', nome[d]); }
    if (d !== 'ok') { bomDesde = 0; refez = true; } else if (!bomDesde) bomDesde = performance.now();
    const p = E.auto && E.modo === 'foto' && refez && bomDesde ? Math.min(1, (performance.now() - bomDesde) / 1300) : 0; $('anel').style.setProperty('--p', p);
    if (p === 1) { refez = false; $('anel').style.setProperty('--p', 0); fotografar(); }
  } catch (e) { console.warn('olhar', e); } } }

// ---------- foto ----------
const prazo = (p, ms) => Promise.race([p, new Promise((_, n) => setTimeout(() => n(Error('demorou')), ms))]);
async function rajada(n, pausa) { const o = []; for (let i = 0; i < n; i++) { const [w, h] = dim(video), c = tela(w, h); c.g.drawImage(video, 0, 0); o.push(c); await espera(pausa); } return o; }
const maisNitido = q => q.map(x => medirNitidez(x)).reduce((m, v, i, a) => v > a[m] ? i : m, 0);
async function fotografar(seq) {
  if (E.ocupado || !E.stream || video.readyState < 2) return; E.ocupado = true;
  try {
    const extra = E.torto != null && performance.now() - E.gt < 1000 && Math.abs(E.torto) > .6 && Math.abs(E.torto) < 7 ? (E.frente ? -E.torto : E.torto) : 0, torto = E.torto || 0;
    $('clarao').classList.remove('on'); void $('clarao').offsetWidth; $('clarao').classList.add('on'); navigator.vibrate?.(18);
    const l = luma(video, 64).y, med = l.reduce((a, b) => a + b, 0) / l.length; let img, modo = 'unica', n = 1;
    if (seq) { const q = await rajada(10, 110); img = q[maisNitido(q)]; modo = 'sequencia'; n = 10; }
    else if (med > 75 && window.ImageCapture) try {
      const ic = new ImageCapture(E.track), bm = await createImageBitmap(await prazo(ic.takePhoto(), 5000)); if (bm.width > bm.height === video.videoWidth > video.videoHeight && bm.width >= video.videoWidth * .9) img = bm;
    } catch (e) { console.warn('takePhoto', e.message); }
    if (!img) { const q = await rajada(med < 45 ? 8 : 6, 45), i = maisNitido(q); try { img = M().somar(q, i); modo = 'soma'; n = q.length; } catch (e) { console.warn(e); img = q[i]; } }
    const base = emPe(img, 0, extra); img.close?.(); if (seq) avisar('Fiquei com a melhor de 10');
    await guardar(base, { modo, n, torto: extra ? 0 : torto });
  } catch (e) { falha('Não consegui salvar a foto', e); } finally { E.ocupado = false; }
}
export async function guardar(base, info = {}) {
  const id = S.novoId(), rs = await acharRostos(reduz(base, 640)); let boa; try { boa = M().aplicar(base, ajustes(base), rs); } catch (e) { console.warn('melhorar', e); boa = base; }
  const nt = nota(boa, rs, info.torto), mini = reduz(boa, 420), it = { id, tipo: 'foto', arq: id + '.jpg', orig: id + '_o.jpg', mini: id + '_m.jpg', data: Date.now(), w: base.width, h: base.height, rostos: rs, nota: nt.v, por: nt.por, tremida: nt.tremida, hash: impressao(boa), ...info };
  const b = await S.paraBlob(boa); await S.gravar(it.arq, b); await S.gravar(it.orig, await S.paraBlob(base, 'image/jpeg', .94)); await S.gravar(it.mini, await S.paraBlob(mini, 'image/jpeg', .82)); await S.adicionar(it); capinha(); return it;
}
function reduz(src, max) { const [w, h] = dim(src), e = Math.min(1, max / Math.max(w, h)), c = tela(w * e, h * e, { willReadFrequently: true }); c.g.imageSmoothingQuality = 'high'; c.g.drawImage(src, 0, 0, c.width, c.height); return c; }
async function capinha() { const i = S.itens[0]; $('btGaleria').style.backgroundImage = i ? `url("${await S.url(i.mini)}")` : ''; }
let segT, segurou; $('disparo').onpointerdown = () => { segurou = false; if (E.modo === 'foto') segT = setTimeout(() => { segurou = true; navigator.vibrate?.(30); fotografar(true); }, 480); };
for (const t of ['pointerup', 'pointercancel', 'pointerleave']) $('disparo').addEventListener(t, () => clearTimeout(segT));
$('disparo').onclick = () => { if (segurou) { segurou = false; return; } if (E.modo === 'foto') fotografar(); else E.gravando ? parar() : gravarVideo(); };
$('disparo').oncontextmenu = e => e.preventDefault();

// ---------- vídeo ----------
const tipoVideo = a => ['video/mp4;codecs=avc1.42E01E' + (a ? ',mp4a.40.2' : ''), 'video/mp4;codecs=avc1.640028' + (a ? ',mp4a.40.2' : ''), 'video/mp4', 'video/webm;codecs=h264' + (a ? ',opus' : ''), 'video/webm'].find(t => MediaRecorder.isTypeSupported(t));
const ext = t => t.startsWith('video/mp4') ? '.mp4' : '.webm';
async function gravarVideo() {
  if (E.ocupado || !E.stream) return; E.ocupado = true; let mic; try { mic = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: false, noiseSuppression: true, autoGainControl: true } }); } catch { avisar('Gravando sem som: falta a permissão do microfone'); }
  E.ocupado = false; if (!E.track) { mic?.getTracks().forEach(t => t.stop()); return; }
  try {
    const st = new MediaStream([E.track, ...(mic ? mic.getAudioTracks() : [])]), tipo = tipoVideo(!!mic), rec = new MediaRecorder(st, { mimeType: tipo, videoBitsPerSecond: 14e6, audioBitsPerSecond: 160e3 }), ped = [], ini = performance.now();
    E.gravando = { rec, giro: girar(), t: setInterval(() => { const s = (performance.now() - ini) / 1000 | 0; $('tempo').textContent = `${s / 60 | 0}:${String(s % 60).padStart(2, '0')}`; }, 250) };
    $('tempo').textContent = '0:00'; $('tempo').hidden = false; $('camera').classList.add('gravando'); rec.ondataavailable = e => e.data.size && ped.push(e.data);
    rec.onstop = async () => { mic?.getTracks().forEach(t => t.stop()); try { await guardarVideo(new Blob(ped, { type: tipo.split(';')[0] }), ext(tipo), E.giroFim); } catch (e) { falha('Não consegui salvar o vídeo', e); } finally { $('proc').hidden = true; if (E.tela === 'camera' && !E.stream && !document.hidden) ligar(); } };
    rec.start(1000);
  } catch (e) { mic?.getTracks().forEach(t => t.stop()); fimGrava(); falha('Este celular não deixou gravar', e); }
}
function fimGrava() { clearInterval(E.gravando?.t); E.gravando = null; $('tempo').hidden = true; $('camera').classList.remove('gravando'); }
function parar() { const g = E.gravando; if (!g) return; E.giroFim = -g.giro; fimGrava(); if (g.rec.state !== 'inactive') g.rec.stop(); }
function progresso(t, p, sair) { $('proc').hidden = false; $('procT').textContent = t; $('procB').style.width = p * 100 + '%'; $('procX').hidden = !sair; $('procX').onclick = sair || null; }
async function guardarVideo(blob, ex, giro) {
  if (!blob.size) throw Error('vazio'); const id = S.novoId(); progresso('Salvando', .05); let orig = id + '_o' + ex; await S.gravar(orig, blob); await espera(30); orig = await S.finalizarVideo(orig, giro);
  desligar(); let arq = orig, r = null; try { r = await melhorarVideo(await S.url(orig)); } catch (e) { console.warn('video', e); avisar('Não deu para melhorar; guardei o original'); }
  if (r?.blob) { arq = id + r.ex; await S.gravar(arq, r.blob); arq = await S.finalizarVideo(arq, 0); }
  const cap = r?.capa || tela(270, 480); await S.gravar(id + '_m.jpg', await S.paraBlob(cap, 'image/jpeg', .82));
  await S.adicionar({ id, tipo: 'video', arq, orig, mini: id + '_m.jpg', data: Date.now(), dur: r?.dur || 0, nota: 0, hash: impressao(cap) }); capinha(); if (r?.blob) avisar('Vídeo salvo e melhorado');
}
/** Passa o vídeo inteiro pelo mesmo cálculo da foto + estabilização + redução de ruído no tempo. */
export async function melhorarVideo(src, op = {}) {
  const v = document.createElement('video'); v.playsInline = true; v.src = src; v.preload = 'auto'; v.defaultPlaybackRate = v.playbackRate = op.taxa || 1; await prazo(new Promise((ok, no) => { v.onloadeddata = ok; v.onerror = () => no(Error('não abriu')); }), 12000);
  const W = v.videoWidth & ~1, H = v.videoHeight & ~1, m = M(); m.soltar('ant'); const capa = reduz(v, 420), st = m.c.captureStream(30), ac = new AudioContext(); let dest; try { dest = ac.createMediaStreamDestination(); ac.createMediaElementSource(v).connect(dest); await ac.resume(); } catch (e) { console.warn(e); }
  const pv = $('pvid'); const e2 = Math.min(1, 540 / Math.max(W, H)); pv.width = W * e2; pv.height = H * e2; pv.hidden = false; const pg = pv.getContext('2d');
  let cancela = false, a, rs = [], n = 0, pir, c1, P = [0, 0], Q = [0, 0], ped = [], dur = isFinite(v.duration) ? v.duration : 0, t0 = performance.now(), ult = performance.now(), medio = 0; const alvoA = {};
  const quadro = () => {
    if (n % 12 === 0) { const b = ajustes(v, n % 60 ? a.sigma : undefined); if (!a) a = b; else for (const k of ['nitidez', 'preto', 'branco', 'gama', 'sombra']) a[k] += (b[k] - a[k]) * .15; for (let i = 0; i < 3; i++) a.wb[i] += (b.wb[i] - a.wb[i]) * .15; a.base = b.base; }
    if (n % 20 === 0) acharRostos(reduz(v, 320)).then(r => rs = r);
    const l = luma(v, 160, c1); c1 = l.c; const p = piramide(l, 40); let d = [0, 0]; if (pir) { const s = deslocamento(pir, p, 4); d = [s.x, s.y]; if (Math.hypot(...d) > .12) { P = [0, 0]; Q = [0, 0]; d = [0, 0]; } } pir = p; const mg = .035; for (let i = 0; i < 2; i++) { P[i] += d[i]; Q[i] = Q[i] * .9 + P[i] * .1; Q[i] = Math.max(P[i] - mg, Math.min(P[i] + mg, Q[i])); }
    // P = caminho real do conteúdo; o corte acompanha a diferença para o caminho suave
    m.aplicar(v, a, rs, { leve: true, w: W, h: H, corte: 1 - 2 * mg, desl: [P[0] - Q[0], P[1] - Q[1]], tempo: Math.min(.55, a.sigma * 22) }); n++; ult = performance.now();
    if (n % 3 === 0) pg.drawImage(m.c, 0, 0, pv.width, pv.height); progresso('Melhorando o vídeo', dur ? v.currentTime / dur : .5, () => { cancela = true; v.pause(); });
  };
  quadro(); const tipo = tipoVideo(!!dest?.stream.getAudioTracks().length), tr = [...st.getVideoTracks(), ...(dest ? dest.stream.getAudioTracks() : [])], rec = new MediaRecorder(new MediaStream(tr), { mimeType: tipo, videoBitsPerSecond: 14e6, audioBitsPerSecond: 160e3 });
  rec.ondataavailable = e => e.data.size && ped.push(e.data); const fim = new Promise(ok => rec.onstop = ok); let erro; rec.start(1000);
  const passo = () => { if (v.ended || cancela || erro) return; try { quadro(); } catch (e) { erro = e; return; } v.requestVideoFrameCallback(passo); }; v.requestVideoFrameCallback(passo);
  const vis = () => { if (document.hidden) { v.pause(); if (rec.state === 'recording') rec.pause(); } else if (!v.ended && !cancela) { if (rec.state === 'paused') rec.resume(); v.play(); } ult = performance.now(); }; document.addEventListener('visibilitychange', vis);
  try { await v.play(); while (!v.ended && !cancela && !erro) { await espera(120); if (!document.hidden && performance.now() - ult > 8000) erro = Error('travou'); } } catch (e) { erro = e; }
  document.removeEventListener('visibilitychange', vis); if (rec.state === 'paused') rec.resume(); if (rec.state !== 'inactive') rec.stop(); await fim; st.getTracks().forEach(t => t.stop()); ac.close(); pv.hidden = true; m.soltar('ant'); const du = v.currentTime; v.removeAttribute('src'); v.load();
  if (erro) throw erro; if (!cancela && !op.taxa && n / (dur || du) < 18) { cancela = true; avisar('Vídeo pesado demais para melhorar aqui; guardei o original liso'); } return { capa, dur: dur || du, blob: cancela ? null : new Blob(ped, { type: tipo.split(';')[0] }), ex: ext(tipo), quadros: n };
}

// ---------- foto fantasma ----------
$('btFantasma').onclick = async () => {
  if (E.alvoLig) { E.alvoLig = false; E.alvo = null; $('fantasma').hidden = true; $('btFantasma').classList.remove('lig'); return; }
  const r = await perguntar('Escolha a foto de referência. Ela fica transparente na tela para você copiar a pose.', [['galeria', 'Da galeria do Olheiro', 1], ['cel', 'Do celular'], [null, 'Cancelar']]);
  if (r === 'cel') $('arq1').click(); if (r === 'galeria') { if (!S.itens.some(i => i.tipo === 'foto')) return avisar('Ainda não tem foto na galeria'); E.escolhe = true; E.filtro = 'todas'; ir('galeria'); }
};
async function porFantasma(im) { const c = reduz(im, 1280); const r = await acharRostos(reduz(c, 640)); $('fantasma').src = c.toDataURL('image/jpeg', .85); $('fantasma').hidden = false; E.alvoLig = true; E.alvo = r.length === 1 ? r[0] : null; $('btFantasma').classList.add('lig'); }
$('arq1').onchange = async e => { const f = e.target.files[0]; e.target.value = ''; if (f) try { await porFantasma(await createImageBitmap(f)); } catch (x) { falha('Não consegui abrir essa foto', x); } };

// ---------- galeria ----------
const repetidas = () => { const f = S.itens.filter(i => i.tipo === 'foto'), r = new Set(); f.forEach((a, i) => { for (const b of f.slice(i + 1, i + 25)) if (distancia(a.hash, b.hash) < 7) { r.add(a); r.add(b); } }); return r; };
const FIL = { todas: ['Todas', () => 1], melhores: ['Melhores', i => i.tipo === 'foto' && i.nota >= 80], tremidas: ['Tremidas', i => i.tremida], repetidas: ['Repetidas', null], videos: ['Vídeos', i => i.tipo === 'video'], montagens: ['Montagens', i => i.tipo === 'montagem'] };
async function desenhar() {
  const f = E.filtro, rep = f === 'repetidas' ? repetidas() : null, l = S.itens.filter(i => (!E.escolhe || i.tipo === 'foto') && (rep ? rep.has(i) : FIL[f][1](i)));
  $('gTit').textContent = E.escolhe ? 'Escolha a referência' : E.sel.size ? `${E.sel.size} escolhida${E.sel.size > 1 ? 's' : ''}` : 'Galeria'; $('btMontar').hidden = E.escolhe || !S.itens.some(i => i.tipo === 'foto'); $('btMontar').textContent = E.sel.size ? `Montar post com ${E.sel.size}` : 'Montar post';
  $('filtros').replaceChildren(...Object.entries(FIL).map(([k, [n]]) => { const b = document.createElement('button'); b.textContent = n; b.className = k === f ? 'on' : ''; b.onclick = () => { E.filtro = k; desenhar(); }; return b; }));
  if (!l.length) { $('grade').innerHTML = `<p>${f === 'todas' ? 'Nada aqui ainda. Tire uma foto ou traga as do celular pela seta no topo.' : 'Nenhuma aqui.'}</p>`; return; }
  $('grade').replaceChildren(...await Promise.all(l.map(async i => { const b = document.createElement('button'); b.style.backgroundImage = `url("${await S.url(i.mini)}")`; b.className = E.sel.has(i) ? 'sel' : ''; b.setAttribute('aria-label', i.tipo); const t = document.createElement('b'); t.textContent = i.tipo === 'foto' ? i.nota : i.tipo === 'video' ? '▶' : i.slides.length > 1 ? `${i.slides.length} telas` : ''; b.append(t); if (E.sel.has(i)) { const e = document.createElement('em'); e.textContent = [...E.sel].indexOf(i) + 1; b.append(e); }
    let tm, lg; b.onpointerdown = () => { lg = false; tm = setTimeout(() => { lg = true; marca(i); }, 420); }; b.onpointerup = b.onpointerleave = b.onpointercancel = () => clearTimeout(tm); b.oncontextmenu = e => e.preventDefault(); b.onclick = () => { if (lg) return; if (E.escolhe) { E.escolhe = false; S.imagem(i.arq).then(porFantasma).catch(e => falha('Não abriu', e)); ir('camera', true); } else if (E.sel.size) marca(i); else abrirItem(i); }; return b; })));
}
function marca(i) { if (i.tipo !== 'foto' || E.escolhe) return; if (E.sel.has(i)) E.sel.delete(i); else if (E.sel.size < 6) E.sel.add(i); else avisar('No máximo 6 fotos'); const y = $('grade').scrollTop; desenhar().then(() => $('grade').scrollTop = y); }
$('btGaleria').onclick = () => { E.escolhe = false; E.filtro = 'todas'; ir('galeria'); };
$('btImportar').onclick = () => $('arqs').click();
$('arqs').onchange = async e => { const fs = [...e.target.files]; e.target.value = ''; let n = 0, ruim = 0; for (const f of fs) { progresso(`Melhorando ${n + 1} de ${fs.length}`, n / fs.length); try { const b = await createImageBitmap(f); await guardar(reduz(b, 3264), { modo: 'importada' }); b.close(); } catch (x) { console.warn(x); ruim++; } n++; } $('proc').hidden = true; if (ruim) avisar(`${ruim} não abriram`); desenhar(); };

let atual; async function abrirItem(i) {
  atual = i; ir('ver'); const p = $('palco'); $('vTit').textContent = new Date(i.data).toLocaleDateString('pt-BR', { day: 'numeric', month: 'long' }); $('motivo').innerHTML = '';
  if (i.tipo === 'video') { const v = document.createElement('video'); v.controls = true; v.playsInline = true; v.src = await S.url(i.arq); p.replaceChildren(v); return; }
  if (i.tipo === 'montagem') { const t = document.createElement('div'); t.className = 'tira'; if (i.slides.length === 1) t.style.justifyContent = 'center'; for (const s of i.slides) { const m = new Image(); m.src = await S.url(s); t.append(m); } p.replaceChildren(t); return; }
  const b = document.createElement('b'); b.textContent = i.nota; $('motivo').append(b, `  ${i.por}${i.modo === 'soma' ? ` · ${i.n} fotos somadas` : ''}`);
  const d = document.createElement('div'); d.className = 'ad'; const r = p.getBoundingClientRect(), k = Math.min((r.width - 20) / i.w, r.height / i.h); d.style.cssText = `width:${i.w * k}px;height:${i.h * k}px;--c:50%`; d.innerHTML = `<img alt="Depois" src="${await S.url(i.arq)}"><img class="or" alt="Antes" src="${await S.url(i.orig)}"><i></i><span class="e">Antes</span><span class="d">Depois</span>`;
  const mv = e => { const q = d.getBoundingClientRect(); d.style.setProperty('--c', Math.max(0, Math.min(100, (e.clientX - q.left) / q.width * 100)) + '%'); }; d.onpointerdown = e => { d.setPointerCapture(e.pointerId); mv(e); }; d.onpointermove = e => { if (e.buttons) mv(e); }; p.replaceChildren(d);
}
$('btApagar').onclick = async () => { if (await perguntar('Apagar do Olheiro? A original também vai embora e não dá para desfazer.', [[0, 'Manter'], [1, 'Apagar', 1]])) { await S.apagar(atual); capinha(); window.voltar(); } };
const arqsDe = i => i.slides || [i.arq];
$('btCel').onclick = async () => avisar(await S.noCelular(arqsDe(atual)) ? 'Salvo na pasta Olheiro' : 'Não consegui salvar'); $('btPostar').onclick = () => S.compartilhar(arqsDe(atual));

// ---------- montagem ----------
const P = { formato: 'feed', sem: 1, fotos: null, res: [], i: 0, vez: 0 };
$('btMontar').onclick = async () => { const l = E.sel.size ? [...E.sel] : escolher(S.itens); E.sel.clear(); P.its = l; P.fotos = null; P.sem = Date.now() % 1e6; ir('post'); gerar(); };
$('btOutras').onclick = () => { P.sem += 17; gerar(); };
async function gerar() {
  const v = ++P.vez; P.res = []; $('formatos').replaceChildren(...Object.entries(FORMATOS).map(([k, [n]]) => { const b = document.createElement('button'); b.textContent = n; b.className = k === P.formato ? 'on' : ''; b.onclick = () => { P.formato = k; gerar(); }; return b; })); $('versoes').innerHTML = '<p>Montando 3 versões…</p>'; $('pontos').replaceChildren(); await espera(40);
  try {
    if (!P.fotos) P.fotos = await Promise.all(P.its.map(async it => ({ it, rostos: it.rostos, img: reduz(await S.imagem(it.arq), 1800) }))); if (v !== P.vez) return;
    const r = await montar(P.fotos, P.formato, P.sem); if (v !== P.vez) return; P.res = r; P.i = 0; $('versoes').scrollLeft = 0;
    $('versoes').replaceChildren(...r.map(x => { const d = document.createElement('div'); if (x.telas.length === 1) d.append(x.telas[0]); else { d.className = 'car'; const t = x.telas.map(c => { const m = new Image(); m.src = reduz(c, 700).toDataURL('image/jpeg', .85); return m; }), g = document.createElement('div'); g.append(...t); const m = new Image(); m.src = t[0].src; t.forEach(q => q.onclick = () => m.src = q.src); d.append(m, g); } return d; })); $('pontos').replaceChildren(...r.map((_, k) => { const i = document.createElement('i'); i.className = k ? '' : 'on'; return i; }));
  } catch (e) { $('versoes').innerHTML = '<p>Não consegui montar com essas fotos.</p>'; falha('Montagem falhou', e); }
}
$('versoes').onscroll = () => { P.i = Math.round($('versoes').scrollLeft / $('versoes').clientWidth);[...$('pontos').children].forEach((x, k) => x.className = k === P.i ? 'on' : ''); };
async function salvarMontagem() { const r = P.res[P.i]; if (!r) return null; if (r.item) return r.item; const id = S.novoId(), sl = []; for (const [k, c] of r.telas.entries()) { const n = `${id}_${k + 1}.jpg`; await S.gravar(n, await S.paraBlob(c, 'image/jpeg', .94)); sl.push(n); } const it = { id, tipo: 'montagem', arq: sl[0], slides: sl, mini: id + '_m.jpg', data: Date.now(), formato: P.formato, estilo: r.estilo, nota: 0, hash: '0'.repeat(16) }; await S.gravar(it.mini, await S.paraBlob(reduz(r.telas[0], 420), 'image/jpeg', .82)); await S.adicionar(it); capinha(); return r.item = it; }
const comMont = fn => async () => { try { const i = await salvarMontagem(); if (i) await fn(i); } catch (e) { falha('Não consegui salvar', e); } };
$('pCel').onclick = comMont(async i => avisar(await S.noCelular(i.slides) ? 'Salvo na pasta Olheiro' : 'Não consegui salvar')); $('pPostar').onclick = comMont(i => S.compartilhar(i.slides));

window.__t = { E, S, M, P, guardar, melhorarVideo, montar, fotografar, zoom, emPe, ir, desenhar, abrirItem };
await S.abrir(); capinha(); ligar(); olhar();
