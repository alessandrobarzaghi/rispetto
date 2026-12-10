# =============================================================================
# margine_server.py - il "cervello" di Margine (server locale)
#
# Cosa fa:
#   1. Serve al browser la pagina (margine.html) e lo script (margine.js).
#   2. Espone due endpoint API che il browser chiama con fetch():
#        POST /api/ocr -> riceve una foto di appunti e restituisce il testo trascritto
#        POST /api/tts -> riceve un testo e restituisce l'audio (voce di Gemini)
#   3. Inoltra le richieste alle API di Google Gemini aggiungendo la chiave API.
#
# Perché serve un server e non basta il JavaScript?
#   Perché la chiave API non deve stare nella pagina web: chiunque potrebbe
#   leggerla. Il browser parla solo con questo server locale e il server
#   aggiunge la chiave quando chiama Gemini.
#
# La chiave arriva dalla variabile d'ambiente GEMINI_API_KEY, impostata
# da "Avvia Margine.ps1" a ogni avvio.
# =============================================================================
#
# --- Librerie standard (non serve installare nulla, basta Python 3) ---
#   base64      -> foto e audio viaggiano dentro il JSON come testo base64
#   io, wave    -> costruiscono in memoria un file WAV riproducibile dal browser
#   json        -> leggere e scrivere i corpi JSON delle richieste
#   os          -> leggere la chiave API dalla variabile d'ambiente GEMINI_API_KEY
#   re          -> espressione regolare per controllare il nome della voce
#   threading   -> Timer che apre il browser 1 secondo dopo l'avvio
#   time        -> sleep() tra un tentativo e l'altro verso Gemini
#   urllib.*    -> client HTTP per chiamare le API di Gemini e gestirne gli errori
#   webbrowser  -> apre la pagina nel browser predefinito
#   http.server -> il server web locale
#   pathlib     -> percorsi dei file in modo portabile
import base64
import io
import json
import os
import re
import threading
import time
import urllib.error
import urllib.request
import wave
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

# --- Costanti di configurazione ---
# ROOT     -> cartella in cui si trova questo file: da qui si leggono margine.html e margine.js
# API_BASE -> indirizzo di base delle API Gemini
# MAX_BODY -> dimensione massima (24 MiB) del corpo di una richiesta. Il base64 occupa circa
#             4/3 dei byte originali, quindi 24 MiB equivalgono a una foto di circa 18 MB
#             (coerente con il messaggio "sotto i 18 MB" in read_json).
ROOT = Path(__file__).resolve().parent
API_BASE = "https://generativelanguage.googleapis.com/v1beta"
MAX_BODY = 24 * 1024 * 1024


