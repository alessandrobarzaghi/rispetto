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

ROOT = Path(__file__).resolve().parent
API_BASE = "https://generativelanguage.googleapis.com/v1beta"
MAX_BODY = 24 * 1024 * 1024


def gemini_request(payload, fallback_models=None):
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("Chiave Gemini non configurata. Chiudi e riavvia l'app inserendo la chiave API.")
    primary = payload.get("model", "gemini-3.8-flash")
    if isinstance(fallback_models, str):
        fallback_models = [fallback_models]
    models = [primary] + [m for m in (fallback_models or []) if m and m != primary]
    for model_index, model in enumerate(models):
        attempts = 2
        for attempt in range(attempts):
            request_payload = dict(payload, model=model)
            request = urllib.request.Request(
                f"{API_BASE}/interactions",
                data=json.dumps(request_payload).encode("utf-8"),
                headers={"Content-Type": "application/json", "x-goog-api-key": api_key},
                method="POST",
            )
            try:
                with urllib.request.urlopen(request, timeout=180) as response:
                    return json.loads(response.read().decode("utf-8"))
            except urllib.error.HTTPError as exc:
                try:
                    detail = json.loads(exc.read().decode("utf-8")).get("error", {}).get("message", "")
                except Exception:
                    detail = ""
                if exc.code in (502, 503, 504) and attempt < attempts - 1:
                    time.sleep(1.5 * (2 ** attempt))
                    continue
                if exc.code in (502, 503, 504) and model_index < len(models) - 1:
                    break
                if exc.code in (502, 503, 504):
                    raise RuntimeError("Gemini è ancora sovraccarico anche sul modello di riserva. Riprova tra poco.") from None
                raise RuntimeError(detail or f"Gemini ha risposto con errore {exc.code}.") from None
            except (urllib.error.URLError, TimeoutError):
                if attempt < attempts - 1:
                    time.sleep(1.5 * (2 ** attempt))
                    continue
                if model_index < len(models) - 1:
                    break
                raise RuntimeError("Non riesco a raggiungere Gemini. Controlla la connessione e riprova.") from None


def model_content(response):
    return [part for step in response.get("steps", []) if step.get("type") == "model_output" for part in step.get("content", [])]


class Handler(BaseHTTPRequestHandler):
    server_version = "MargineLocal/1.0"

    def log_message(self, fmt, *args):
        print("Margine locale:", fmt % args)

    def send_json(self, status, value):
        data = json.dumps(value, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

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
            self.send_error(404)
            return
        page = (ROOT / "margine.html").read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(page)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(page)

    def do_POST(self):
        try:
            payload = self.read_json()
            if self.path == "/api/ocr":
                mime, image_data = str(payload.get("mimeType", "")), payload.get("data", "")
                if mime not in ("image/jpeg", "image/png", "image/webp") or not image_data:
                    raise ValueError("Formato immagine non supportato. Usa JPG, PNG o WEBP.")
                response = gemini_request({
                    "model": "gemini-3.8-flash",
                    "input": [
                        {"type": "text", "text": "Trascrivi fedelmente tutto il testo visibile in questa foto di appunti. Mantieni lingua, parole, numerazione, formule e struttura a righe o elenchi il più possibile. Non riassumere, non correggere e non aggiungere spiegazioni. Se una parola non è leggibile, scrivi [illeggibile] in quel punto. Restituisci solo la trascrizione."},
                        {"type": "image", "data": image_data, "mime_type": mime},
                    ],
                }, fallback_models=["gemini-3.6-flash", "gemini-4-hydrogen", "gemini-3.5-flash-lite"])
                text = "\n".join(p.get("text", "") for p in model_content(response) if p.get("text"))
                if not text.strip():
                    raise RuntimeError("Gemini non ha restituito una trascrizione. Prova con una foto più nitida.")
                self.send_json(200, {"text": text.strip()})
                return

            if self.path == "/api/tts":
                text = str(payload.get("text", "")).strip()
                voice = str(payload.get("voice", "Kore"))
                if not text:
                    raise ValueError("Non c'è testo da leggere.")
                if len(text) > 12000:
                    raise ValueError("Questa pillola è troppo lunga. Dividi gli appunti in pillole più brevi.")
                if not re.fullmatch(r"[A-Za-z]{2,24}", voice):
                    voice = "Kore"
                response = gemini_request({
                    "model": "gemini-3.8-flash-tts",
                    "input": [{"type": "user_input", "content": [{
                        "type": "text", "text": text,
                        "annotations": [{"type": "speech_metadata", "style": "Leggi in italiano con ritmo chiaro, naturale e adatto al ripasso."}],
                    }]}],
                    "response_format": {"type": "audio"},
                    "generation_config": {"speech_config": [{"voice": voice}]},
                }, fallback_models=["gemini-3.8-flash-lite-tts", "gemini-3.1-flash-tts-preview"])
                audio_part = next((p for p in model_content(response) if p.get("type") == "audio" and p.get("data")), None)
                if not audio_part:
                    raise RuntimeError("Gemini non ha generato l'audio. Riprova tra poco.")
                raw = base64.b64decode(audio_part["data"])
                mime = audio_part.get("mime_type", "audio/wav")
                if "l16" in mime.lower() or "pcm" in mime.lower():
                    wav = io.BytesIO()
                    with wave.open(wav, "wb") as out:
                        out.setnchannels(1)
                        out.setsampwidth(2)
                        out.setframerate(24000)
                        out.writeframes(raw)
                    raw, mime = wav.getvalue(), "audio/wav"
                self.send_json(200, {"mimeType": mime, "data": base64.b64encode(raw).decode("ascii")})
                return

            self.send_error(404)
        except ValueError as exc:
            self.send_json(400, {"error": str(exc)})
        except RuntimeError as exc:
            self.send_json(502, {"error": str(exc)})
        except Exception:
            self.send_json(500, {"error": "Si è verificato un errore. Riprova."})


def main():
    if not os.environ.get("GEMINI_API_KEY", "").strip():
        raise SystemExit("Chiave Gemini assente. Avvia Margine con Avvia Margine.ps1.")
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
    server.daemon_threads = True
    url = f"http://127.0.0.1:{port}"
    print(f"Margine è pronto su {url}")
    print("Il server ascolta solo su questo computer. Premi Ctrl+C per chiuderlo.")
    threading.Timer(1.0, lambda: webbrowser.open(url)).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nMargine chiuso.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
