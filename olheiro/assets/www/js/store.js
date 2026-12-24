// Galeria: arquivos no armazenamento privado do app (ou IndexedDB quando roda no navegador).
const N = window.Nativo;
let db;
const idb = () => db ||= new Promise((ok, no) => {
  const r = indexedDB.open('olheiro', 1);
  r.onupgradeneeded = () => r.result.createObjectStore('f');
  r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
});
const tx = async (m, fn) => { const d = await idb(); return new Promise((ok, no) => {
  const r = fn(d.transaction('f', m).objectStore('f')); r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); }); };
const b64 = blob => new Promise((ok, no) => { const r = new FileReader();
  r.onload = () => ok(r.result.slice(r.result.indexOf(',') + 1)); r.onerror = () => no(r.error); r.readAsDataURL(blob); });

export let itens = [];
const urls = new Map();

export async function abrir() {
  try { itens = N ? JSON.parse(N.lerIndice()) : (await tx('readonly', s => s.get('indice'))) || []; } catch { itens = []; }
  return itens;
}
export async function salvarIndice() {
  if (N) { if (!N.gravarIndice(JSON.stringify(itens))) throw Error('Sem espaço para salvar'); }
  else await tx('readwrite', s => s.put(JSON.parse(JSON.stringify(itens)), 'indice'));
}
export async function gravar(nome, blob) {
  if (!N) { await tx('readwrite', s => s.put(blob, nome)); return; }
  const P = 3 * 170000; // múltiplo de 3: cada pedaço vira base64 sem sobra
  for (let i = 0; i < blob.size || i === 0; i += P)
    if (!N.gravar(nome, await b64(blob.slice(i, i + P)), i === 0)) throw Error('Sem espaço para salvar');
}
export async function url(nome) {
  if (N) return '/media/' + nome;
  if (!urls.has(nome)) { const b = await tx('readonly', s => s.get(nome)); if (!b) throw Error('Arquivo não encontrado'); urls.set(nome, URL.createObjectURL(b)); }
  return urls.get(nome);
}
export async function imagem(nome) {
  const im = new Image(); im.src = await url(nome); await im.decode(); return im;
}
export async function adicionar(it) { itens.unshift(it); await salvarIndice(); }
export async function apagar(it) {
  itens = itens.filter(x => x !== it); await salvarIndice();
  for (const n of new Set([it.arq, it.orig, it.mini, ...(it.slides || [])])) if (n) {
    if (N) N.apagar(n); else { await tx('readwrite', s => s.delete(n)); if (urls.has(n)) { URL.revokeObjectURL(urls.get(n)); urls.delete(n); } }
  }
}
export async function finalizarVideo(nome, giro) { return N ? N.finalizarVideo(nome, giro) : nome; }
export async function noCelular(nomes) {
  if (N) return nomes.every(n => N.salvarNoCelular(n));
  for (const n of nomes) { const a = document.createElement('a'); a.href = await url(n); a.download = n; a.click(); }
  return true;
}
export async function compartilhar(nomes) {
  if (N) { N.compartilhar(JSON.stringify(nomes)); return; }
  await noCelular(nomes);
}
export const novoId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 5);
export const paraBlob = (c, tipo = 'image/jpeg', q = .93) => new Promise((ok, no) => c.toBlob(b => b ? ok(b) : no(Error('Falha ao gerar a imagem')), tipo, q));
