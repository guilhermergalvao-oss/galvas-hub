// Melhoria por cálculo: soma de fotos, luz, cor, ruído e nitidez. Nada aqui desenha ou deforma conteúdo.
export const tela = (w, h, o) => { const c = document.createElement('canvas'); c.width = Math.round(w); c.height = Math.round(h); c.g = c.getContext('2d', o); return c; };
const LIDA = { willReadFrequently: true };
export const dim = s => [s.videoWidth || s.naturalWidth || s.width, s.videoHeight || s.naturalHeight || s.height];

export function luma(src, w, c) {
  const [sw, sh] = dim(src), h = Math.max(1, Math.round(w * sh / sw));
  if (!c || c.width !== w || c.height !== h) c = tela(w, h, LIDA);
  c.g.drawImage(src, 0, 0, w, h);
  const d = c.g.getImageData(0, 0, w, h).data, y = new Float32Array(w * h);
  for (let i = 0, j = 0; i < y.length; i++, j += 4) y[i] = .299 * d[j] + .587 * d[j + 1] + .114 * d[j + 2];
  return { y, w, h, c, rgba: d };
}

// ---------- alinhamento ----------
function metade(a) {
  const w = a.w >> 1, h = a.h >> 1, y = new Float32Array(w * h);
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) { const k = j * 2 * a.w + i * 2; y[j * w + i] = (a.y[k] + a.y[k + 1] + a.y[k + a.w] + a.y[k + a.w + 1]) / 4; }
  return { y, w, h };
}
export function piramide(l, min = 56) { const p = [l]; while (p[0].w >> 1 >= min && p.length < 6) p.unshift(metade(p[0])); return p; }
function sad(a, b, dx, dy, x0, y0, x1, y1, st) {
  let s = 0, n = 0; const { w, h } = a;
  for (let y = Math.max(y0, -dy); y < Math.min(y1, h - dy); y += st)
    for (let x = Math.max(x0, -dx); x < Math.min(x1, w - dx); x += st) { s += Math.abs(a.y[y * w + x] - b.y[(y + dy) * w + x + dx]); n++; }
  return n ? s / n : 1e9;
}
function busca(a, b, cx, cy, r, box, st) {
  let m = 1e9, bx = cx, by = cy, pior = 0;
  for (let dy = cy - r; dy <= cy + r; dy++) for (let dx = cx - r; dx <= cx + r; dx++) {
    const s = sad(a, b, dx, dy, ...box, st) + .002 * (Math.abs(dx - cx) + Math.abs(dy - cy)); if (s < m) { m = s; bx = dx; by = dy; } if (s < 1e9) pior = Math.max(pior, s);
  }
  return { dx: bx, dy: by, m, pior };
}
function sub(a, b, r, box, st) { // refino menor que 1 pixel
  const f = (x, y) => sad(a, b, x, y, ...box, st), p = (l, c, d) => { const q = l - 2 * c + d; return q > 1e-6 ? Math.max(-.5, Math.min(.5, (l - d) / (2 * q))) : 0; };
  return [r.dx + p(f(r.dx - 1, r.dy), r.m, f(r.dx + 1, r.dy)), r.dy + p(f(r.dx, r.dy - 1), r.m, f(r.dx, r.dy + 1))];
}
// Devolve o deslocamento de b em relação a a, em fração da largura/altura.
export function deslocamento(pa, pb, raio = 6) {
  let r = { dx: 0, dy: 0 };
  pa.forEach((a, i) => { const b = pb[i], st = Math.max(1, Math.round(Math.sqrt(a.w * a.h / 9000)));
    r = busca(a, b, i ? r.dx * 2 : 0, i ? r.dy * 2 : 0, i ? 2 : raio, [0, 0, a.w, a.h], st); });
  const a = pa.at(-1), st = Math.max(1, Math.round(Math.sqrt(a.w * a.h / 9000))), [x, y] = sub(a, pb.at(-1), r, [0, 0, a.w, a.h], st);
  return { x: x / a.w, y: y / a.h, dx: r.dx, dy: r.dy };
}
const G = 5;
function grade(pa, pb) {
  const g = deslocamento(pa, pb), a = pa.at(-1), b = pb.at(-1), out = new Float32Array(G * G * 2);
  const tw = a.w / G, th = a.h / G;
  for (let j = 0; j < G; j++) for (let i = 0; i < G; i++) {
    const cx = (i + .5) * tw, cy = (j + .5) * th, box = [Math.max(0, cx - tw * .7 | 0), Math.max(0, cy - th * .7 | 0), Math.min(a.w, cx + tw * .7 | 0), Math.min(a.h, cy + th * .7 | 0)];
    const r = busca(a, b, g.dx, g.dy, 4, box, 4); let x = g.x, y = g.y;
    if (r.pior - r.m > 2.5) { const s = sub(a, b, r, box, 4); x = s[0] / a.w; y = s[1] / a.h; } // área lisa usa o movimento geral
    out[(j * G + i) * 2] = x; out[(j * G + i) * 2 + 1] = y;
  }
  return out;
}

