const $ = s => document.querySelector(s);
const fileInput = $('#fileInput'), drop = $('#dropzone'), fileList = $('#fileList');
const transcript = $('#transcript'), ocrBtn = $('#ocrBtn');
let files = [], pills = [], activeIndex = -1, loadingIndex = -1;
let activeAudio = null, activeAudioUrl = null, pendingRequest = null;
const DRAFT_KEY = 'margine.transcript.v1';

function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.add('show');
  clearTimeout(toast.timer); toast.timer = setTimeout(() => t.classList.remove('show'), 3200);
}
function formatSize(n) { return n < 1048576 ? `${Math.max(1, Math.round(n / 1024))} KB` : `${(n / 1048576).toFixed(1)} MB`; }
function renderFiles() {
  fileList.querySelectorAll('img.thumb').forEach(im => { if (im.src.startsWith('blob:')) URL.revokeObjectURL(im.src); });
  fileList.innerHTML = '';
  files.forEach((f, i) => {
    const row = document.createElement('div'); row.className = 'file-row';
    const im = document.createElement('img'); im.className = 'thumb'; im.src = URL.createObjectURL(f); im.alt = 'Anteprima';
    const meta = document.createElement('div'); meta.className = 'file-meta';
    const name = document.createElement('div'); name.className = 'file-name'; name.textContent = f.name;
    const size = document.createElement('div'); size.className = 'file-size'; size.textContent = formatSize(f.size);
    meta.append(name, size);
    const rm = document.createElement('button'); rm.className = 'remove'; rm.textContent = '×'; rm.title = 'Rimuovi foto';
    rm.onclick = () => { files.splice(i, 1); renderFiles(); };
    row.append(im, meta, rm); fileList.append(row);
  });
  ocrBtn.disabled = !files.length;
}
function addFiles(list) {
  const allowed = ['image/jpeg', 'image/png', 'image/webp'];
  const incoming = [...list];
  const accepted = incoming.filter(f => allowed.includes(f.type));
  if (accepted.length < incoming.length) toast('Alcuni file ignorati: usa foto JPG, PNG o WEBP.');
  if (!accepted.length) { toast('Seleziona una foto JPG, PNG o WEBP.'); return; }
  files = [...files, ...accepted]; renderFiles();
}
$('#chooseBtn').onclick = () => fileInput.click();
drop.addEventListener('click', e => { if (e.target.id !== 'chooseBtn') fileInput.click(); });
fileInput.onchange = () => { addFiles(fileInput.files); fileInput.value = ''; };
['dragenter', 'dragover'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.add('over'); }));
['dragleave', 'drop'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.remove('over'); }));
drop.addEventListener('drop', e => addFiles(e.dataTransfer.files));

function updateCount() {
  const n = transcript.value.trim().split(/\s+/).filter(Boolean).length;
  $('#wordCount').textContent = `${n} ${n === 1 ? 'parola' : 'parole'}`;
}
function saveDraft() {
  try { localStorage.setItem(DRAFT_KEY, transcript.value); $('#saveStatus').textContent = 'Salvato su questo dispositivo'; }
  catch { $('#saveStatus').textContent = 'Salvataggio locale non disponibile'; }
}
try { transcript.value = localStorage.getItem(DRAFT_KEY) || ''; } catch { }
updateCount();
transcript.addEventListener('input', () => { updateCount(); saveDraft(); });
function fileToBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(',')[1]);
    reader.onerror = () => reject(new Error('Non riesco ad aprire questa foto.'));
    reader.readAsDataURL(file);
  });
}
async function api(path, payload, signal) {
  const response = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload), signal });
  let result = {}; try { result = await response.json(); } catch { }
  if (!response.ok) throw new Error(result.error || 'Errore di comunicazione con Gemini.');
  return result;
}
async function runOcr() {
  if (!files.length) return;
  const queue = [...files];
  ocrBtn.disabled = true; $('#progressWrap').style.display = 'block';
  let combined = transcript.value.trim();
  try {
    for (let i = 0; i < queue.length; i++) {
      const f = queue[i];
      if (f.size > 16 * 1024 * 1024) throw new Error(`La foto “${f.name}” supera 16 MB. Riduci la dimensione e riprova.`);
      $('#progressText').textContent = `Gemini legge la foto ${i + 1} di ${queue.length}…`;
      $('#progressPct').textContent = `${Math.round(i / queue.length * 100)}%`;
      $('#progressBar').style.width = `${Math.round(i / queue.length * 100)}%`;
      const result = await api('/api/ocr', { mimeType: f.type, data: await fileToBase64(f) });
      if (result.text) combined += (combined ? '\n\n' : '') + result.text;
      transcript.value = combined; updateCount();
      $('#progressPct').textContent = `${Math.round((i + 1) / queue.length * 100)}%`;
      $('#progressBar').style.width = `${Math.round((i + 1) / queue.length * 100)}%`;
    }
    toast('Trascrizione Gemini pronta: controlla i nomi e le parole poco leggibili.');
  } catch (err) { toast(err.message || 'Non sono riuscito a leggere le foto.'); }
  finally { ocrBtn.disabled = !files.length; setTimeout(() => { $('#progressWrap').style.display = 'none'; }, 900); }
}
ocrBtn.onclick = runOcr;

