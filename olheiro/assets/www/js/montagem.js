// Monta posts sozinho: escolhe fotos, puxa as cores delas e desenha 3 versões diferentes.
import { tela, dim, distancia } from './melhorar.js';
import { pessoa } from './rosto.js';
export const FORMATOS = { feed: ['Feed', 1080, 1350], story: ['Story', 1080, 1920], carrossel: ['Carrossel', 1080, 1350], capa: ['Capa de Reels', 1080, 1920] };
const MES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
export const sorte = s => () => { s |= 0; s = s + 0x6D2B79F5 | 0; let t = Math.imul(s ^ s >>> 15, 1 | s); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
const cl = (x, a, b) => Math.max(a, Math.min(b, x));

export function escolher(itens) { // melhores fotos do período mais recente, sem repetidas nem tremidas
  const f = itens.filter(i => i.tipo === 'foto' && !i.tremida); if (!f.length) return itens.filter(i => i.tipo === 'foto').slice(0, 4);
  const ini = f[0].data - 36e5 * 36; let rec = f.filter(i => i.data >= ini); if (rec.length < 3) rec = f.slice(0, 12);
  const out = []; for (const i of [...rec].sort((a, b) => b.nota - a.nota)) if (out.length < 6 && !out.some(o => distancia(o.hash, i.hash) < 9)) out.push(i); return out;
}
function rgbHsl(r, g, b) { r /= 255; g /= 255; b /= 255; const M = Math.max(r, g, b), m = Math.min(r, g, b), l = (M + m) / 2, d = M - m; if (!d) return [0, 0, l]; const s = d / (1 - Math.abs(2 * l - 1)); let h = M === r ? (g - b) / d % 6 : M === g ? (b - r) / d + 2 : (r - g) / d + 4; return [(h * 60 + 360) % 360, s, l]; }
const hsl = (h, s, l) => `hsl(${h | 0} ${s * 100 | 0}% ${l * 100 | 0}%)`;
export function paleta(fotos) {
  const pt = new Float32Array(24); let hx = 0, hy = 0;
  for (const f of fotos) { const c = tela(40, 40, { willReadFrequently: true }); c.g.drawImage(f.img, 0, 0, 40, 40); const d = c.g.getImageData(0, 0, 40, 40).data;
    for (let i = 0; i < d.length; i += 4) { const [h, s, l] = rgbHsl(d[i], d[i + 1], d[i + 2]); const p = s * (1 - Math.abs(2 * l - 1)) * (h > 8 && h < 42 ? .3 : 1); pt[h / 15 | 0] += p; hx += s; hy++; } }
  let k = 0; pt.forEach((v, i) => { if (v > pt[k]) k = i; }); const h = k * 15 + 7, viva = hx / hy, s = cl(viva * 1.3, .12, .72);
  return { vivo: hsl(h, cl(s + .15, .2, .85), .54), fundo: hsl(h, s * .55, .87), escuro: hsl(h, s * .6, .11), op: hsl((h + 165) % 360, cl(s + .1, .2, .75), .6), papel: hsl((h + 30) % 360, .22, .94), h };
}
// recorte que respeita o rosto
function cobre(g, f, x, y, w, h, z = 1) {
  const [W, H] = dim(f.img), e = Math.max(w / W, h / H) * z, sw = w / e, sh = h / e, r = f.rostos;
  let cx = .5, cy = .5; if (r?.length) { let a = 1, b = 1, c = 0, d = 0; for (const q of r) { a = Math.min(a, q.x); b = Math.min(b, q.y); c = Math.max(c, q.x + q.w); d = Math.max(d, q.y + q.h); } cx = (a + c) / 2; cy = (b + d) / 2 + (sh / H < .98 ? .1 * sh / H : 0); }
  g.drawImage(f.img, cl(cx * W - sw / 2, 0, W - sw), cl(cy * H - sh / 2, 0, H - sh), sw, sh, x, y, w, h);
}
function copia(g, f, cx, cy, w, h, ang, b = 0, cor = '#fff', pe = b) { // foto impressa, com sombra
  g.save(); g.translate(cx, cy); g.rotate(ang * Math.PI / 180); g.shadowColor = 'rgba(0,0,0,.34)'; g.shadowBlur = w * .06; g.shadowOffsetY = w * .022; g.fillStyle = cor; g.fillRect(-w / 2 - b, -h / 2 - b, w + 2 * b, h + b + pe); g.shadowColor = 'transparent'; cobre(g, f, -w / 2, -h / 2, w, h); g.restore();
}
function fita(g, x, y, w, ang, cor) { g.save(); g.translate(x, y); g.rotate(ang * Math.PI / 180); g.globalAlpha = .78; g.fillStyle = cor; const h = w * .27; g.beginPath(); g.moveTo(-w / 2, -h / 2); g.lineTo(w / 2, -h / 2); for (let i = 1; i <= 6; i++) g.lineTo(w / 2 - (i % 2) * 6, -h / 2 + h * i / 6); g.lineTo(-w / 2, h / 2); for (let i = 5; i >= 0; i--) g.lineTo(-w / 2 + (i % 2) * 6, -h / 2 + h * i / 6); g.fill(); g.restore(); }
let gr; function grao(g, W, H, a = .07) { if (!gr) { gr = tela(256, 256); const d = gr.g.createImageData(256, 256); const r = sorte(7); for (let i = 0; i < d.data.length; i += 4) { const v = r() * 255; d.data[i] = d.data[i + 1] = d.data[i + 2] = v; d.data[i + 3] = 255; } gr.g.putImageData(d, 0, 0); } g.save(); g.globalCompositeOperation = 'overlay'; g.globalAlpha = a * 2; g.fillStyle = g.createPattern(gr, 'repeat'); g.fillRect(0, 0, W, H); g.restore(); }
function txt(g, s, x, y, tam, fonte, cor, al = 'left') { g.font = `${tam}px ${fonte}`; g.fillStyle = cor; g.textAlign = al; g.textBaseline = 'alphabetic'; g.fillText(s, x, y); }
function cabe(g, s, larg, fonte, max) { g.font = `100px ${fonte}`; return Math.min(max, 100 * larg / g.measureText(s).width); }
const borrado = (g, f, W, H, esc = .35) => { const p = tela(W / 16, H / 16); cobre(p.g, f, 0, 0, p.width, p.height); const q = tela(p.width, p.height); q.g.filter = 'blur(3px)'; q.g.drawImage(p, 0, 0); g.imageSmoothingQuality = 'high'; g.drawImage(q, -W * .05, -H * .05, W * 1.1, H * 1.1); g.fillStyle = `rgba(0,0,0,${esc})`; g.fillRect(0, 0, W, H); };

async function recortar(f) { // pessoa sem fundo, com os pixels originais da foto
  if (f.rec !== undefined) return f.rec; f.rec = null; if (!f.rostos?.length) return null;
  const m = await pessoa(f.img); if (!m || m.area < .05 || m.area > .8) return null;
  const [w, h] = dim(f.img), e = Math.min(1, 1500 / Math.max(w, h)), c = tela(w * e, h * e); c.g.imageSmoothingQuality = 'high'; const mm = tela(256, 256); mm.g.filter = 'blur(1.4px)'; mm.g.drawImage(m.c, 0, 0); c.g.drawImage(mm, 0, 0, c.width, c.height); c.g.globalCompositeOperation = 'source-in'; c.g.drawImage(f.img, 0, 0, c.width, c.height);
  const d = m.c.getContext('2d').getImageData(0, 0, 256, 256).data; let x0 = 256, y0 = 256, x1 = 0, y1 = 0; for (let y = 0; y < 256; y++) for (let x = 0; x < 256; x++) if (d[(y * 256 + x) * 4 + 3] > 128) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
  return f.rec = { c, inteiro: y0 > 2, x: x0 / 256, y: y0 / 256, w: (x1 - x0 + 1) / 256, h: (y1 - y0 + 1) / 256 };
}
function adesivo(g, r, cx, base, alt, larg, cor = '#fff', b = 12) { // apoia o recorte na base; não deixa vão embaixo
  const sw = r.w * r.c.width, sh = r.h * r.c.height, e = Math.min(alt / sh, larg / sw), w = r.c.width * e, h = r.c.height * e, x = cx - (r.x + r.w / 2) * w, y = base - (r.y + r.h) * h;
  const s = tela(w, h); s.g.drawImage(r.c, 0, 0, w, h); s.g.globalCompositeOperation = 'source-in'; s.g.fillStyle = cor; s.g.fillRect(0, 0, w, h);
  g.save(); if (b) { const o = tela(w + 4 * b, h + 4 * b); for (let i = 0; i < 28; i++) { const a = i / 28 * 6.2832; o.g.drawImage(s, 2 * b + Math.cos(a) * b, 2 * b + Math.sin(a) * b); } g.shadowColor = 'rgba(0,0,0,.3)'; g.shadowBlur = 30; g.shadowOffsetY = 10; g.drawImage(o, x - 2 * b, y - 2 * b); g.shadowColor = 'transparent'; } g.drawImage(r.c, x, y, w, h); g.restore();
}
const data = f => { const d = new Date(f[0].it.data); return { dia: String(d.getDate()).padStart(2, '0'), mes: MES[d.getMonth()], ano: String(d.getFullYear()), curto: `${d.getDate()}.${String(d.getMonth() + 1).padStart(2, '0')}.${String(d.getFullYear()).slice(2)}` }; };
const ciclo = (f, i) => f[i % f.length];

const M = {
  async revista(g, W, H, f, p, r) { // número gigante atrás da pessoa
    const D = data(f), h = f[0], alto = H > 1500; cobre(g, h, 0, 0, W, H);
    let k = g.createLinearGradient(0, 0, 0, H * .45); k.addColorStop(0, 'rgba(0,0,0,.42)'); k.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = k; g.fillRect(0, 0, W, H * .45);
    k = g.createLinearGradient(0, H * .6, 0, H); k.addColorStop(0, 'rgba(0,0,0,0)'); k.addColorStop(1, 'rgba(0,0,0,.6)'); g.fillStyle = k; g.fillRect(0, H * .6, W, H * .4);
    const t = cabe(g, D.dia, W * .9, 'Anton', H * .46), topo = (alto ? H * .13 : H * .04) + t * .86;
    const rec = await recortar(h); let cam, tapa = 0; if (rec) { cam = tela(W, H); cobre(cam.g, { img: rec.c, rostos: h.rostos }, 0, 0, W, H); const q = tela(20, 20); q.g.drawImage(cam, W * .1, topo - t * .8, W * .8, t * .8, 0, 0, 20, 20); const d = q.g.getImageData(0, 0, 20, 20).data; for (let i = 3; i < d.length; i += 4) tapa += d[i] / 255 / 400; }
    const atras = !!rec && tapa < .5; if (atras || !h.rostos?.length) txt(g, D.dia, W / 2, topo, t, 'Anton', p.papel, 'center');
    if (atras) g.drawImage(cam, 0, 0);
    else if (h.rostos?.length) txt(g, D.dia, 56, (alto ? H * .82 : H - 60) - (f.length > 3 ? 90 : 120), 300, 'Anton', p.papel);
    else { g.save(); g.globalCompositeOperation = 'overlay'; txt(g, D.dia, W / 2, topo, t, 'Anton', '#fff', 'center'); g.restore(); }
    const ex = f.slice(1, 4), b = alto ? H * .82 : H - 60; if (ex.length) { const w = W * .19, hh = w * 1.25; ex.forEach((q, i) => copia(g, q, W - 62 - w / 2 - (ex.length - 1 - i) * (w + 18), b - hh / 2, w, hh, 0, 6, p.papel)); }
    txt(g, D.mes, 60, b - 4, ex.length > 2 ? 78 : 118, 'Serifa', p.papel); },
  async adesivo(g, W, H, f, p, r) { // recorte grande sobre fundo de cor com raios
    const D = data(f), alto = H > 1500, rec = await recortar(f[0]); g.fillStyle = p.vivo; g.fillRect(0, 0, W, H); g.save(); g.translate(W / 2, H * .56); g.fillStyle = p.fundo; g.globalAlpha = .55; for (let i = 0; i < 18; i++) { g.beginPath(); g.moveTo(0, 0); const a = i * Math.PI / 9; g.arc(0, 0, H, a, a + Math.PI / 18); g.fill(); } g.restore();
    const ex = f.slice(1), ps = [[.2, .24, -9], [.8, .2, 8], [.17, .56, 7], [.84, .52, -7], [.5, .16, 3]]; const w = W * .34; ex.slice(0, 5).reverse().forEach((q, i, a) => { const s = ps[a.length - 1 - i]; copia(g, q, W * s[0], H * (alto ? s[1] + .06 : s[1]), w, w * 1.22, s[2] + r() * 3 - 1.5, 12); });
    if (rec) adesivo(g, rec, W / 2, H + 14, H * (alto ? .62 : .8), W * .98, '#fff', 14); else copia(g, f[0], W / 2, H * .6, W * .62, W * .76, -3, 20);
    g.save(); g.translate(W * .16, H * (alto ? .8 : .88)); g.rotate(-.12); g.fillStyle = p.escuro; g.beginPath(); for (let i = 0; i < 32; i++) { const a = i * Math.PI / 16, q = i % 2 ? 112 : 128; g.lineTo(Math.cos(a) * q, Math.sin(a) * q); } g.fill(); txt(g, D.dia, 0, 22, 96, 'Anton', p.papel, 'center'); txt(g, D.mes.slice(0, 3), 0, 66, 44, 'Serifa', p.papel, 'center'); g.restore(); },
  async filme(g, W, H, f, p, r) { // tiras de negativo
    g.fillStyle = '#0d0b09'; g.fillRect(0, 0, W, H); g.save(); g.translate(W / 2, H / 2); g.rotate(-.075); const n = f.length < 3 ? 1 : 2, tw = n === 1 ? W * .8 : W * .54, gap = 26; 
    for (let c = 0; c < n; c++) { const x = (c - (n - 1) / 2) * (tw + gap) - tw / 2, bd = tw * .13, iw = tw - 2 * bd, ih = iw * 1.28, passo = ih + 26, ofs = (c ? -.55 : -.1) * passo; g.fillStyle = '#1c1612'; g.fillRect(x, -H, tw, H * 2); g.fillStyle = '#efe6d6'; for (let y = -H; y < H; y += 46) for (const q of [x + bd * .26, x + tw - bd * .74]) { g.beginPath(); g.roundRect(q, y, bd * .48, 26, 6); g.fill(); }
      const lin = Math.ceil(H / passo / 2) + 1; for (let k = -lin; k <= lin; k++) { const y = k * passo + ofs - ih / 2, idx = ((k * n + c) % f.length + f.length) % f.length; cobre(g, f[idx], x + bd, y, iw, ih); g.save(); g.translate(x + tw - bd * .13, y + 40); g.rotate(Math.PI / 2); txt(g, `${idx + 1}A  ▸ ${data([f[idx]]).curto}`, 0, 0, 19, 'Interface', '#ff9d3c'); g.restore(); } }
    g.restore(); const k = g.createRadialGradient(W / 2, H / 2, W * .4, W / 2, H / 2, H * .75); k.addColorStop(0, 'rgba(0,0,0,0)'); k.addColorStop(1, 'rgba(0,0,0,.55)'); g.fillStyle = k; g.fillRect(0, 0, W, H); },
  async mosaico(g, W, H, f, p, r) { // grade assimétrica com blocos de cor
    const D = data(f), s = 14, esp = r() < .5; g.fillStyle = p.papel; g.fillRect(0, 0, W, H); const c = 6, l = H > 1500 ? 10 : 7, cw = (W - s) / c, ch = (H - s) / l;
    const L = H > 1500 ? [[0, 0, 4, 5], [4, 2, 2, 3], [0, 5, 2, 3], [2, 5, 4, 3], [0, 8, 3, 2], [3, 8, 3, 2]] : [[0, 0, 4, 4], [4, 2, 2, 2], [0, 4, 2, 3], [2, 4, 4, 3]];
    L.forEach(([x, y, w, h], i) => { if (esp) x = c - x - w; const X = s + x * cw, Y = s + y * ch, WW = w * cw - s, HH = h * ch - s; if (i < f.length) cobre(g, f[i], X, Y, WW, HH); else if (i % 2) { g.fillStyle = p.vivo; g.fillRect(X, Y, WW, HH); } else cobre(g, f[0], X, Y, WW, HH, 2.1); });
    const X = s + (esp ? 0 : 4) * cw, WW = 2 * cw - s, HH = 2 * ch - s; g.fillStyle = p.escuro; g.fillRect(X, s, WW, HH); const t = cabe(g, D.dia, WW * .72, 'Anton', HH * .74), al = H > 1500 ? .8 : .7; txt(g, D.dia, X + WW / 2, s + HH * al, t, 'Anton', p.vivo, 'center'); txt(g, D.mes, X + WW / 2, s + HH * .92, 46, 'Serifa', p.papel, 'center'); },
  async mesa(g, W, H, f, p, r) { // fotos coladas no caderno
    const D = data(f), alto = H > 1500; g.fillStyle = p.papel; g.fillRect(0, 0, W, H); g.strokeStyle = p.fundo; g.lineWidth = 3; for (let y = 54; y < H; y += 54) { g.beginPath(); g.moveTo(0, y); g.lineTo(W, y); g.stroke(); }
    const P = { 1: [[.5, .47, .74, -3]], 2: [[.38, .32, .56, -5], [.62, .66, .56, 4]], 3: [[.35, .3, .54, -5], [.7, .5, .48, 6], [.33, .72, .46, 3]], 4: [[.3, .27, .48, -6], [.72, .31, .42, 5], [.31, .69, .42, 4], [.71, .68, .46, -4]], 5: [[.27, .25, .42, -6], [.73, .27, .42, 5], [.5, .5, .44, -2], [.25, .74, .4, 5], [.75, .74, .4, -5]], 6: [[.27, .21, .4, -5], [.73, .22, .4, 4], [.28, .5, .4, 3], [.73, .51, .4, -4], [.27, .79, .38, -3], [.73, .79, .38, 5]] }[Math.min(6, f.length)];
    const esc = alto ? 1.12 : 1; (P.length === 5 ? [4, 3, 1, 0, 2] : [...P.keys()].reverse()).forEach(i => { const [x, y, w, a] = P[i], an = a + r() * 3 - 1.5, ww = Math.min(W * w * esc, H * (f.length > 4 ? .24 : f.length > 2 ? .36 : .5)), hh = ww * 1.06, Y = H * (alto ? .07 + y * .84 : y * .95 + .01); copia(g, f[i], W * x, Y, ww, hh, an, 20, '#fffdf8', 66); fita(g, W * x + ww * .02, Y - hh / 2 - 18, ww * .34, an + (r() * 14 - 7), i % 2 ? p.vivo : p.op); });
    txt(g, `${+D.dia} de ${D.mes}`, W - 60, H * (alto ? .955 : .975), 78, 'Mao', p.escuro, 'right'); },
  async janelas(g, W, H, f, p, r) { // mesma cena em recortes deslocados sobre o próprio fundo
    borrado(g, f[0], W, H, .3); const m = W * .075, topo = H > 1500 ? H * .12 : m, alt = H > 1500 ? H * .74 : H - 2 * m, iw = W - 2 * m, n = 3, s = 16, c = tela(iw, alt); cobre(c.g, f[0], 0, 0, iw, alt); const lh = (alt - s * (n - 1)) / n, dx = [-.045, .045, -.045];
    for (let i = 0; i < n; i++) { const x = m + dx[i] * W, y = topo + i * (lh + s); g.save(); g.shadowColor = 'rgba(0,0,0,.4)'; g.shadowBlur = 34; g.fillStyle = '#000'; g.fillRect(x, y, iw, lh); g.shadowColor = 'transparent'; g.drawImage(c, 0, i * (lh + s), iw, lh, x, y, iw, lh); g.restore(); }
    f.slice(1, 4).forEach((q, i) => { const w = W * .25, y = topo + (i + 1) * (lh + s) - s / 2 - (i === 2 ? w * .62 : 0); copia(g, q, i % 2 ? W * .15 : W * .85, y, w, w * 1.2, i % 2 ? -5 : 5, 9, p.papel); }); }
};
async function carrossel(f, p, r, vers) { // panorâmica contínua: as fotos atravessam de uma tela para a outra
  const n = cl(f.length, 3, 5), w = 1080, H = 1350, W = w * n, c = tela(W, H), g = c.g, D = data(f), F = [p.papel, p.escuro, p.vivo][vers]; g.fillStyle = F; g.fillRect(0, 0, W, H); const cl2 = vers === 0 ? p.escuro : p.papel;
  g.fillStyle = vers === 2 ? p.escuro : p.vivo; g.globalAlpha = vers === 0 ? .9 : .5; g.beginPath(); g.moveTo(0, H * .62); for (let x = 0; x <= W; x += 40) g.lineTo(x, H * .62 + Math.sin(x / 520 + vers) * 120); g.lineTo(W, H * .86); for (let x = W; x >= 0; x -= 40) g.lineTo(x, H * .84 + Math.sin(x / 520 + vers + .4) * 120); g.fill(); g.globalAlpha = 1;
  let rec = vers === 1 ? null : await recortar(f[0]); if (!rec?.inteiro) rec = null;
  if (vers === 1) cobre(g, f[0], 0, 0, w, H); else { copia(g, f[0], w * .5, H * .47, w * .76, H * .7, -2, 22, '#fffdf8'); }
  const t = Math.min(360, cabe(g, D.dia, w * .5, 'Anton', 360)); 
  for (let i = 1; i < n; i++) { const q = ciclo(f, i), a = i % 2 ? 2.5 : -2.5; copia(g, q, w * i + w * .5, H * (i % 2 ? .43 : .55), w * .72, H * .62, a, 18, '#fffdf8'); 
    const e = f[n + i - 1]; const m = e || ciclo(f, i + 1), lw = w * .3, yy = H * (i % 2 ? .84 : .15); const nr = m.rostos?.length; const desl = nr ? lw * .62 * (i % 2 ? 1 : -1) : 0; if (m !== q && i < n) copia(g, m, w * i + desl, yy, lw, lw * .9, -a * 2, 10, '#fffdf8'); }
  txt(g, D.dia, 56, vers === 1 ? H - 60 : H - 40, t * (vers === 1 ? .8 : .55), 'Anton', vers === 1 ? p.papel : cl2); txt(g, D.mes, 70 + g.measureText(D.dia).width, vers === 1 ? H - 60 : H - 40, 92, 'Serifa', vers === 1 ? p.papel : cl2);
  if (rec) adesivo(g, rec, W - w / 2, H + 12, H * .86, w * .96, '#fff', 14);
  grao(g, W, H); return Array.from({ length: n }, (_, i) => { const s = tela(w, H); s.g.drawImage(c, -i * w, 0); return s; });
}
/** 3 versões; cada versão é uma lista de telas (1, ou várias no carrossel). */
export async function montar(fotos, formato, semente) {
  await Promise.all(['100px Anton', '100px Serifa', '100px Mao', '20px Interface'].map(x => document.fonts.load(x, 'A1')));
  const [, W, H] = FORMATOS[formato], r = sorte(semente), p = paleta(fotos);
  if (formato === 'carrossel') { const o = []; for (let v = 0; v < 3; v++) o.push({ estilo: 'carrossel', telas: await carrossel(v ? [...fotos.slice(v % fotos.length), ...fotos.slice(0, v % fotos.length)] : fotos, p, r, v) }); return o; }
  let ks = fotos.length < 2 ? ['revista', 'janelas', 'adesivo', 'mesa'] : fotos.length < 3 ? ['revista', 'adesivo', 'janelas', 'mesa'] : Object.keys(M); if (formato === 'capa') ks = ks.filter(k => k !== 'mesa' && k !== 'mosaico');
  if (!(await recortar(fotos[0]))?.inteiro) ks = ks.filter(k => k !== 'adesivo');
  for (let i = ks.length - 1; i > 0; i--) { const j = r() * (i + 1) | 0;[ks[i], ks[j]] = [ks[j], ks[i]]; }
  const o = []; for (const k of ks.slice(0, 3)) { const c = tela(W, H); c.g.imageSmoothingQuality = 'high'; await M[k](c.g, W, H, fotos, p, r); grao(c.g, W, H); o.push({ estilo: k, telas: [c] }); await new Promise(q => setTimeout(q)); } return o;
}
export const estilos = M;