// ---------- WebGL ----------
const VS = `#version 300 es
in vec2 p; out vec2 uv; void main(){ uv=p*.5+.5; gl_Position=vec4(p,0.,1.); }`;
const FS_SOMA = `#version 300 es
precision highp float; in vec2 uv; out vec4 o;
uniform sampler2D ref, frm; uniform vec2 off[${G * G}]; uniform float sigma; uniform vec2 px;
vec2 desloc(vec2 u){ vec2 g=clamp(u*${G}.-.5,0.,${G - 1}.); ivec2 i=min(ivec2(g),ivec2(${G - 2})); vec2 f=g-vec2(i);
 int k=i.y*${G}+i.x; return mix(mix(off[k],off[k+1],f.x),mix(off[k+${G}],off[k+${G + 1}],f.x),f.y); }
void main(){ vec2 u=vec2(uv.x,1.-uv.y); vec2 v=u+desloc(u); vec3 c=texture(frm,v).rgb;
 vec3 d=vec3(0.); for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){ vec2 e=vec2(x,y)*px*1.5; d+=texture(frm,v+e).rgb-texture(ref,u+e).rgb; }
 float m=length(d/9.); float w=1.-smoothstep(sigma*.9+.012,sigma*2.2+.05,m);
 if(v.x<0.||v.y<0.||v.x>1.||v.y>1.) w=0.;
 o=vec4(c*w,w); }`;
const FS_DIV = `#version 300 es
precision highp float; in vec2 uv; out vec4 o; uniform sampler2D ref, acc;
void main(){ vec4 a=texture(acc,uv); vec3 r=texture(ref,vec2(uv.x,1.-uv.y)).rgb; o=vec4((a.rgb+r)/(a.a+1.),1.); }`;
const FS_FIM = `#version 300 es
precision highp float; in vec2 uv; out vec4 o;
uniform sampler2D img, base, ant; uniform vec2 px, desl; uniform float corte, sigma, nitidez, preto, branco, gama, sombra, vibra, contraste, tempo;
uniform vec3 wb; uniform vec4 rosto[6]; uniform int nr;
float L(vec3 c){ return dot(c,vec3(.299,.587,.114)); }
void main(){
 vec2 t=vec2(uv.x,1.-uv.y); vec2 u=(t-.5)*corte+.5+desl; vec3 c=texture(img,u).rgb; float lc=L(c);
 float r=0.; for(int i=0;i<nr;i++){ vec2 q=(u-rosto[i].xy)/rosto[i].zw; r=max(r,1.-smoothstep(.75,1.25,length(q))); }
 float s2=max(sigma*sigma*5.,1e-5)*mix(1.,.45,r); vec3 sm=vec3(0.); float sw=0.; vec3 bl=vec3(0.);float bw=0.;
 for(int y=-2;y<=2;y++)for(int x=-2;x<=2;x++){ vec2 e=vec2(x,y); vec3 k=texture(img,u+e*px).rgb; vec3 d=k-c;
  float g=exp(-dot(e,e)/4.5); float w=g*exp(-dot(d,d)/s2); sm+=k*w; sw+=w; bl+=k*g; bw+=g; }
 sm/=sw; bl/=bw; float luz=mix(L(sm),lc,.25);
 vec3 cor=sm+(luz-L(sm));
 float det=lc-L(bl); float lim=sigma*1.6; det=sign(det)*max(abs(det)-lim,0.); det=clamp(det,-.09,.09);
 cor+=det*nitidez*mix(1.,.3,r);
 cor*=wb; cor=clamp((cor-preto)/(branco-preto),0.,1.);
 float b=texture(base,u).r; float g=1.+sombra*(1.-smoothstep(.05,.55,b));
 float l=max(L(cor),1e-4); float n=pow(l,gama); n=1.-pow(1.-min(n,1.),mix(1.,g,1.-n)); n=mix(n,n*n*(3.-2.*n),contraste*mix(1.,.35,r));
 cor*=n/l; float mx=max(cor.r,max(cor.g,cor.b)); if(mx>1.) cor=mix(vec3(n),cor,(1.-n)/max(mx-n,1e-4));
 float sat=max(cor.r,max(cor.g,cor.b))-min(cor.r,min(cor.g,cor.b)); float pele=smoothstep(0.,.08,cor.r-cor.g)*smoothstep(-.02,.06,cor.g-cor.b);
 cor=mix(vec3(L(cor)),cor,1.+vibra*(1.-sat)*(1.-.75*max(pele,r)));
 if(tempo>0.){ vec3 a=texture(ant,uv).rgb; float d=length(a-cor); cor=mix(cor,a,tempo*(1.-smoothstep(.03,.12,d))); }
 o=vec4(clamp(cor,0.,1.),1.); }`;

