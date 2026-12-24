// Decide UMA dica por vez. Entrada: quadro pequeno já "em pé", rostos, giroscópio e zoom.
import { luma } from './melhorar.js';
const V = { // traços no quadro 48x48
  'zoom+': '<path d="M27 10h11v11M21 38H10V27"/>',
  'zoom-': '<path d="M27 10v11h11M21 38V27H10"/>',
  cima: '<path d="M24 38V11M13 22l11-11 11 11"/>', baixo: '<path d="M24 10v27M13 26l11 11 11-11"/>',
  esq: '<path d="M38 24H11M22 13L11 24l11 11"/>', dir: '<path d="M10 24h27M26 13l11 11-11 11"/>',
  'andar+': '<g class="passo"><circle cx="19" cy="10" r="3.4" class="ch"/><path d="M19 16l-1 11 6 5 1 8M18 27l-3 6-5 5M19 18l-6 4-1 5M19 18l5 5 4 1"/></g><path class="vai" d="M33 17l4.500-4.500 4.500 4.500M33 24l4.500-4.500 4.500 4.500"/>',
  'andar-': '<g class="passo"><circle cx="19" cy="10" r="3.4" class="ch"/><path d="M19 16l-1 11 6 5 1 8M18 27l-3 6-5 5M19 18l-6 4-1 5M19 18l5 5 4 1"/></g><path class="volta" d="M33 28l4.500 4.500 4.500-4.500M33 35l4.500 4.500 4.500-4.500"/>',
  'giro+': '<path d="M11 28a13.500 13.500 0 0 1 24-9M36 10v10H26"/><path d="M14 37h20" opacity=".55"/>',
  'giro-': '<path d="M37 28a13.500 13.500 0 0 0-24-9M12 10v10h10"/><path d="M14 37h20" opacity=".55"/>',
  luz: '<circle cx="24" cy="24" r="6.500"/><path d="M24 8v4M24 36v4M8 24h4M36 24h4M12.700 12.700l2.800 2.800M32.500 32.500l2.800 2.800M35.300 12.700l-2.800 2.800M15.500 32.500l-2.800 2.800"/>',
  contraluz: '<circle cx="33" cy="14" r="4.500"/><path d="M33 4.500v2M42.500 14h-2M39.700 7.300l-1.400 1.400"/><path d="M10 26a12 12 0 1 0 12-10M22 10l-5 6 6 5"/>',
  firme: '<rect x="17" y="10" width="14" height="28" rx="3"/><path d="M11 18v12M37 18v12M6 21v6M42 21v6"/>',
  ok: '<path d="M12 25l8 8 17-18"/>' };
export const icone = d => `<svg viewBox="0 0 48 48" fill="none" stroke="currentColor" stroke-width="3.200" stroke-linecap="round" stroke-linejoin="round">${V[d]}</svg>`;
export const nome = { 'zoom+': 'Dê zoom', 'zoom-': 'Tire o zoom', cima: 'Suba a câmera', baixo: 'Abaixe a câmera', esq: 'Vá para a esquerda', dir: 'Vá para a direita', 'andar+': 'Chegue mais perto', 'andar-': 'Vá para trás', 'giro+': 'Gire para a direita', 'giro-': 'Gire para a esquerda', luz: 'Procure mais luz', contraluz: 'Luz vem de trás: mude de lado', firme: 'Segure firme', ok: 'Está bom!' };

