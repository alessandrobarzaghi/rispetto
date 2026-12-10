# Modifiche a StudyAudio — prima e dopo

Questo file elenca le sezioni di codice cambiate. Le righe non mostrate sono rimaste invariate. Il progetto non ha un repository Git con la versione iniziale, quindi il “prima” è ricostruito dal sorgente letto prima delle modifiche in questa chat.

## 1. Import Java

### Prima

```java
import java.util.Date;
import java.util.List;
```

### Dopo

```java
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
```

## 2. Risultato OCR vuoto

### Prima

```java
SwingUtilities.invokeLater(() -> {
    parole = lette;
    rilevaEAggiorna();
});
```

### Dopo

```java
SwingUtilities.invokeLater(() -> {
    parole = lette;
    if (lette.isEmpty()) {
        messaggio("Nessun testo trovato nella foto.");
        errore("Non ho trovato testo leggibile nella foto. Prova con una foto piu' nitida e ben illuminata.");
        return;
    }
    rilevaEAggiorna();
});
```

## 3. Ricerca della cartella dei modelli OCR

### Prima

Il metodo `trovaTesseract()` terminava con `return "tesseract";` e subito dopo iniziava il metodo `ocr()`. Non era presente un metodo che individuasse `ita.traineddata`.

### Dopo

```java
/** Cerca i dati lingua OCR, inclusa l'installazione utente di StudyAudio. */
static File trovaTessdata() {
    String env = System.getenv("TESSDATA_PREFIX");
    String[] candidati = {
            System.getProperty("user.home") + "\\AppData\\Local\\StudyAudio\\tessdata",
            env,
            "C:\\Program Files\\Tesseract-OCR\\tessdata",
            "C:\\Program Files (x86)\\Tesseract-OCR\\tessdata",
            "/opt/homebrew/share/tessdata",
            "/usr/local/share/tessdata",
            "/usr/share/tesseract-ocr/5/tessdata",
            "/usr/share/tessdata"
    };
    for (String c : candidati) {
        if (c != null && new File(c, "ita.traineddata").isFile()) {
            return new File(c);
        }
    }
    return null;
}
```

## 4. Avvio di Tesseract e formato TSV

### Prima

```java
Path tmp = Files.createTempFile("studyaudio_", ".png");
try {
    ImageIO.write(pulita, "png", tmp.toFile());
    ProcessBuilder pb = new ProcessBuilder(trovaTesseract(), tmp.toString(), "stdout",
            "-l", "ita", "--psm", "3", "--dpi", "300", "tsv");
    pb.redirectError(ProcessBuilder.Redirect.DISCARD);
    Process p;
```

### Dopo

```java
File tessdata = trovaTessdata();
if (tessdata == null) {
    throw new Exception("Modello OCR italiano non trovato. Verifica l'installazione dei dati ita.traineddata.");
}

Path tmp = Files.createTempFile("studyaudio_", ".png");
Path output = Files.createTempFile("studyaudio_ocr_", ".txt");
try {
    ImageIO.write(pulita, "png", tmp.toFile());
    ProcessBuilder pb = new ProcessBuilder(trovaTesseract(), tmp.toString(), "stdout",
            "--tessdata-dir", tessdata.getAbsolutePath(),
            "-l", "ita", "--psm", "3", "--dpi", "300",
            "-c", "tessedit_create_tsv=1");
    pb.redirectErrorStream(true);
    pb.redirectOutput(output.toFile());
    Process p;
```

## 5. Timeout e lettura dell’output

### Prima

```java
List<Parola> risultato = new ArrayList<>();
try (BufferedReader r = new BufferedReader(
        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
    String riga;
    while ((riga = r.readLine()) != null) {
        String[] c = riga.split("\\t", -1);
        if (c.length < 12 || !"5".equals(c[0])) {
            continue;
        }
        // parsing delle parole
    }
}
int codice = p.waitFor();
if (codice != 0 && risultato.isEmpty()) {
    throw new Exception("Tesseract non e' riuscito a leggere la foto. "
            + "Controlla che la lingua italiana (ita) sia installata.");
}
return risultato;
} finally {
    Files.deleteIfExists(tmp);
}
```

### Dopo

```java
if (!p.waitFor(90, TimeUnit.SECONDS)) {
    p.destroyForcibly();
    throw new Exception("L'OCR sta impiegando troppo tempo. Prova una foto piu' piccola o ritagliata sulla pagina.");
}

List<Parola> risultato = new ArrayList<>();
List<String> diagnostica = new ArrayList<>();
try (BufferedReader r = Files.newBufferedReader(output, StandardCharsets.UTF_8)) {
    String riga;
    while ((riga = r.readLine()) != null) {
        String[] c = riga.split("\\t", -1);
        if (c.length < 12 || !"5".equals(c[0])) {
            if (!riga.isBlank() && diagnostica.size() < 4) {
                diagnostica.add(riga);
            }
            continue;
        }
        // parsing delle parole, invariato
    }
}
int codice = p.exitValue();
if (codice != 0 && risultato.isEmpty()) {
    String dettaglio = diagnostica.isEmpty() ? "" : " Dettaglio: " + String.join(" ", diagnostica);
    throw new Exception("Tesseract non e' riuscito a leggere la foto." + dettaglio);
}
return risultato;
} finally {
    Files.deleteIfExists(tmp);
    Files.deleteIfExists(output);
}
```

## 6. Configurazione VS Code aggiunta

### Prima

Il file `.vscode/settings.json` non esisteva.

### Dopo

File nuovo `.vscode/settings.json`:

```json
{
  "java.project.sourcePaths": ["."],
  "java.project.outputPath": "bin",
  "java.project.referencedLibraries": []
}
```

