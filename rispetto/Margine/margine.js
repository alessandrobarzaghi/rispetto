// =============================================================================
// margine.js - la parte "viva" della pagina (gira nel browser)
//
// Cosa fa, in ordine:
//   1. Gestisce il caricamento delle foto (bottone o trascinamento) e la lista dei file.
//   2. Manda ogni foto al server locale (/api/ocr), che la fa trascrivere a Gemini.
//   3. Taglia il testo in "pillole" brevi e, a richiesta, le trasforma in audio (/api/tts).
//   4. Gestisce i pulsanti Play/Stop di ogni pillola e il download della trascrizione in .txt.
//
// Il browser non parla mai direttamente con Gemini: parla solo con margine_server.py.
// =============================================================================
//
// Scorciatoia: $('#id') al posto di document.querySelector('#id') (non è jQuery).
const $ = s => document.querySelector(s);
// --- Riferimenti agli elementi della pagina (gli id sono definiti in margine.html) ---
// fileInput  = <input type="file"> nascosto, aperto dal bottone "Scegli le foto"
// drop       = riquadro tratteggiato dove si trascinano le foto
// fileList   = elenco delle foto scelte
// transcript = area di testo con la trascrizione
// ocrBtn     = bottone "Leggi le foto"
const fileInput = $('#fileInput'), drop = $('#dropzone'), fileList = $('#fileList');
const transcript = $('#transcript'), ocrBtn = $('#ocrBtn');
// --- Stato dell'app (variabili che cambiano mentre si usa la pagina) ---
// files        -> foto scelte e non ancora lette
// pills        -> pillole create: { body (testo), title, words, minutes }
// activeIndex  -> indice della pillola che sta suonando (-1 = nessuna)
// loadingIndex -> indice della pillola il cui audio è in generazione (-1 = nessuna)
let files = [], pills = [], activeIndex = -1, loadingIndex = -1;
// activeAudio    -> oggetto Audio in riproduzione
// activeAudioUrl -> indirizzo blob: dell'audio, da liberare quando non serve più
// pendingRequest -> AbortController della richiesta TTS in corso (serve per annullarla con Stop)
let activeAudio = null, activeAudioUrl = null, pendingRequest = null;

// --- Messaggi a comparsa (toast) ---
// Mostra un messaggio in basso per circa 3 secondi. L'animazione è nel CSS: qui basta aggiungere/togliere la classe "show".
// Prima di impostare il nuovo timer cancella quello precedente, così due messaggi ravvicinati non si cancellano a vicenda.
function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.add('show');
  clearTimeout(toast.timer); toast.timer = setTimeout(() => t.classList.remove('show'), 3200);
}
// Converte i byte in testo leggibile: sotto 1 MB mostra i KB (minimo 1), altrimenti i MB con un decimale.
function formatSize(n) { return n < 1048576 ? `${Math.max(1, Math.round(n / 1024))} KB` : `${(n / 1048576).toFixed(1)} MB`; }
// --- Elenco delle foto scelte ---
// Ridisegna da zero la lista ogni volta che cambia. Le anteprime usano blob: URL creati con URL.createObjectURL;
// prima di ricrearle si liberano con revokeObjectURL, per non sprecare memoria.
// La lista è costruita con createElement/textContent (non con innerHTML): così un nome di file strano non può inserire codice HTML.
function renderFiles() {
  fileList.querySelectorAll('img.thumb').forEach(im => { if (im.src.startsWith('blob:')) URL.revokeObjectURL(im.src); });
  fileList.innerHTML = '';
  files.forEach((f, i) => {
    // Una riga per ogni foto: anteprima + nome e dimensione + pulsante x per rimuoverla.
    const row = document.createElement('div'); row.className = 'file-row';
    const im = document.createElement('img'); im.className = 'thumb'; im.src = URL.createObjectURL(f); im.alt = 'Anteprima';
    const meta = document.createElement('div'); meta.className = 'file-meta';
    const name = document.createElement('div'); name.className = 'file-name'; name.textContent = f.name;
    const size = document.createElement('div'); size.className = 'file-size'; size.textContent = formatSize(f.size);
    meta.append(name, size);
    const rm = document.createElement('button'); rm.className = 'remove'; rm.textContent = '×'; rm.title = 'Rimuovi foto';
    // Il pulsante x toglie la foto dall'array e ridisegna la lista.
    rm.onclick = () => { files.splice(i, 1); renderFiles(); };
    row.append(im, meta, rm); fileList.append(row);
  });
  // Il bottone "Leggi le foto" è attivo solo se c'è almeno una foto.
  ocrBtn.disabled = !files.length;
}
// Aggiunge foto alla lista dopo aver scartato i formati non supportati
// (solo JPG, PNG, WEBP: gli stessi che accetta il server). Avvisa con un toast se ne ha scartati.
function addFiles(list) {
  const allowed = ['image/jpeg', 'image/png', 'image/webp'];
  const incoming = [...list];
  const accepted = incoming.filter(f => allowed.includes(f.type));
  if (accepted.length < incoming.length) toast('Alcuni file ignorati: usa foto JPG, PNG o WEBP.');
  if (!accepted.length) { toast('Seleziona una foto JPG, PNG o WEBP.'); return; }
  files = [...files, ...accepted]; renderFiles();
}
// --- Scelta e trascinamento dei file ---
// Il bottone "Scegli le foto" apre la finestra di selezione (tramite l'input nascosto).
$('#chooseBtn').onclick = () => fileInput.click();
// Cliccando in un punto qualsiasi del riquadro si apre la selezione, tranne che sul bottone stesso (altrimenti si aprirebbe due volte).
drop.addEventListener('click', e => { if (e.target.id !== 'chooseBtn') fileInput.click(); });
// Quando l'utente sceglie dei file li aggiunge; poi svuota l'input, così si può riscegliere la stessa foto.
fileInput.onchange = () => { addFiles(fileInput.files); fileInput.value = ''; };
// Drag & drop: preventDefault() è obbligatorio per permettere il rilascio; la classe "over" evidenzia il riquadro.
['dragenter', 'dragover'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.add('over'); }));
// Quando il file esce dal riquadro o viene rilasciato, si toglie l'evidenziazione.
['dragleave', 'drop'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.remove('over'); }));
// Al rilascio, le foto trascinate (e.dataTransfer.files) vengono aggiunte alla lista.
drop.addEventListener('drop', e => addFiles(e.dataTransfer.files));

