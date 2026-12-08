# Margine

App locale per trascrivere foto di appunti con Gemini e creare pillole audio con Gemini TTS.

## Avvio su Windows

1. Estrai la cartella ZIP.
2. Fai doppio clic su `Avvia Margine.bat`.
3. Al primo avvio, inserisci la tua chiave Gemini API nella finestra PowerShell; gli avvii successivi leggono `.margine-api-key` se presente.
4. Si aprirà Margine nel browser.

È necessario Python 3 e una connessione internet. Il server ascolta solo sul computer locale. Le richieste OCR e TTS vengono inviate a Gemini usando la chiave fornita all'avvio.

## File

- `margine.html` — interfaccia dell'app
- `margine.js` — caricamento foto, OCR, pillole audio e controlli Play/Stop
- `margine_server.py` — server locale e collegamento alle API Gemini
- `Avvia Margine.bat` e `Avvia Margine.ps1` — avvio su Windows

La chiave API va tenuta fuori dai file sorgente e non va condivisa. Se una chiave è stata incollata in chat o pubblicata, revocala e creane una nuova. Il file `.margine-api-key` contiene la chiave in chiaro e va custodito sul computer personale; non includerlo in ZIP o repository condivisi. In alternativa, elimina il file e inserisci la chiave al prompt ad ogni avvio.
