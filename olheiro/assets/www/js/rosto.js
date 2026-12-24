// IA usada só para ENXERGAR (onde está o rosto / a pessoa). Ela nunca gera nem altera pixels da foto.
const script = s => new Promise((ok, no) => { const e = document.createElement('script'); e.src = s; e.onload = ok; e.onerror = () => no(Error(s)); document.head.append(e); });
const limite = (p, ms) => Promise.race([p, new Promise((_, no) => setTimeout(() => no(Error('tempo')), ms))]);
const cria = (arq, Nome, pasta, op) => {
  let pr, fila = Promise.resolve(), res, falhas = 0;
  const ini = () => pr ||= (async () => { await script(arq); const d = new window[Nome]({ locateFile: f => pasta + f }); d.setOptions(op); d.onResults(r => res = r); return d; })();
  return (img, ler) => { const v = fila.then(async () => {
    if (falhas > 2) return null;
    try { const d = await limite(ini(), 20000); res = null; await limite(d.send({ image: img }), 15000); falhas = 0; return res && ler(res); } catch (e) { falhas++; console.warn('visão', e.message || e); return null; }
  }); fila = v; return v; };
};
const face = cria('mp/face/face_detection.js', 'FaceDetection', 'mp/face/', { selfieMode: false, model: 'short', minDetectionConfidence: .6 });
const seg = cria('mp/seg/selfie_segmentation.js', 'SelfieSegmentation', 'mp/seg/', { selfieMode: false, modelSelection: 0 });

export const rostos = async img => (await face(img, r => r.detections.map(d => { const b = d.boundingBox; return { x: b.xCenter - b.width / 2, y: b.yCenter - b.height / 2, w: b.width, h: b.height }; })
  .filter(b => b.w > .015).sort((a, b) => b.w * b.h - a.w * a.h))) || [];
/** Máscara da pessoa (canvas pequeno com alfa) ou null. */
export const pessoa = img => seg(img, r => { const m = r.segmentationMask, c = document.createElement('canvas'); c.width = 256; c.height = 256; const g = c.getContext('2d', { willReadFrequently: true }); g.drawImage(m, 0, 0, 256, 256);
  const d = g.getImageData(0, 0, 256, 256), a = d.data; const usaA = (() => { let mn = 255; for (let i = 3; i < a.length; i += 40) mn = Math.min(mn, a[i]); return mn < 250; })(); let s = 0;
  for (let i = 0; i < a.length; i += 4) { let v = usaA ? a[i + 3] : a[i]; v = Math.max(0, Math.min(1, (v / 255 - .35) / .4)); v = v * v * (3 - 2 * v); a[i] = a[i + 1] = a[i + 2] = 255; a[i + 3] = v * 255; s += v; }
  g.putImageData(d, 0, 0); return { c, area: s / 65536 }; });