// vídeo: 9 leituras por pixel em vez de 25, para acompanhar em celular simples
const FS_LEVE = FS_FIM.replaceAll('=-2;y<=2', '=-1;y<=1').replaceAll('=-2;x<=2', '=-1;x<=1').replace('u+e*px', 'u+e*px*1.3');

export class Motor {
  constructor() {
    this.c = document.createElement('canvas');
    const g = this.g = this.c.getContext('webgl2', { preserveDrawingBuffer: true, antialias: false, alpha: false });
    if (!g) throw Error('WebGL2 indisponível');
    this.flut = !!g.getExtension('EXT_color_buffer_float') || !!g.getExtension('EXT_color_buffer_half_float');
    g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer()); g.bufferData(g.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), g.STATIC_DRAW);
    g.enableVertexAttribArray(0); g.vertexAttribPointer(0, 2, g.FLOAT, false, 0, 0);
    this.pr = {}; this.tx = {};
  }
  prog(k, fs) {
    const g = this.g; if (this.pr[k]) { g.useProgram(this.pr[k].p); return this.pr[k].u; }
    const p = g.createProgram();
    for (const [t, s] of [[g.VERTEX_SHADER, VS], [g.FRAGMENT_SHADER, fs]]) { const x = g.createShader(t); g.shaderSource(x, s); g.compileShader(x); if (!g.getShaderParameter(x, g.COMPILE_STATUS)) throw Error(g.getShaderInfoLog(x)); g.attachShader(p, x); }
    g.bindAttribLocation(p, 0, 'p'); g.linkProgram(p); if (!g.getProgramParameter(p, g.LINK_STATUS)) throw Error(g.getProgramInfoLog(p));
    const cache = {}; const u = n => n in cache ? cache[n] : cache[n] = g.getUniformLocation(p, n);
    this.pr[k] = { p, u }; g.useProgram(p); return u;
  }
  tex(n, un, src, w, h, meio, rgb) {
    const g = this.g; let t = this.tx[n]; if (!t) t = this.tx[n] = g.createTexture();
    g.activeTexture(g.TEXTURE0 + un); g.bindTexture(g.TEXTURE_2D, t);
    for (const [a, b] of [[g.TEXTURE_MIN_FILTER, g.LINEAR], [g.TEXTURE_MAG_FILTER, g.LINEAR], [g.TEXTURE_WRAP_S, g.CLAMP_TO_EDGE], [g.TEXTURE_WRAP_T, g.CLAMP_TO_EDGE]]) g.texParameteri(g.TEXTURE_2D, a, b);
    if (src) g.texImage2D(g.TEXTURE_2D, 0, g.RGBA, g.RGBA, g.UNSIGNED_BYTE, src);
    else if (w && rgb) g.texImage2D(g.TEXTURE_2D, 0, g.RGB, w, h, 0, g.RGB, g.UNSIGNED_BYTE, null);
    else if (w) g.texImage2D(g.TEXTURE_2D, 0, meio ? g.RGBA16F : g.RGBA, w, h, 0, g.RGBA, meio ? g.HALF_FLOAT : g.UNSIGNED_BYTE, null);
    return t;
  }
  tam(w, h) { if (this.c.width !== w || this.c.height !== h) { this.c.width = w; this.c.height = h; } this.g.viewport(0, 0, w, h); }
  soltar(...ns) { for (const n of ns) if (this.tx[n]) { this.g.deleteTexture(this.tx[n]); delete this.tx[n]; } }

  /** Soma quadros alinhados em cima da referência; o que se mexeu é ignorado, então não cria fantasma. */
  somar(quadros, ref) {
    const g = this.g, [w, h] = dim(quadros[ref]); if (!this.flut) return quadros[ref];
    const pir = quadros.map(q => piramide(luma(q, Math.min(960, w))));
    const sg = ruido(quadros[ref]);
    this.tam(w, h); this.tex('ref', 0, quadros[ref]); const acc = this.tex('acc', 2, null, w, h, true);
    const fb = this.fb ||= g.createFramebuffer(); g.bindFramebuffer(g.FRAMEBUFFER, fb); g.framebufferTexture2D(g.FRAMEBUFFER, g.COLOR_ATTACHMENT0, g.TEXTURE_2D, acc, 0);
    if (g.checkFramebufferStatus(g.FRAMEBUFFER) !== g.FRAMEBUFFER_COMPLETE) { g.bindFramebuffer(g.FRAMEBUFFER, null); return quadros[ref]; }
    g.clearColor(0, 0, 0, 0); g.clear(g.COLOR_BUFFER_BIT); g.enable(g.BLEND); g.blendFunc(g.ONE, g.ONE);
    const u = this.prog('soma', FS_SOMA); g.uniform1i(u('ref'), 0); g.uniform1i(u('frm'), 1); g.uniform1f(u('sigma'), sg); g.uniform2f(u('px'), 1 / w, 1 / h);
    g.activeTexture(g.TEXTURE2); g.bindTexture(g.TEXTURE_2D, null);
    quadros.forEach((q, i) => { if (i === ref) return; this.tex('frm', 1, q); g.uniform2fv(u('off[0]'), grade(pir[ref], pir[i])); g.drawArrays(g.TRIANGLES, 0, 3); });
    g.disable(g.BLEND); g.bindFramebuffer(g.FRAMEBUFFER, null);
    const v = this.prog('div', FS_DIV); g.uniform1i(v('ref'), 0); g.uniform1i(v('acc'), 2);
    g.activeTexture(g.TEXTURE2); g.bindTexture(g.TEXTURE_2D, acc); g.drawArrays(g.TRIANGLES, 0, 3);
    const out = tela(w, h); out.g.drawImage(this.c, 0, 0); this.soltar('ref', 'frm', 'acc'); return out;
  }

  aplicar(src, a, rostos = [], o = {}) {
    const g = this.g, [w, h] = dim(src), W = o.w || w, H = o.h || h; this.tam(W, H);
    const u = o.leve ? this.prog('leve', FS_LEVE) : this.prog('fim', FS_FIM); this.tex('img', 0, src); this.tex('base', 1, a.base);
    g.uniform1i(u('img'), 0); g.uniform1i(u('base'), 1); g.uniform1i(u('ant'), 2);
    if (o.tempo && !this.tx.ant) { this.tex('ant', 2, null, W, H, false, true); o = { ...o, tempo: 0, guarda: true }; }
    else { g.activeTexture(g.TEXTURE2); g.bindTexture(g.TEXTURE_2D, this.tx.ant || this.tex('nulo', 2, null, 1, 1)); }
    g.uniform2f(u('px'), 1 / w, 1 / h); g.uniform2f(u('desl'), ...(o.desl || [0, 0])); g.uniform1f(u('corte'), o.corte || 1); g.uniform1f(u('tempo'), o.tempo || 0);
    for (const k of ['sigma', 'nitidez', 'preto', 'branco', 'gama', 'sombra', 'vibra', 'contraste']) g.uniform1f(u(k), a[k]);
    g.uniform3fv(u('wb'), a.wb); const f = new Float32Array(24); rostos.slice(0, 6).forEach((r, i) => f.set([r.x + r.w / 2, r.y + r.h / 2 - r.h * .08, r.w * .75, r.h * .85], i * 4));
    g.uniform4fv(u('rosto[0]'), f); g.uniform1i(u('nr'), Math.min(6, rostos.length)); g.drawArrays(g.TRIANGLES, 0, 3);
    if (o.tempo || o.guarda) { g.activeTexture(g.TEXTURE2); g.bindTexture(g.TEXTURE_2D, this.tx.ant); g.copyTexSubImage2D(g.TEXTURE_2D, 0, 0, 0, 0, 0, W, H); }
    return this.c;
  }
}

