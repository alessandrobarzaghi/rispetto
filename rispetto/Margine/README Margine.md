# Margine

App locale per trascrivere foto di appunti con Gemini e creare pillole audio con Gemini TTS.

## Avvio su Windows

1. Estrai la cartella ZIP.
2. Fai doppio clic su `Avvia Margine.bat`.
3. A ogni avvio, inserisci la tua chiave Gemini API nella finestra PowerShell.
4. Si aprirà Margine nel browser.

È necessario Python 3 e una connessione internet. Il server ascolta solo sul computer locale. Le richieste OCR e TTS vengono inviate a Gemini usando la chiave fornita all'avvio.

## File

- `margine.html` — interfaccia dell'app
- `margine.js` — caricamento foto, OCR, pillole audio e controlli Play/Stop
- `margine_server.py` — server locale e collegamento alle API Gemini
- `Avvia Margine.bat` e `Avvia Margine.ps1` — avvio su Windows

La chiave viene richiesta a ogni avvio e resta nella variabile d'ambiente del processo mentre il server è attivo. Non inserirla nei file sorgente o negli ZIP. Se una chiave è stata incollata in chat o pubblicata, revocala e creane una nuova.