# ==================== CHIAMATA A GEMINI ====================
# Invia `payload` all'endpoint "interactions" di Gemini e restituisce la risposta come dizionario.
#
# Strategia di affidabilità:
#   - si prova prima il modello indicato in payload["model"];
#   - se è occupato o non disponibile si passa ai modelli di riserva (fallback_models);
#   - per ogni modello ci sono al massimo 2 tentativi, con una pausa crescente (backoff) tra l'uno e l'altro.
# Se tutto fallisce solleva RuntimeError con un messaggio in italiano adatto all'utente.
def gemini_request(payload, fallback_models=None):
    # 1) Legge la chiave dall'ambiente; senza chiave inutile continuare.
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("Chiave Gemini non configurata. Chiudi e riavvia l'app inserendo la chiave API.")
    # 2) Costruisce la lista dei modelli da provare: il principale + i fallback (senza duplicati).
    #    fallback_models può arrivare come singola stringa: in quel caso la trasforma in lista.
    primary = payload.get("model", "gemini-3.8-flash")
    if isinstance(fallback_models, str):
        fallback_models = [fallback_models]
    models = [primary] + [m for m in (fallback_models or []) if m and m != primary]
    # 3) Ciclo esterno: un modello alla volta. Ciclo interno: fino a 2 tentativi per ogni modello.
    last_error = None
    for model_index, model in enumerate(models):
        attempts = 2
        for attempt in range(attempts):
            # Copia del payload con il modello corrente + richiesta POST con JSON.
            # La chiave viaggia nell'header "x-goog-api-key", mai nell'URL.
            request_payload = dict(payload, model=model)
            request = urllib.request.Request(
                f"{API_BASE}/interactions",
                data=json.dumps(request_payload).encode("utf-8"),
                headers={"Content-Type": "application/json", "x-goog-api-key": api_key},
                method="POST",
            )
            try:
                # Invio vero e proprio (timeout 45 secondi). Se va a buon fine si restituisce subito il JSON ricevuto.
                with urllib.request.urlopen(request, timeout=45) as response:
                    return json.loads(response.read().decode("utf-8"))
            # Gemini ha risposto, ma con un codice di errore HTTP (429, 500, 404, 400...).
            # Prima si prova a estrarre il messaggio d'errore dal JSON della risposta.
            except urllib.error.HTTPError as exc:
                try:
                    detail = json.loads(exc.read().decode("utf-8")).get("error", {}).get("message", "")
                except Exception:
                    detail = ""
                last_error = detail or f"Gemini ha risposto con errore {exc.code}."
                # Errori temporanei: 429 = troppe richieste, 500/502/503/504 = problema del servizio.
                # Se resta un tentativo, si aspetta 1.5 * 2^attempt secondi (backoff esponenziale) e si riprova
                # Retry temporary service/rate-limit errors, then try the next model.
                if exc.code in (429, 500, 502, 503, 504) and attempt < attempts - 1:
                    time.sleep(1.5 * (2 ** attempt))
                    continue
                # Se i tentativi sono finiti (o il modello non esiste più: 404/410) e c'è un altro modello,
                # `break` esce dal ciclo dei tentativi e il ciclo esterno passa al modello successivo.
                if exc.code in (429, 404, 410, 500, 502, 503, 504) and model_index < len(models) - 1:
                    break
                # Ultimo modello e ancora errore temporaneo: si rinuncia con un messaggio generico.
                if exc.code in (429, 404, 410, 500, 502, 503, 504):
                    raise RuntimeError("I modelli Gemini disponibili sono temporaneamente occupati o non raggiungibili. Riprova tra poco.") from None
                # Errori "definitivi" (es. 400 richiesta sbagliata, 401/403 chiave non valida): riprovare non serve,
                # si mostra il messaggio di Gemini. `from None` nasconde il traceback tecnico.
                raise RuntimeError(last_error) from None
            # Problema di rete (nessuna connessione, DNS, timeout): stessa logica, un nuovo tentativo e poi il modello successivo.
            except (urllib.error.URLError, TimeoutError):
                last_error = "Non riesco a raggiungere Gemini. Controlla la connessione e riprova."
                if attempt < attempts - 1:
                    time.sleep(1.5 * (2 ** attempt))
                    continue
                if model_index < len(models) - 1:
                    break
                raise RuntimeError(last_error) from None


# Estrae dalla risposta di Gemini solo i "pezzi" prodotti dal modello:
# la risposta contiene una lista di passi ("steps"); si tengono quelli di tipo "model_output"
# e si mettono in un'unica lista tutte le parti del loro contenuto (testo o audio).
def model_content(response):
    return [part for step in response.get("steps", []) if step.get("type") == "model_output" for part in step.get("content", [])]