// ---------- análise ----------
export function ruido(src) { // desvio do ruído medido em pedaços lisos, no tamanho real
  const [w, h] = dim(src), n = Math.min(384, w, h), c = tela(n, n, LIDA); c.g.drawImage(src, (w - n) / 2, (h - n) / 2, n, n, 0, 0, n, n);
  const d = c.g.getImageData(0, 0, n, n).data, y = (i, j) => d[(j * n + i) * 4 + 1], bl = [];
  for (let by = 1; by + 13 < n; by += 12) for (let bx = 1; bx + 13 < n; bx += 12) { let s = 0;
    for (let j = 0; j < 12; j++) for (let i = 0; i < 12; i++) { const X = bx + i, Y = by + j; s += Math.abs(y(X - 1, Y - 1) + y(X + 1, Y - 1) + y(X - 1, Y + 1) + y(X + 1, Y + 1) - 2 * (y(X - 1, Y) + y(X + 1, Y) + y(X, Y - 1) + y(X, Y + 1)) + 4 * y(X, Y)); }
    bl.push(s / 144 * 1.2533 / 6); }
  bl.sort((a, b) => a - b); return Math.min(.09, (bl[bl.length >> 2] || 0) / 255);
}
const cl = (x, a, b) => Math.max(a, Math.min(b, x));
export function ajustes(src, sigma) {
  const l = luma(src, 160), n = l.y.length, hist = new Uint32Array(256); let R = 0, Gs = 0, B = 0, k = 0;
  for (let i = 0; i < n; i++) { hist[l.y[i] | 0]++; const r = l.rgba[i * 4], g = l.rgba[i * 4 + 1], b = l.rgba[i * 4 + 2], mx = Math.max(r, g, b), mn = Math.min(r, g, b); if (mx > 25 && mx < 245 && mx - mn < mx * .3) { R += r; Gs += g; B += b; k++; } }
  const pct = q => { let s = 0; for (let i = 0; i < 256; i++) { s += hist[i]; if (s >= n * q) return i / 255; } return 1; };
  const p = pct(.005), w = pct(.995), med = pct(.5);
  const preto = Math.min(p, .07) * .85, branco = Math.max(w, .74), m = cl((med - preto) / (branco - preto), .02, .98);
  const alvo = med < .16 ? .34 : .44, gama = cl(Math.log(m < alvo ? alvo : Math.max(alvo, m - .06)) / Math.log(m), .55, 1.06);
  const wb = [1, 1, 1]; if (k > n * .08) { const f = (c, z) => cl(1 + (z / c - 1) * .45, .92, 1.08); wb[0] = f(R, Gs); wb[2] = f(B, Gs); }
  const base = tela(28, Math.max(8, Math.round(28 * l.h / l.w))); base.g.filter = 'blur(1.2px) grayscale(1)'; base.g.drawImage(l.c, 0, 0, base.width, base.height);
  sigma ??= ruido(src);
  return { sigma: Math.max(.004, sigma), nitidez: cl(1.15 - sigma * 14, .35, 1.15), preto, branco, gama, sombra: cl((.5 - med) * 1.1, .05, .45), vibra: med < .2 ? .05 : .2, contraste: .16, wb, base, med };
}
export function medirNitidez(src, caixa) { // energia de borda / contraste: cai muito quando a foto borra
  const l = luma(src, 640); let x0 = 1, y0 = 1, x1 = l.w - 1, y1 = l.h - 1;
  if (caixa) { x0 = cl(caixa.x * l.w | 0, 1, l.w - 9); y0 = cl(caixa.y * l.h | 0, 1, l.h - 9); x1 = cl((caixa.x + caixa.w) * l.w | 0, x0 + 8, l.w - 1); y1 = cl((caixa.y + caixa.h) * l.h | 0, y0 + 8, l.h - 1); }
  const B = 32, v = []; // os melhores blocos: fundo desfocado não conta contra a foto
  for (let by = y0; by < y1; by += B) for (let bx = x0; bx < x1; bx += B) { let s = 0, m = 0, q = 0, n = 0;
    for (let y = by; y < Math.min(by + B, y1); y++) for (let x = bx; x < Math.min(bx + B, x1); x++) { const i = y * l.w + x, c = l.y[i], e = l.y[i - 1] + l.y[i + 1] + l.y[i - l.w] + l.y[i + l.w] - 4 * c; s += e * e; m += c; q += c * c; n++; }
    const vr = q / n - (m / n) ** 2; if (n > 60 && vr > 60) v.push(s / n / vr); }
  if (!v.length) return .5; v.sort((a, b) => b - a); return v[Math.floor(v.length * .2)];
}
export function impressao(src) { const l = luma(tela2(src, 9, 8), 9); let s = ''; for (let y = 0; y < 8; y++) { let b = 0; for (let x = 0; x < 8; x++) b = b << 1 | (l.y[y * 9 + x] > l.y[y * 9 + x + 1] ? 1 : 0); s += b.toString(16).padStart(2, '0'); } return s; }
const tela2 = (src, w, h) => { const m = tela(72, 64); m.g.drawImage(src, 0, 0, 72, 64); const c = tela(w, h); c.g.imageSmoothingQuality = 'high'; c.g.drawImage(m, 0, 0, w, h); return c; };
export const distancia = (a, b) => { let n = 0; for (let i = 0; i < 16; i++) { let x = parseInt(a[i], 16) ^ parseInt(b[i], 16); while (x) { n += x & 1; x >>= 1; } } return n; };