function splitIntoChunks(text, max) {
  const paras = text.split(/\n+/).map(x => x.trim()).filter(Boolean); let chunks = [], buf = '';
  for (const p of paras) {
    if (p.length > max) {
      if (buf) { chunks.push(buf); buf = ''; }
      const sentences = p.match(/[^.!?]+[.!?]+|[^.!?]+$/g) || [p];
      for (const s0 of sentences) {
        const s = s0.trim(); if (buf && buf.length + s.length + 1 > max) { chunks.push(buf); buf = ''; }
        if (s.length > max) { for (let i = 0; i < s.length; i += max) chunks.push(s.slice(i, i + max)); }
        else buf += (buf ? ' ' : '') + s;
      }
    } else if (buf && buf.length + p.length + 1 > max) { chunks.push(buf); buf = p; }
    else buf += (buf ? '\n' : '') + p;
  }
  if (buf) chunks.push(buf); return chunks;
}
function clearCurrentAudio() {
  if (pendingRequest) { pendingRequest.abort(); pendingRequest = null; }
  if (activeAudio) { activeAudio.pause(); activeAudio.removeAttribute('src'); activeAudio.load(); activeAudio = null; }
  if (activeAudioUrl) { URL.revokeObjectURL(activeAudioUrl); activeAudioUrl = null; }
  activeIndex = -1; loadingIndex = -1;
}
function stopPill(i) { if (i === activeIndex || i === loadingIndex) { clearCurrentAudio(); renderPills(); } }
function renderPills() {
  const list = $('#pillList'); list.innerHTML = '';
  if (!pills.length) { list.innerHTML = '<div class="empty">Le pillole che crei appariranno qui.<br>Premi play per ascoltarle.</div>'; return; }
  pills.forEach((p, i) => {
    const row = document.createElement('div'); row.className = 'pill' + (i === activeIndex ? ' pill-playing' : '');
    const play = document.createElement('button'); play.className = 'play'; play.textContent = loadingIndex === i ? '…' : '▶';
    play.setAttribute('aria-label', loadingIndex === i ? 'Generazione audio in corso' : `Riproduci ${p.title}`);
    play.disabled = loadingIndex === i; play.onclick = () => playPill(i);
    const info = document.createElement('div');
    const title = document.createElement('div'); title.className = 'pill-title'; title.textContent = p.title;
    const sub = document.createElement('div'); sub.className = 'pill-sub' + (loadingIndex === i ? ' loading' : '');
    sub.textContent = loadingIndex === i ? 'Gemini sta preparando la voce…' : `${p.words} parole · circa ${p.minutes} min`;
    info.append(title, sub);
    const actions = document.createElement('div'); actions.className = 'pill-actions';
    const time = document.createElement('span'); time.className = 'pill-time'; time.textContent = String(i + 1).padStart(2, '0');
    const stop = document.createElement('button'); stop.className = 'stop-btn'; stop.textContent = '■ Stop';
    stop.title = 'Ferma questa pillola'; stop.disabled = !(i === activeIndex || i === loadingIndex); stop.onclick = () => stopPill(i);
    actions.append(time, stop); row.append(play, info, actions); list.append(row);
  });
}
async function playPill(i) {
  clearCurrentAudio(); const controller = new AbortController(); pendingRequest = controller; loadingIndex = i; renderPills();
  try {
    const result = await api('/api/tts', { text: pills[i].body, voice: $('#voiceSelect').value }, controller.signal);
    if (controller.signal.aborted) return;
    const binary = atob(result.data), bytes = new Uint8Array(binary.length);
    for (let n = 0; n < binary.length; n++) bytes[n] = binary.charCodeAt(n);
    activeAudioUrl = URL.createObjectURL(new Blob([bytes], { type: result.mimeType || 'audio/wav' }));
    activeAudio = new Audio(activeAudioUrl); activeIndex = i; loadingIndex = -1; pendingRequest = null;
    activeAudio.onended = () => { clearCurrentAudio(); renderPills(); };
    activeAudio.onerror = () => { clearCurrentAudio(); renderPills(); toast('Non riesco a riprodurre questo audio.'); };
    renderPills(); await activeAudio.play();
  } catch (err) {
    if (err.name === 'AbortError') return;
    clearCurrentAudio(); renderPills(); toast(err.message || 'Errore durante la generazione della voce.');
  }
}
$('#makeBtn').onclick = () => {
  const text = transcript.value.trim();
  if (!text) { toast('Prima carica una foto o inserisci del testo.'); transcript.focus(); return; }
  clearCurrentAudio();
  const chunks = splitIntoChunks(text, Number($('#chunkSize').value));
  pills = chunks.map((body, i) => {
    const first = body.split(/[.!?\n]/)[0].trim(), words = body.split(/\s+/).filter(Boolean).length;
    return { body, title: `Pillola ${String(i + 1).padStart(2, '0')} · ${first ? first.slice(0, 40) + (first.length > 40 ? '…' : '') : 'Appunti'}`, words, minutes: Math.max(1, Math.ceil(words / 145)) };
  });
  renderPills(); toast(`${pills.length} ${pills.length === 1 ? 'pillola creata' : 'pillole create'} · premi play per generare e ascoltare.`);
};
$('#downloadBtn').onclick = () => {
  const text = transcript.value.trim();
  if (!text) { toast('Non c’è ancora una trascrizione da scaricare.'); return; }
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
  const link = document.createElement('a'); link.href = url; link.download = 'i-miei-appunti.txt';
  document.body.append(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000);
};