// --- Contatore di parole ---
// Divide il testo sugli spazi e scarta le stringhe vuote (filter(Boolean)); poi scrive "N parola/parole".
function updateCount() {
  const n = transcript.value.trim().split(/\s+/).filter(Boolean).length;
  $('#wordCount').textContent = `${n} ${n === 1 ? 'parola' : 'parole'}`;
}

// --- Avvio della pagina ---
// Cancella ogni trascrizione salvata in passato nel browser (chiave margine.transcript.v1; il try/catch serve perché
// il browser potrebbe bloccare localStorage), svuota l'area di testo e azzera il contatore.
// Così la trascrizione non resta tra una sessione e l'altra, come dichiarato nella pagina.
try { localStorage.removeItem('margine.transcript.v1'); } catch { }
transcript.value = '';
updateCount();
// Ogni volta che si scrive o si incolla nell'area di testo il contatore si aggiorna.
transcript.addEventListener('input', updateCount);
// --- Conversione foto -> base64 ---
// Il JSON può contenere solo testo, quindi la foto viene convertita in base64.
// readAsDataURL restituisce "data:image/png;base64,XXXX": con split(',')[1] si tiene solo la parte XXXX.
// La Promise permette di usare la funzione con await.
function fileToBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(',')[1]);
    reader.onerror = () => reject(new Error('Non riesco ad aprire questa foto.'));
    reader.readAsDataURL(file);
  });
}
// --- Comunicazione con il server locale ---
// Funzione unica per le chiamate POST: invia `payload` come JSON e accetta un AbortSignal per poter annullare la richiesta.
// Se il server risponde con un errore (400, 502...), solleva un Error con il messaggio scritto dal server (in italiano).
//api parla col server 
async function api(path, payload, signal) {
  const response = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload), signal });
  let result = {}; try { result = await response.json(); } catch { }
  if (!response.ok) throw new Error(result.error || 'Errore di comunicazione con Gemini.');
  return result;
}
// --- OCR: da foto a testo ---
// Legge le foto una alla volta (in sequenza, non in parallelo) e accoda ogni trascrizione al testo già presente.
//run ocr e conversione
async function runOcr() {
  if (!files.length) return;
  // Copia della lista: se `files` cambia mentre l'OCR lavora, il ciclo non ne risente.
  const queue = [...files];
  ocrBtn.disabled = true; $('#progressWrap').style.display = 'block';
  // Si parte dal testo già presente nell'area (se c'è): le nuove trascrizioni vengono accodate.
  let combined = transcript.value.trim();
  try {
    for (let i = 0; i < queue.length; i++) {
      const f = queue[i];
      // Limite di 16 MB per foto (il server accetta richieste fino a 24 MiB in totale, base64 incluso).
      // Se una foto è troppo grande l'operazione si ferma con un messaggio.
      if (f.size > 16 * 1024 * 1024) throw new Error(`La foto “${f.name}” supera 16 MB. Riduci la dimensione e riprova.`);
      // Aggiorna la barra di avanzamento prima di inviare la foto (testo, percentuale e larghezza della barra).
      $('#progressText').textContent = `Gemini legge la foto ${i + 1} di ${queue.length}…`;
      $('#progressPct').textContent = `${Math.round(i / queue.length * 100)}%`;
      $('#progressBar').style.width = `${Math.round(i / queue.length * 100)}%`;
      // Invia tipo MIME e contenuto in base64; il server risponde con { text }.
      const result = await api('/api/ocr', { mimeType: f.type, data: await fileToBase64(f) });
      // Accoda il testo (separato da una riga vuota) e lo mostra subito nell'area di testo.
      if (result.text) combined += (combined ? '\n\n' : '') + result.text;
      transcript.value = combined; updateCount();
      $('#progressPct').textContent = `${Math.round((i + 1) / queue.length * 100)}%`;
      $('#progressBar').style.width = `${Math.round((i + 1) / queue.length * 100)}%`;
    }
    // A fine ciclo invita a controllare il testo: l'OCR può sbagliare nomi e parole poco leggibili.
    toast('Trascrizione Gemini pronta: controlla i nomi e le parole poco leggibili.');
  // Qualsiasi errore (foto troppo grande, rete, Gemini) viene mostrato come messaggio a comparsa.
  } catch (err) { toast(err.message || 'Non sono riuscito a leggere le foto.'); }
  // In ogni caso riattiva il bottone e, dopo 0,9 secondi, nasconde la barra di avanzamento.
  finally { ocrBtn.disabled = !files.length; setTimeout(() => { $('#progressWrap').style.display = 'none'; }, 900); }
}
// Collega il bottone "Leggi le foto" alla funzione.
ocrBtn.onclick = runOcr;
// --- Da testo a pillole ---
// Divide il testo in pezzi di al massimo `max` caratteri, senza spezzare (se possibile) a metà frase:
//   1. divide il testo in paragrafi (ogni a capo) e li accumula in `buf` finché ci stanno;
//   2. un paragrafo più lungo di `max` viene diviso in frasi (fine frase = . ! ?);
//   3. una singola frase più lunga di `max` viene tagliata a fette di `max` caratteri.
// Restituisce un array di stringhe: una per ogni pillola.
//da testo a pillole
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
// --- Gestione dell'audio in corso ---
// Ferma tutto ciò che riguarda l'audio corrente: annulla la richiesta TTS in volo (abort), mette in pausa e svuota
// l'elemento Audio, libera il blob: URL e azzera gli indici. Va chiamata prima di far partire un nuovo audio.
//annula richiesta e libera spazio
function clearCurrentAudio() {
  if (pendingRequest) { pendingRequest.abort(); pendingRequest = null; }
  if (activeAudio) { activeAudio.pause(); activeAudio.removeAttribute('src'); activeAudio.load(); activeAudio = null; }
  if (activeAudioUrl) { URL.revokeObjectURL(activeAudioUrl); activeAudioUrl = null; }
  activeIndex = -1; loadingIndex = -1;
}
// Ferma la pillola i solo se è quella che sta suonando o che sta caricando, poi ridisegna la lista.
function stopPill(i) { if (i === activeIndex || i === loadingIndex) { clearCurrentAudio(); renderPills(); } }
// --- Lista delle pillole ---
// Ridisegna la lista: senza pillole mostra un messaggio vuoto; altrimenti, per ogni pillola, crea una riga con
// pulsante play, titolo, durata stimata, numero e pulsante Stop.
// Stati: la pillola che suona ha la classe "pill-playing"; quella in caricamento mostra "..." ed è disabilitata.
// aria-label serve ai lettori di schermo.
//
function renderPills() {
  const list = $('#pillList'); list.innerHTML = '';
  if (!pills.length) { list.innerHTML = '<div class="empty">Le pillole che crei appariranno qui.<br>Premi play per ascoltarle.</div>'; return; }
  pills.forEach((p, i) => {
    const row = document.createElement('div'); row.className = 'pill' + (i === activeIndex ? ' pill-playing' : '');
    // Pulsante play: mostra "..." e resta disabilitato mentre Gemini prepara la voce; il click avvia playPill(i).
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
    // Pulsante Stop: attivo solo per la pillola in riproduzione o in caricamento.
    const stop = document.createElement('button'); stop.className = 'stop-btn'; stop.textContent = '■ Stop';
    stop.title = 'Ferma questa pillola'; stop.disabled = !(i === activeIndex || i === loadingIndex); stop.onclick = () => stopPill(i);
    actions.append(time, stop); row.append(play, info, actions); list.append(row);
  });
}
// --- Riproduzione di una pillola (voce Gemini) ---
// Passi: 1) ferma l'audio precedente; 2) chiede al server l'audio del testo della pillola, con la voce scelta nel menu;
// 3) decodifica il base64 in byte, crea un Blob e un blob: URL; 4) lo riproduce con un oggetto Audio.
// Nota: l'audio non viene conservato tra una riproduzione e l'altra, quindi ogni pressione di Play genera di nuovo
// la voce (e fa una nuova chiamata a Gemini).
//la voce
async function playPill(i) {
  clearCurrentAudio(); const controller = new AbortController(); pendingRequest = controller; loadingIndex = i; renderPills();
  try {
    // Richiesta TTS con il testo della pillola e la voce scelta; controller.signal permette di annullarla con Stop.
    const result = await api('/api/tts', { text: pills[i].body, voice: $('#voiceSelect').value }, controller.signal);
    // Se nel frattempo l'utente ha premuto Stop (o ha avviato un'altra pillola), la risposta arrivata in ritardo viene ignorata.
    if (controller.signal.aborted) return;
    // Base64 -> byte: atob() restituisce una stringa binaria, che poi si copia in un Uint8Array.
    const binary = atob(result.data), bytes = new Uint8Array(binary.length);
    for (let n = 0; n < binary.length; n++) bytes[n] = binary.charCodeAt(n);
    // Blob con il tipo MIME ricevuto (di solito audio/wav) -> indirizzo temporaneo da dare all'oggetto Audio.
    activeAudioUrl = URL.createObjectURL(new Blob([bytes], { type: result.mimeType || 'audio/wav' }));
    activeAudio = new Audio(activeAudioUrl); activeIndex = i; loadingIndex = -1; pendingRequest = null;
    // Quando l'audio finisce (o dà errore) si libera tutto e si ridisegna la lista.
    activeAudio.onended = () => { clearCurrentAudio(); renderPills(); };
    activeAudio.onerror = () => { clearCurrentAudio(); renderPills(); toast('Non riesco a riprodurre questo audio.'); };
    // Aggiorna la lista (la pillola ora risulta "in riproduzione") e avvia l'audio.
    renderPills(); await activeAudio.play();
  } catch (err) {
    // AbortError = annullamento voluto dall'utente: non è un errore da mostrare.
    if (err.name === 'AbortError') return;
    clearCurrentAudio(); renderPills(); toast(err.message || 'Errore durante la generazione della voce.');
  }
}
// --- Creazione delle pillole ---
// Si attiva con "Crea le pillole": prende il testo, lo divide in pezzi lunghi quanto scelto nel menu
// (450 / 800 / 1200 caratteri) e crea una pillola per ogni pezzo.
$('#makeBtn').onclick = () => {
  const text = transcript.value.trim();
  if (!text) { toast('Prima carica una foto o inserisci del testo.'); transcript.focus(); return; }
  clearCurrentAudio();
  // La lunghezza massima arriva dal menu "Durata di ogni pillola".
  const chunks = splitIntoChunks(text, Number($('#chunkSize').value));
  // Per ogni pezzo: titolo = numero + prima frase (max 40 caratteri); words = numero di parole;
  // minutes = parole / 145 (si assume circa 145 parole al minuto di lettura), arrotondato per eccesso e almeno 1.
  pills = chunks.map((body, i) => {
    const first = body.split(/[.!?\n]/)[0].trim(), words = body.split(/\s+/).filter(Boolean).length;
    return { body, title: `Pillola ${String(i + 1).padStart(2, '0')} · ${first ? first.slice(0, 40) + (first.length > 40 ? '…' : '') : 'Appunti'}`, words, minutes: Math.max(1, Math.ceil(words / 145)) };
  });
  // Mostra le pillole e dice quante ne ha create (singolare/plurale).
  renderPills(); toast(`${pills.length} ${pills.length === 1 ? 'pillola creata' : 'pillole create'} · premi play per generare e ascoltare.`);
};
// --- Esportazione della trascrizione ---
// "Scarica .txt": crea un file di testo in memoria (Blob), gli dà un indirizzo temporaneo e simula il click su un
// link <a download> invisibile; poi rimuove il link e libera l'indirizzo dopo 1 secondo.
//esportazione in txt
$('#downloadBtn').onclick = () => {
  const text = transcript.value.trim();
  if (!text) { toast('Non c’è ancora una trascrizione da scaricare.'); return; }
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
  const link = document.createElement('a'); link.href = url; link.download = 'i-miei-appunti.txt';
  document.body.append(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000);
};