export function nota(img, rostos, torto = 0) {
  const l = luma(img, 160), n = l.y.length; let s = 0, esc = 0, est = 0; for (const v of l.y) { s += v; if (v < 12) esc++; if (v > 249) est++; }
  const m = s / n, r = rostos[0], nit = medirNitidez(img, r && r.h > .12 ? r : null), p = [];
  const tremida = nit < .035;
  p.push([cl((.11 - nit) / .11, 0, 1) * 45, tremida ? 'saiu tremida' : 'um pouco sem nitidez']);
  p.push([cl((75 - m) / 60, 0, 1) * 28, 'está escura']); p.push([cl((m - 185) / 50, 0, 1) * 25 + cl(est / n - .12, 0, .3) * 60, 'tem parte clara demais']);
  p.push([cl(esc / n - .35, 0, .4) * 45, 'tem sombra pesada']); p.push([cl(Math.abs(torto) - 6, 0, 12) * 1.6, 'está torta']);
  if (r) { const X = r.x + r.w / 2, d = Math.min(...[1 / 3, .5, 2 / 3].map(t => Math.abs(X - t))); p.push([cl(d - .06, 0, .3) * 90, 'o rosto ficou no canto']); if (r.y < .02) p.push([12, 'cortou a cabeça']);
    let a = 0, k = 0; for (let y = Math.max(0, r.y * l.h | 0); y < Math.min(l.h, (r.y + r.h) * l.h); y++) for (let x = Math.max(0, r.x * l.w | 0); x < Math.min(l.w, (r.x + r.w) * l.w); x++) { a += l.y[y * l.w + x]; k++; } if (k) p.push([cl((m - a / k - 25) / 60, 0, 1) * 22, 'o rosto está contra a luz']); }
  p.sort((a, b) => b[0] - a[0]); const v = Math.round(cl(100 - p.reduce((t, q) => t + q[0], 0), 5, 100));
  return { v, por: p[0][0] >= 4 ? p[0][1] : 'luz, foco e enquadramento bons', tremida };
}