const cl = (x, a, b) => Math.max(a, Math.min(b, x));
/** Assunto sem rosto: o que tem cor/borda diferente do fundo. */
export function assunto(l) {
  const { w, h, y, rgba: d } = l; let br = 0, bg = 0, bb = 0, n = 0;
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) if (i < 4 || j < 4 || i >= w - 4 || j >= h - 4) { const k = (j * w + i) * 4; br += d[k]; bg += d[k + 1]; bb += d[k + 2]; n++; }
  br /= n; bg /= n; bb /= n; let vb = 0;
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) if (i < 4 || j < 4 || i >= w - 4 || j >= h - 4) { const k = (j * w + i) * 4; vb += Math.hypot(d[k] - br, d[k + 1] - bg, d[k + 2] - bb); }
  vb /= n; const lim = Math.max(42, vb * 2.4); let s = 0, sx = 0, sy = 0, xx = 0, yy = 0;
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) { const k = (j * w + i) * 4, q = Math.hypot(d[k] - br, d[k + 1] - bg, d[k + 2] - bb); if (q > lim) { s++; sx += i; sy += j; xx += i * i; yy += j * j; } }
  const a = s / (w * h); if (a < .006 || a > .5 || vb > 38) return null; // cena cheia: não inventa assunto
  const x = sx / s, yv = sy / s, dx = Math.sqrt(Math.max(0, xx / s - x * x)) / w, dy = Math.sqrt(Math.max(0, yy / s - yv * yv)) / h;
  if (dx > .2 || dy > .2) return null;
  return { x: x / w, y: yv / h, tam: Math.max(dx, dy) * 3.4 };
}
export function decidir({ quadro, rostos, zoom, torto, tremor, alvo, frente }) {
  const l = luma(quadro, 64); let m = 0; for (const v of l.y) m += v; m /= l.y.length;
  const lado = (d) => (d > 0) !== !!frente ? 'dir' : 'esq';
  if (tremor > 1) return 'firme';
  if (torto != null && Math.abs(torto) > 2.5 && Math.abs(torto) < 25) return torto > 0 ? 'giro+' : 'giro-';
  if (rostos.length) {
    let x0 = 1, y0 = 1, x1 = 0, y1 = 0; for (const r of rostos) { x0 = Math.min(x0, r.x); y0 = Math.min(y0, r.y); x1 = Math.max(x1, r.x + r.w); y1 = Math.max(y1, r.y + r.h); }
    const r = rostos[0]; let s = 0, n = 0;
    for (let y = cl(r.y * l.h | 0, 0, l.h - 1); y < cl((r.y + r.h) * l.h, 0, l.h); y++) for (let x = cl(r.x * l.w | 0, 0, l.w - 1); x < cl((r.x + r.w) * l.w, 0, l.w); x++) { s += l.y[y * l.w + x]; n++; }
    const f = n ? s / n : m; if (f < 45 && m < 60) return 'luz'; if (f < 85 && m - f > 45) return 'contraluz';
    const cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, gr = rostos.length > 1;
    if (alvo && !gr) { // foto fantasma: guia até a mesma posição e tamanho da referência
      const k = r.h / alvo.h, dx = cx - (alvo.x + alvo.w / 2), dy = cy - (alvo.y + alvo.h / 2);
      if (k < .8) return k > .6 && zoom < 1.9 ? 'zoom+' : 'andar+'; if (k > 1.25) return zoom > 1.1 ? 'zoom-' : 'andar-';
      if (Math.abs(dx) > .06) return lado(dx); if (Math.abs(dy) > .06) return dy > 0 ? 'baixo' : 'cima'; return 'ok';
    }
    if (gr && (x0 < .03 || x1 > .97)) return zoom > 1.1 ? 'zoom-' : 'andar-';
    if (r.h > .5) return zoom > 1.1 ? 'zoom-' : 'andar-';
    if (!gr && r.h < .075) return 'andar+'; if (!gr && r.h < .125) return zoom < 1.9 ? 'zoom+' : 'andar+';
    const ax = gr ? .5 : [1 / 3, .5, 2 / 3].reduce((a, b) => Math.abs(b - cx) < Math.abs(a - cx) ? b : a);
    if (Math.abs(cx - ax) > .09) return lado(cx - ax);
    if (y0 < .05) return 'cima'; if (cy > .56) return 'baixo';
    return 'ok';
  }
  if (m < 38) return 'luz';
  const a = assunto(l); if (!a) return 'ok';
  if (a.tam > .8) return zoom > 1.1 ? 'zoom-' : 'andar-';
  if (a.tam < .14) return 'andar+'; if (a.tam < .3) return zoom < 1.9 ? 'zoom+' : 'andar+';
  const pt = v => [1 / 3, .5, 2 / 3].reduce((p, q) => Math.abs(q - v) < Math.abs(p - v) ? q : p);
  const dx = a.x - pt(a.x), dy = a.y - pt(a.y); if (Math.abs(dx) > .1) return lado(dx); if (Math.abs(dy) > .1) return dy > 0 ? 'baixo' : 'cima';
  return 'ok';
}
/** Evita que o ícone fique piscando. */
export class Calma {
  constructor() { this.a = null; this.c = null; this.n = 0; this.t = 0; }
  ver(d, t = performance.now()) { if (d === this.c) this.n++; else { this.c = d; this.n = 1; } if (d !== this.a && this.n >= 2 && t - this.t > 800) { this.a = d; this.t = t; } return this.a; }
}