# ==================== GESTORE DELLE RICHIESTE HTTP ====================
# Una nuova istanza di Handler viene creata per ogni richiesta ricevuta dal server.
# I metodi do_GET e do_POST vengono chiamati automaticamente in base al tipo di richiesta.
class Handler(BaseHTTPRequestHandler):
    # Nome che il server dichiara nell'header "Server" delle risposte.
    server_version = "MargineLocal/1.0"

    # Sostituisce il log predefinito: ogni richiesta viene stampata nel terminale con il prefisso "Margine locale:".
    def log_message(self, fmt, *args):
        print("Margine locale:", fmt % args)

    # Utility: risponde con un oggetto JSON e uno status HTTP (200 ok, 400 richiesta errata, 502 errore di Gemini...).
    # ensure_ascii=False mantiene le lettere accentate; Cache-Control: no-store evita che il browser conservi le risposte.
    def send_json(self, status, value):
        data = json.dumps(value, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    # Utility: legge il corpo della richiesta POST e lo interpreta come JSON.
    #   - la lunghezza viene dall'header Content-Length;
    #   - se manca o supera MAX_BODY solleva ValueError (diventa una risposta 400 in do_POST);
    #   - se il contenuto non è JSON valido solleva ValueError("Richiesta non valida.").
    def read_json(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > MAX_BODY:
            raise ValueError("La foto è troppo grande. Usa un'immagine sotto i 18 MB.")
        try:
            return json.loads(self.rfile.read(length).decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            raise ValueError("Richiesta non valida.") from None

    # ==================== RICHIESTE GET: pagina e script ====================
    # Il server serve SOLO due percorsi: /margine.js e la pagina HTML ("/" oppure "/margine.html").
    # Ogni altro percorso riceve 404. Essendo una "lista bianca", dal browser non si può scaricare
    # nessun altro file della cartella (ad esempio il file con la chiave API).
    # I file vengono riletti dal disco a ogni richiesta, così le modifiche si vedono ricaricando la pagina.
    def do_GET(self):
        if self.path == "/margine.js":
            script = (ROOT / "margine.js").read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/javascript; charset=utf-8")
            self.send_header("Content-Length", str(len(script)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(script)
            return
        if self.path not in ("/", "/margine.html"):
            # Qualsiasi altro percorso: errore 404 "non trovato".
            self.send_error(404)
            return
        page = (ROOT / "margine.html").read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(page)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(page)

    # ==================== RICHIESTE POST: le due API ====================
    # Instrada la richiesta in base al percorso:
    #   /api/ocr -> foto -> testo
    #   /api/tts -> testo -> audio
    # Gli errori vengono tradotti in risposte JSON (vedi gli except in fondo al metodo).
    def do_POST(self):
        try:
            # Legge e valida il corpo JSON inviato da margine.js.
            payload = self.read_json()
            # ----- OCR: trascrizione di una foto con Gemini -----
            if self.path == "/api/ocr":
                # Controlli: il tipo deve essere JPEG, PNG o WEBP e i dati non devono essere vuoti.
                mime, image_data = str(payload.get("mimeType", "")), payload.get("data", "")
                if mime not in ("image/jpeg", "image/png", "image/webp") or not image_data:
                    raise ValueError("Formato immagine non supportato. Usa JPG, PNG o WEBP.")
                response = gemini_request({
                    # Modello leggero e veloce per la lettura delle foto. L'input è composto da:
                    #   1) il prompt: trascrivere fedelmente, senza riassumere né correggere, [illeggibile] dove non si capisce;
                    #   2) l'immagine in base64 con il suo tipo MIME.
                    # I modelli indicati in fallback_models sono quelli di riserva.
                    "model": "gemini-3.5-flash-lite",
                    "input": [
                        {"type": "text", "text": "Trascrivi fedelmente tutto il testo visibile in questa foto di appunti. Mantieni lingua, parole, numerazione, formule e struttura a righe o elenchi il più possibile. Non riassumere, non correggere e non aggiungere spiegazioni. Se una parola non è leggibile, scrivi [illeggibile] in quel punto. Restituisci solo la trascrizione."},
                        {"type": "image", "data": image_data, "mime_type": mime},
                    ],
                }, fallback_models=["gemini-3.8-flash", "gemini-3.6-flash"])
                # Unisce in un solo testo tutte le parti testuali della risposta; se è vuoto la trascrizione è fallita.
                # Il testo ripulito dagli spazi esterni torna al browser come {"text": ...}.
                text = "\n".join(p.get("text", "") for p in model_content(response) if p.get("text"))
                if not text.strip():
                    raise RuntimeError("Gemini non ha restituito una trascrizione. Prova con una foto più nitida.")
                self.send_json(200, {"text": text.strip()})
                return

            # ----- TTS: sintesi vocale (da testo ad audio) con Gemini -----
            if self.path == "/api/tts":
                # Validazione: il testo non può essere vuoto né superare 12.000 caratteri.
                text = str(payload.get("text", "")).strip()
                voice = str(payload.get("voice", "Kore"))
                if not text:
                    raise ValueError("Non c'è testo da leggere.")
                if len(text) > 12000:
                    raise ValueError("Questa pillola è troppo lunga. Dividi gli appunti in pillole più brevi.")
                # La voce deve essere composta da 2-24 sole lettere (es. "Kore"); altrimenti si usa la voce predefinita.
                # Così dal browser non può arrivare un valore strano da inoltrare a Gemini.
                if not re.fullmatch(r"[A-Za-z]{2,24}", voice):
                    voice = "Kore"
                response = gemini_request({
                    # Modello di sintesi vocale. Richiesta: testo da leggere + istruzione di stile (italiano, ritmo chiaro, adatto al ripasso),
                    # risposta in formato audio, con la voce scelta in speech_config.
                    "model": "gemini-3.8-flash-tts",
                    "input": [{"type": "user_input", "content": [{
                        "type": "text", "text": text,
                        "annotations": [{"type": "speech_metadata", "style": "Leggi in italiano con ritmo chiaro, naturale e adatto al ripasso."}],
                    }]}],
                    "response_format": {"type": "audio"},
                    "generation_config": {"speech_config": [{"voice": voice}]},
                }, fallback_models=["gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview"])
                # Cerca la prima parte della risposta che sia audio e contenga dati; se non c'è l'audio non è stato generato.
                audio_part = next((p for p in model_content(response) if p.get("type") == "audio" and p.get("data")), None)
                if not audio_part:
                    raise RuntimeError("Gemini non ha generato l'audio. Riprova tra poco.")
                # I dati audio arrivano in base64: si decodificano in byte.
                raw = base64.b64decode(audio_part["data"])
                mime = audio_part.get("mime_type", "audio/wav")
                # Se l'audio è PCM grezzo (tipo "L16"/"pcm"), cioè senza intestazione, il browser non lo riconosce.
                # Lo si inserisce quindi in un contenitore WAV in memoria: 1 canale (mono), 2 byte per campione (16 bit), 24000 campioni al secondo.
                if "l16" in mime.lower() or "pcm" in mime.lower():
                    wav = io.BytesIO()
                    with wave.open(wav, "wb") as out:
                        out.setnchannels(1)
                        out.setsampwidth(2)
                        out.setframerate(24000)
                        out.writeframes(raw)
                    raw, mime = wav.getvalue(), "audio/wav"
                # Risposta al browser: tipo MIME + audio ricodificato in base64 (è quello che legge playPill in margine.js).
                self.send_json(200, {"mimeType": mime, "data": base64.b64encode(raw).decode("ascii")})
                return

            # Percorso POST sconosciuto: 404.
            self.send_error(404)
        # Traduzione degli errori in risposte per il browser:
        #   ValueError   -> 400: errore dell'utente (foto troppo grande, formato non valido...)
        #   RuntimeError -> 502: problema con Gemini (non raggiungibile, occupato, risposta vuota)
        #   qualsiasi altro -> 500 con messaggio generico, senza rivelare dettagli interni
        except ValueError as exc:
            self.send_json(400, {"error": str(exc)})
        except RuntimeError as exc:
            self.send_json(502, {"error": str(exc)})
        except Exception:
            self.send_json(500, {"error": "Si è verificato un errore. Riprova."})


# ==================== AVVIO DEL SERVER ====================
def main():
    # Senza chiave API l'app non può funzionare: si esce subito con un messaggio chiaro.
    if not os.environ.get("GEMINI_API_KEY", "").strip():
        raise SystemExit("Chiave Gemini assente. Avvia Margine con Avvia Margine.ps1.")
    # Prova le porte da 8765 a 8780 e usa la prima libera.
    # L'indirizzo 127.0.0.1 significa "solo questo computer": altri dispositivi in rete non possono collegarsi.
    server = None
    port = None
    for candidate in range(8765, 8781):
        try:
            server = ThreadingHTTPServer(("127.0.0.1", candidate), Handler)
            port = candidate
            break
        except OSError:
            continue
    if server is None:
        raise SystemExit("Non trovo una porta libera per avviare Margine. Chiudi le altre istanze e riprova.")
    # I thread delle richieste sono "daemon": non impediscono la chiusura del programma con Ctrl+C.
    server.daemon_threads = True
    url = f"http://127.0.0.1:{port}"
    print(f"Margine è pronto su {url}")
    print("Il server ascolta solo su questo computer. Premi Ctrl+C per chiuderlo.")
    # Apre il browser dopo 1 secondo (il tempo che il server parta) senza bloccare il server.
    threading.Timer(1.0, lambda: webbrowser.open(url)).start()
    try:
        # Ciclo principale: il server resta in ascolto finché non si preme Ctrl+C (KeyboardInterrupt).
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nMargine chiuso.")
    finally:
        # In ogni caso, alla fine, libera la porta.
        server.server_close()


# Eseguito solo quando il file viene avviato direttamente (non quando viene importato da un altro file).
if __name__ == "__main__":
    main()
