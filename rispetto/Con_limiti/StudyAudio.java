// =============================================================================
// StudyAudio - dalle foto agli audio (applicazione desktop Java Swing)
//
// Cosa fa, in ordine:
//   1. Apri foto    -> l'utente sceglie la foto di una pagina di appunti.
//   2. OCR          -> la foto viene ripulita e data a Tesseract (programma esterno), che
//                      riconosce le parole e la loro posizione.
//   3. Evidenziato  -> si cercano le parole evidenziate o sottolineate analizzando i colori.
//                      Se ce ne sono si leggono solo quelle, altrimenti tutto il testo.
//   4. Testo        -> il testo da leggere compare in una casella e si puo' correggere.
//   5. Genera audio -> si crea un file .wav (.aiff su Mac) con la voce italiana del sistema
//                      (Windows: PowerShell + System.Speech, macOS: "say", Linux: "espeak-ng").
//   6. Ascolta      -> lettore integrato: Play/Pausa, Stop, precedente/successivo, Ripeti, Elimina.
//
// Requisiti esterni: Tesseract con il modello italiano (ita.traineddata) e una voce italiana di sistema.
// Gli audio vengono salvati nella cartella "StudyAudio" dentro la cartella dell'utente.
// Tutto il codice e' in questo unico file, diviso in sezioni (vedi i commenti "------").
// =============================================================================
//
// --- Librerie usate ---
//   javax.imageio                 -> leggere la foto e salvarla come PNG temporaneo
//   javax.sound.sampled           -> riprodurre i file audio (Clip, AudioInputStream)
//   javax.swing, java.awt         -> interfaccia grafica (finestra, bottoni, disegno della foto)
//   java.io, java.nio.file        -> file, cartelle, file temporanei
//   java.util                     -> liste, ordinamenti, date
//   java.util.concurrent.TimeUnit -> unita' di tempo per il timeout dell'OCR (90 secondi)
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;
 

// La classe estende JFrame: e' la finestra principale dell'applicazione.
public class StudyAudio extends JFrame {
 
    // ------------------------------------------------------------------ dati
    // Una parola riconosciuta dall'OCR. Di ogni parola si tengono: il testo, il rettangolo che occupa nella foto
    // ORIGINALE (x, y, larghezza, altezza) e la posizione nella struttura della pagina (blocco > paragrafo > riga),
    // che serve a ricostruire l'ordine di lettura. `marcata` diventa true se la parola e' evidenziata o sottolineata.
    static class Parola {
        String testo;
        int x, y, w, h;       // posizione nella foto originale
        int blocco;           // colonna trovata dall'OCR
        int paragrafo;        // paragrafo dentro il blocco
        int riga;             // riga dentro il paragrafo
        boolean marcata;      // evidenziata o sottolineata
    }
 
    // Stato dell'applicazione:
    //   immagine      = la foto aperta
    //   parole        = parole trovate dall'OCR (con posizione e flag "marcata")
    //   modelloTracce = contenuto della lista degli audio a destra (DefaultListModel: la lista si aggiorna da sola quando cambia)
    //   cartella      = dove si salvano e si cercano gli audio: <cartella utente>/StudyAudio
    private BufferedImage immagine;
    private List<Parola> parole = new ArrayList<>();
    private final DefaultListModel<File> modelloTracce = new DefaultListModel<>();
    private final File cartella = new File(System.getProperty("user.home"), "StudyAudio");
 
    // ------------------------------------------------------------------ UI
    // Componenti dell'interfaccia (creati qui, disposti poi in costruisciInterfaccia()):
    //   pannelloFoto             = pannello personalizzato che disegna la foto con le parti evidenziate
    //   sensibilita              = cursore 0-100 (default 50): quanto e' "facile" riconoscere un evidenziatore
    //   velocita                 = cursore 75-150 (percentuale, default 100): velocita' della voce
    //   stato                    = riga di stato in basso
    //   etichettaTesto/testoLetto = titolo e casella (modificabile) con il testo che verra' letto
    //   listaTracce              = elenco degli audio
    //   ripeti, cercaEvidenziato = caselle di spunta (la seconda e' attiva di default)
    //   btnApri, btnGenera       = bottoni principali
    private final PannelloFoto pannelloFoto = new PannelloFoto();
    private final JSlider sensibilita = new JSlider(0, 100, 50);
    private final JSlider velocita = new JSlider(75, 150, 100);
    private final JLabel stato = new JLabel("Apri una foto per iniziare.");
    private final JLabel etichettaTesto = new JLabel("1. Testo che verra' letto");
    private final JTextArea testoLetto = new JTextArea();
    private final JList<File> listaTracce = new JList<>(modelloTracce);
    private final JCheckBox ripeti = new JCheckBox("Ripeti");
    private final JCheckBox cercaEvidenziato = new JCheckBox(
            "Cerca le parti evidenziate/sottolineate (se non ce ne sono, leggo tutto)", true);
    private final JButton btnApri = new JButton("Apri foto");
    private final JButton btnGenera = new JButton("Genera audio");
 
    // ------------------------------------------------------------------ player
    // clip           = audio attualmente caricato nel lettore (null se non c'e' nulla)
    // indiceCorrente = posizione, nella lista, della traccia in corso (-1 = nessuna)
    private Clip clip;
    private int indiceCorrente = -1;
 
    // Costruttore: imposta titolo, chiusura (EXIT_ON_CLOSE = chiudendo la finestra l'app termina), dimensione e posizione
    // al centro dello schermo; poi costruisce l'interfaccia e carica nella lista gli audio gia' salvati.
    public StudyAudio() {
        super("Study Audio: dalle foto agli audio");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1150, 740);
        setLocationRelativeTo(null);
        costruisciInterfaccia();
        caricaLibreria();
    }
 
    // Costruisce e dispone tutti i componenti.
    // Struttura: pannello principale (BorderLayout) con
    //   - CENTRO: colonna sinistra (foto + opzioni)
    //   - EST:    colonna destra (testo, generazione audio, lettore)
    //   - SUD:    barra con il bottone "Apri foto" e la riga di stato
    private void costruisciInterfaccia() {
        // Pannello principale, con un margine di 12 pixel.
        JPanel radice = new JPanel(new BorderLayout(12, 12));
        radice.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setContentPane(radice);
 
        // ---- sinistra: foto + sensibilita
        // Colonna sinistra: casella "cerca evidenziato" in alto, foto al centro, barra della sensibilita' in basso.
        JPanel sinistra = new JPanel(new BorderLayout(8, 8));
        // Cambiando la casella si rifa' subito l'analisi (senza ripetere l'OCR).
        cercaEvidenziato.addActionListener(e -> rilevaEAggiorna());
        sinistra.add(cercaEvidenziato, BorderLayout.NORTH);
        sinistra.add(pannelloFoto, BorderLayout.CENTER);
        // Barra inferiore: etichetta + cursore di sensibilita' + bottone per rifare il rilevamento con il nuovo valore.
        JPanel barraSens = new JPanel(new BorderLayout(8, 0));
        barraSens.add(new JLabel("Sensibilita' evidenziatore:"), BorderLayout.WEST);
        barraSens.add(sensibilita, BorderLayout.CENTER);
        JButton btnRileva = new JButton("Rileva di nuovo");
        barraSens.add(btnRileva, BorderLayout.EAST);
        sinistra.add(barraSens, BorderLayout.SOUTH);
 
        // ---- destra: testo + audio + player
        // Colonna destra: BoxLayout verticale (i componenti si impilano dall'alto in basso), larghezza preferita 430 pixel.
        // setAlignmentX(LEFT_ALIGNMENT) li allinea tutti a sinistra.
        JPanel destra = new JPanel();
        destra.setLayout(new BoxLayout(destra, BoxLayout.Y_AXIS));
        destra.setPreferredSize(new Dimension(430, 100));
 
        // PASSO 1 - testo che verra' letto: titolo, casella di testo con a capo automatico (per parole) dentro uno scroll, e una nota.
        etichettaTesto.setFont(etichettaTesto.getFont().deriveFont(Font.BOLD, 14f));
        etichettaTesto.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        etichettaTesto.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(etichettaTesto);
        testoLetto.setLineWrap(true);
        testoLetto.setWrapStyleWord(true);
        testoLetto.setFont(testoLetto.getFont().deriveFont(14f));
        JScrollPane scTesto = new JScrollPane(testoLetto);
        scTesto.setPreferredSize(new Dimension(430, 300));
        scTesto.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(scTesto);
        JLabel nota = new JLabel("Puoi correggere il testo qui sopra prima di creare l'audio.");
        nota.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(nota);
 
        // PASSO 2 - generazione: cursore della velocita' della voce + bottone "Genera audio".
        destra.add(titolo("2. Genera l'audio"));
        JPanel pv = new JPanel(new BorderLayout(8, 0));
        pv.add(new JLabel("Velocita' voce:"), BorderLayout.WEST);
        pv.add(velocita, BorderLayout.CENTER);
        pv.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(pv);
        JPanel pg = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        pg.add(btnGenera);
        pg.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(pg);
 
        // PASSO 3 - ascolto: elenco degli audio (il renderer personalizzato mostra solo il nome del file, non il percorso completo)
        // e controlli del lettore.
        destra.add(titolo("3. Ascolta"));
        listaTracce.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
                return super.getListCellRendererComponent(l, ((File) v).getName(), i, s, f);
            }
        });
        JScrollPane sc2 = new JScrollPane(listaTracce);
        sc2.setPreferredSize(new Dimension(430, 130));
        sc2.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(sc2);
 
        // Pulsanti del lettore: precedente, Play/Pausa, Stop, successivo e casella "Ripeti"; sotto, il bottone per eliminare la traccia.
        JPanel lettore = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        JButton btnPrec = new JButton("<<");
        JButton btnPlay = new JButton("Play / Pausa");
        JButton btnStop = new JButton("Stop");
        JButton btnSucc = new JButton(">>");
        JButton btnElim = new JButton("Elimina traccia");
        lettore.add(btnPrec);
        lettore.add(btnPlay);
        lettore.add(btnStop);
        lettore.add(btnSucc);
        lettore.add(ripeti);
        lettore.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(lettore);
        JPanel l2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        l2.add(btnElim);
        l2.setAlignmentX(Component.LEFT_ALIGNMENT);
        destra.add(l2);
 
        // Montaggio finale: colonna sinistra al centro, colonna destra a est, barra inferiore (Apri foto + stato) a sud.
        radice.add(sinistra, BorderLayout.CENTER);
        radice.add(destra, BorderLayout.EAST);
 
        JPanel basso = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        basso.add(btnApri);
        basso.add(stato);
        radice.add(basso, BorderLayout.SOUTH);
 
        // ---- azioni
        // Collegamento dei bottoni ai metodi, con espressioni lambda ("quando viene premuto, esegui ...").
        // Il doppio click su una traccia della lista la riproduce.
        btnApri.addActionListener(e -> apriFoto());
        btnRileva.addActionListener(e -> rilevaEAggiorna());
        btnGenera.addActionListener(e -> generaAudio());
        btnPlay.addActionListener(e -> playPausa());
        btnStop.addActionListener(e -> fermaClip());
        btnPrec.addActionListener(e -> vaiA(indiceCorrente - 1));
        btnSucc.addActionListener(e -> vaiA(indiceCorrente + 1));
        btnElim.addActionListener(e -> eliminaTraccia());
        listaTracce.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && listaTracce.getSelectedIndex() >= 0) {
                    riproduci(listaTracce.getSelectedIndex());
                }
            }
        });
    }
 
    // Crea un titolo di sezione (grassetto, corpo 14) allineato a sinistra.
    private JLabel titolo(String s) {
        JLabel l = new JLabel(s);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 14f));
        l.setBorder(BorderFactory.createEmptyBorder(12, 0, 4, 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
 
    // Scrive nella riga di stato. Usa invokeLater perche' puo' essere chiamato da thread in background: in Swing la grafica
    // va modificata solo dal thread dell'interfaccia (Event Dispatch Thread).
    private void messaggio(String testo) {
        SwingUtilities.invokeLater(() -> stato.setText(testo));
    }
 
    // Mostra una finestra di avviso con il messaggio (da chiamare dal thread dell'interfaccia).
    private void errore(String m) {
        JOptionPane.showMessageDialog(this, m, "Attenzione", JOptionPane.WARNING_MESSAGE);
    }
 
    // ------------------------------------------------------------------ apertura foto sceglie e carica l'immagine + poi avvia OCR 
    // Sceglie e carica la foto, poi avvia l'OCR in un thread separato (cosi' la finestra non si blocca).
    private void apriFoto() {
        // Finestra di scelta del file, limitata a jpg, jpeg, png, bmp. Se l'utente annulla, il metodo termina.
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Scegli la foto della pagina");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Immagini (jpg, png, bmp)", "jpg", "jpeg", "png", "bmp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            // Lettura dell'immagine: se ImageIO restituisce null il formato non e' supportato.
            // Se va bene si azzerano parole e testo precedenti e si mostra la nuova foto.
            BufferedImage img = ImageIO.read(fc.getSelectedFile());
            if (img == null) {
                throw new IOException("Formato immagine non supportato.");
            }
            immagine = img;
            parole = new ArrayList<>();
            testoLetto.setText("");
            pannelloFoto.imposta(immagine, parole);
        } catch (IOException ex) {
            errore("Non riesco ad aprire la foto: " + ex.getMessage());
            return;
        }
        // Durante l'OCR il bottone e' disabilitato, per evitare avvii multipli.
        btnApri.setEnabled(false);
        messaggio("Lettura del testo (OCR) in corso, puo' richiedere qualche secondo...");
        // Thread separato "ocr": esegue il lavoro lento (Tesseract). Quando finisce, torna al thread grafico con invokeLater:
        //   - se non c'e' testo avvisa l'utente; altrimenti rileva l'evidenziato e mostra il testo;
        //   - se c'e' un errore lo mostra;
        //   - in ogni caso (finally) riabilita il bottone "Apri foto".
        final BufferedImage daLeggere = immagine;
        new Thread(() -> {
            try {
                List<Parola> lette = ocr(daLeggere);
                SwingUtilities.invokeLater(() -> {
                    parole = lette;
                    if (lette.isEmpty()) {
                        messaggio("Nessun testo trovato nella foto.");
                        errore("Non ho trovato testo leggibile nella foto. Prova con una foto piu' nitida e ben illuminata.");
                        return;
                    }
                    rilevaEAggiorna();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    errore(ex.getMessage());
                    messaggio("OCR non riuscito.");
                });
            } finally {
                SwingUtilities.invokeLater(() -> btnApri.setEnabled(true));
            }
        }, "ocr").start();
    }
 
    /**
     * Prepara la foto per l'OCR:lettura della foto , trasformazione in scala di grigi 
     */
    static BufferedImage preparaPerOcr(BufferedImage src, double[] fattore) {
        // Pipeline di pulizia (migliora il riconoscimento di Tesseract), in 5 passi:
        //   1) conversione in scala di grigi;
        //   2) stima della luminosita' della carta, blocco per blocco;
        //   3) normalizzazione: ogni pixel viene diviso per la luminosita' locale della carta, cosi' spariscono ombre e luce irregolare;
        //   4) aumento del contrasto: il 2% di pixel piu' scuri diventa nero;
        //   5) ridimensionamento a una larghezza adatta a Tesseract (2200-3200 pixel).
        // `fattore[0]` e' un parametro "di uscita": restituisce di quanto e' stata ingrandita/rimpicciolita la foto, per poter
        // riportare le coordinate delle parole sulla foto originale.
        int W = src.getWidth();
        int H = src.getHeight();
        // 1) Scala di grigi: media pesata 0.299 R + 0.587 G + 0.114 B (calcolata con interi: 299, 587, 114 diviso 1000),
        //    dove i pesi rispecchiano la sensibilita' dell'occhio ai tre colori.
        int[] grigio = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int rgb = src.getRGB(x, y);
                grigio[y * W + x] = (299 * ((rgb >> 16) & 255) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255)) / 1000;
            }
        }
 
        // livello della carta in ogni blocco: media dei pixel piu' chiari della media del blocco
        // 2) La foto e' divisa in blocchi quadrati di lato B (almeno 24 pixel, circa 1/40 del lato minore).
        //    Per ogni blocco si calcola la media; poi la media dei soli pixel PIU' CHIARI della media: e' il livello della "carta"
        //    (l'inchiostro scuro non lo abbassa). Risultato: la griglia `sfondo`.
        int B = Math.max(24, Math.min(W, H) / 40);
        int bw = (W + B - 1) / B;
        int bh = (H + B - 1) / B;
        float[] sfondo = new float[bw * bh];
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                int xa = bx * B;
                int ya = by * B;
                int xb = Math.min(W, xa + B);
                int yb = Math.min(H, ya + B);
                long somma = 0;
                int n = 0;
                for (int y = ya; y < yb; y++) {
                    for (int x = xa; x < xb; x++) {
                        somma += grigio[y * W + x];
                        n++;
                    }
                }
                float media = n == 0 ? 255f : somma / (float) n;
                long somma2 = 0;
                int n2 = 0;
                for (int y = ya; y < yb; y++) {
                    for (int x = xa; x < xb; x++) {
                        int v = grigio[y * W + x];
                        if (v >= media) {
                            somma2 += v;
                            n2++;
                        }
                    }
                }
                sfondo[by * bw + bx] = n2 == 0 ? media : somma2 / (float) n2;
            }
        }
 
        // normalizzazione con interpolazione bilineare dello sfondo
        // 3) Normalizzazione: per ogni pixel si ricava la luminosita' locale della carta interpolando (in modo bilineare) tra i blocchi
        //    vicini, poi si calcola grigio * 255 / sfondo (con sfondo minimo 40, per non dividere per valori troppo piccoli).
        //    Un pixel chiaro come la carta diventa circa 255 (bianco), l'inchiostro resta scuro. Intanto si costruisce l'istogramma.
        int[] norm = new int[W * H];
        int[] istogramma = new int[256];
        for (int y = 0; y < H; y++) {
            float gy = Math.max(0f, Math.min(bh - 1, y / (float) B - 0.5f));
            int y0 = (int) gy;
            int y1 = Math.min(bh - 1, y0 + 1);
            float ty = gy - y0;
            for (int x = 0; x < W; x++) {
                float gx = Math.max(0f, Math.min(bw - 1, x / (float) B - 0.5f));
                int x0 = (int) gx;
                int x1 = Math.min(bw - 1, x0 + 1);
                float tx = gx - x0;
                float alto = sfondo[y0 * bw + x0] * (1 - tx) + sfondo[y0 * bw + x1] * tx;
                float basso = sfondo[y1 * bw + x0] * (1 - tx) + sfondo[y1 * bw + x1] * tx;
                float bg = Math.max(40f, alto * (1 - ty) + basso * ty);
                int v = Math.min(255, Math.round(grigio[y * W + x] * 255f / bg));
                norm[y * W + x] = v;
                istogramma[v]++;
            }
        }
 
        // contrasto: il 2% piu' scuro diventa nero
        // 4) Contrasto: con l'istogramma si cerca il valore `basso` sotto cui cade il 2% dei pixel piu' scuri; poi si stira la scala in
        //    modo lineare: `basso` diventa 0 (nero) e 255 resta 255. `basso` e' limitato a 200 per non esagerare.
        long soglia = (long) (W * (long) H * 0.02);
        long acc = 0;
        int basso = 0;
        for (int v = 0; v < 256; v++) {
            acc += istogramma[v];
            if (acc >= soglia) {
                basso = v;
                break;
            }
        }
        basso = Math.min(basso, 200);
 
        // Costruzione dell'immagine pulita (`piatta`) applicando lo stiramento del contrasto a ogni pixel.
        BufferedImage piatta = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int v = (norm[y * W + x] - basso) * 255 / (255 - basso);
                v = Math.max(0, Math.min(255, v));
                piatta.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
 
        // risoluzione: Tesseract lavora bene con pagine larghe 2200-3200 pixel
        // 5) Ridimensionamento: Tesseract lavora meglio con pagine larghe 2200-3200 pixel. Se la foto e' piu' stretta si ingrandisce
        //    (al massimo 3 volte), se e' piu' larga si riduce. Se la differenza e' trascurabile (meno dell'1%) si restituisce l'immagine cosi' com'e'.
        double f = 1.0;
        if (W < 2200) {
            f = Math.min(3.0, 2200.0 / W);
        } else if (W > 3200) {
            f = 3200.0 / W;
        }
        fattore[0] = f;
        if (Math.abs(f - 1.0) < 0.01) {
            return piatta;
        }
        // Ridisegno alla nuova dimensione con interpolazione bicubica (migliore qualita').
        BufferedImage scalata = new BufferedImage((int) Math.round(W * f), (int) Math.round(H * f),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scalata.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(piatta, 0, 0, scalata.getWidth(), scalata.getHeight(), null);
        g.dispose();
        return scalata;
    }
 
    /** Cerca Tesseract nei percorsi di installazione abituali; altrimenti usa il PATH. */
    static String trovaTesseract() {
        // Percorsi tipici di installazione di Tesseract su Windows, macOS (Homebrew) e Linux.
        String[] candidati = {
                "C:\\Program Files\\Tesseract-OCR\\tesseract.exe",
                "C:\\Program Files (x86)\\Tesseract-OCR\\tesseract.exe",
                System.getProperty("user.home") + "\\AppData\\Local\\Programs\\Tesseract-OCR\\tesseract.exe",
                "/opt/homebrew/bin/tesseract",
                "/usr/local/bin/tesseract",
                "/usr/bin/tesseract"
        };
        // Si usa il primo percorso in cui il file esiste davvero.
        for (String c : candidati) {
            if (new File(c).isFile()) {
                return c;
            }
        }
        // Se non e' stato trovato in nessun percorso noto si usa solo il nome del programma: funziona se Tesseract e' nel PATH del sistema.
        return "tesseract";
    }

    /** individua la cartella dei dati linguistici e verifica che contengs il modello in italiano*/
    static File trovaTessdata() {
        String env = System.getenv("TESSDATA_PREFIX");
        // Cartelle in ordine di priorita':
        //   1) quella di StudyAudio nella cartella dell'utente;
        //   2) la variabile d'ambiente TESSDATA_PREFIX (puo' essere null);
        //   3) le installazioni standard su Windows, macOS e Linux.
        // (Il primo percorso usa il separatore di Windows: sugli altri sistemi semplicemente non esiste.)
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
        // Si sceglie la prima cartella che contiene il file ita.traineddata (il modello della lingua italiana).
        for (String c : candidati) {
            if (c != null && new File(c, "ita.traineddata").isFile()) {
                return new File(c);
            }
        }
        // Nessuna cartella adatta trovata: il chiamante (ocr) segnalera' l'errore.
        return null;
    }
 
    /** riconosce il testo della foto con tesseract e salva le parole leggibile nella loro posizione  */
    static List<Parola> ocr(BufferedImage originale) throws Exception {
        // Fase 1 - pulizia della foto. Se la foto e' cosi' grande da esaurire la memoria (OutOfMemoryError) si usa l'originale senza pulizia.
        double[] fattore = {1.0};
        BufferedImage pulita;
        try {
            pulita = preparaPerOcr(originale, fattore);
        } catch (OutOfMemoryError e) {
            pulita = originale;   // foto enorme: si usa cosi' com'e'
            fattore[0] = 1.0;
        }
        // f = fattore di scala applicato alla foto: servira' per riportare le coordinate delle parole sulla foto originale.
        final double f = fattore[0];
 
        // Fase 2 - serve il modello della lingua italiana: senza di esso l'OCR non puo' partire.
        File tessdata = trovaTessdata();
        if (tessdata == null) {
            throw new Exception("Modello OCR italiano non trovato. Verifica l'installazione dei dati ita.traineddata.");
        }

        // Fase 3 - file temporanei: `tmp` contiene la foto pulita in formato PNG da dare a Tesseract, `output` riceve il risultato dell'OCR.
        // Entrambi vengono cancellati nel blocco finally.
        Path tmp = Files.createTempFile("studyaudio_", ".png");
        Path output = Files.createTempFile("studyaudio_ocr_", ".txt");
        try {
            ImageIO.write(pulita, "png", tmp.toFile());
            // Fase 4 - si lancia Tesseract come programma esterno. Argomenti:
            //   stdout                    -> il risultato va sull'output standard (qui rediretto su file)
            //   --tessdata-dir <cartella> -> dove trovare i modelli delle lingue
            //   -l ita                    -> lingua italiana
            //   --psm 3                   -> riconoscimento automatico dell'impaginazione della pagina
            //   --dpi 300                 -> risoluzione dichiarata dell'immagine
            //   -c tessedit_create_tsv=1  -> formato TSV: una riga per elemento, con posizione, affidabilita' e testo
            ProcessBuilder pb = new ProcessBuilder(trovaTesseract(), tmp.toString(), "stdout",
                    "--tessdata-dir", tessdata.getAbsolutePath(),
                    "-l", "ita", "--psm", "3", "--dpi", "300",
                    "-c", "tessedit_create_tsv=1");
            // Errori e output sono uniti e scritti nel file temporaneo: cosi' il processo non puo' bloccarsi con un buffer pieno mentre
            // si aspetta il timeout, e gli eventuali messaggi d'errore finiscono nella diagnostica.
            pb.redirectErrorStream(true);
            pb.redirectOutput(output.toFile());
            Process p;
            try {
                p = pb.start();
            } catch (IOException e) {
                throw new Exception("Tesseract non trovato. Installalo e riprova (vedi istruzioni).");
            }
            // Attesa massima di 90 secondi: se Tesseract non finisce, lo si termina con destroyForcibly().
            if (!p.waitFor(90, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new Exception("L'OCR sta impiegando troppo tempo. Prova una foto piu' piccola o ritagliata sulla pagina.");
            }

            // Fase 5 - lettura del file TSV. Colonne: 0 livello, 1 pagina, 2 blocco, 3 paragrafo, 4 riga, 5 parola,
            // 6 left, 7 top, 8 width, 9 height, 10 conf (affidabilita' 0-100), 11 testo.
            // Si usano solo le righe di livello 5 (= singole parole). Le altre righe, se non vuote, vanno in `diagnostica`
            // (massimo 4): servono a spiegare un eventuale errore.
            List<Parola> risultato = new ArrayList<>();
            List<String> diagnostica = new ArrayList<>();
            try (BufferedReader r = Files.newBufferedReader(output, StandardCharsets.UTF_8)) {
                String riga;
                while ((riga = r.readLine()) != null) {
                    String[] c = riga.split("\t", -1);
                    if (c.length < 12 || !"5".equals(c[0])) {
                        if (!riga.isBlank() && diagnostica.size() < 4) {
                            diagnostica.add(riga);
                        }
                        continue;
                    }
                    // Si scartano i testi senza lettere o numeri (simboli isolati) e le parole con affidabilita' inferiore a 35 (quasi sempre rumore).
                    String t = c[11].trim();
                    if (t.isEmpty() || !t.matches(".*[\\p{L}\\p{N}].*")) {
                        continue;   // niente simboli isolati
                    }
                    try {
                        if (Double.parseDouble(c[10]) < 35) {
                            continue;   // lettura poco sicura: quasi sempre rumore
                        }
                        // Si crea la parola: struttura (blocco/paragrafo/riga) e rettangolo, con le coordinate divise per f per tornare
                        // alla scala della foto originale.
                        Parola w = new Parola();
                        w.blocco = Integer.parseInt(c[2]);
                        w.paragrafo = Integer.parseInt(c[3]);
                        w.riga = Integer.parseInt(c[4]);
                        w.x = (int) Math.round(Integer.parseInt(c[6]) / f);
                        w.y = (int) Math.round(Integer.parseInt(c[7]) / f);
                        w.w = (int) Math.round(Integer.parseInt(c[8]) / f);
                        w.h = (int) Math.round(Integer.parseInt(c[9]) / f);
                        w.testo = t;
                        risultato.add(w);
                    } catch (NumberFormatException e) {
                        // riga non valida: si salta
                    }
                }
            }
            // Se Tesseract e' uscito con errore e non ha trovato nessuna parola, si segnala l'errore (con le righe diagnostiche).
            int codice = p.exitValue();
            if (codice != 0 && risultato.isEmpty()) {
                String dettaglio = diagnostica.isEmpty() ? "" : " Dettaglio: " + String.join(" ", diagnostica);
                throw new Exception("Tesseract non e' riuscito a leggere la foto." + dettaglio);
            }
            return risultato;
        } finally {
            // In ogni caso (successo o errore) i file temporanei vengono cancellati.
            Files.deleteIfExists(tmp);
            Files.deleteIfExists(output);
        }
    }
 
    // ------------------------------------------------------------------ pulizia del testo
    /** Toglie i numeri di riga/nota e i numeretti attaccati alle parole. */
    static String pulisciParola(String t) {
        // Un numero isolato di 1-3 cifre (numero di riga o di nota) viene scartato.
        // Poi si tolgono 1-2 cifre attaccate alla fine di una parola, dopo una lettera o un segno di punteggiatura (richiami di nota).
        String s = t.trim();
        if (s.matches("\\d{1,3}")) {
            return "";
        }
        return s.replaceAll("(?<=[\\p{L}.,;:!?)])\\d{1,2}(?=[.,;:!?)]*$)", "");
    }
 
    /** Ricompone il testo di un gruppo di parole, unendo quelle spezzate col trattino a fine riga. */
    static String ricomponi(List<Parola> parole, List<Integer> idx) {
        StringBuilder sb = new StringBuilder();
        // idx = indici delle parole da unire, nell'ordine. `trattino` ricorda se la parola precedente finiva con "-";
        // `rigaPrec` e' la riga di quella parola.
        boolean trattino = false;
        int rigaPrec = -1;
        for (int w : idx) {
            Parola p = parole.get(w);
            String c = pulisciParola(p.testo);
            if (c.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                // Parola spezzata a fine riga (es. "esem-" e "pio" sulla riga dopo): si toglie il trattino e le due parti si uniscono
                // senza spazio. In tutti gli altri casi si mette uno spazio normale.
                if (trattino && p.riga != rigaPrec) {
                    sb.setLength(sb.length() - 1);
                } else {
                    sb.append(' ');
                }
            }
            sb.append(c);
            trattino = c.length() > 1 && c.endsWith("-");
            rigaPrec = p.riga;
        }
        return sb.toString();
    }
 
    /** Tutto il testo della pagina, un paragrafo per volta, nell'ordine di lettura trovato dall'OCR. */
    static String testoCompleto(List<Parola> parole) {
        // Raggruppa le parole in paragrafi: quando la parola successiva appartiene a un altro blocco o paragrafo (oppure e' l'ultima)
        // il gruppo e' completo: viene ricomposto con ricomponi() e aggiunto. I paragrafi sono separati da una riga vuota.
        List<String> paragrafi = new ArrayList<>();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < parole.size(); i++) {
            idx.add(i);
            boolean fine = i == parole.size() - 1
                    || parole.get(i + 1).blocco != parole.get(i).blocco
                    || parole.get(i + 1).paragrafo != parole.get(i).paragrafo;
            if (fine) {
                String t = ricomponi(parole, idx);
                if (!t.isEmpty()) {
                    paragrafi.add(t);
                }
                idx.clear();
            }
        }
        return String.join("\n\n", paragrafi);
    }
 
    // ------------------------------------------------------------------ rilevamento evidenziato
    // Decide cosa leggere e aggiorna l'interfaccia. Si chiama dopo l'OCR, quando si preme "Rileva di nuovo" o si cambia la casella.
    //   1) azzera i segni; 2) se la casella e' attiva, cerca evidenziato/sottolineato (rileva) e ricava le frasi (raggruppa);
    //   3) controllo di buon senso: se le parole marcate sono meno di 3, piu' del 35% del totale, o le frasi sono piu' di 20,
    //      e' quasi certamente rumore (o pagina tutta colorata): si scartano e si leggera' tutto il testo;
    //   4) aggiorna testo, titolo, messaggio di stato e disegno della foto.
    private void rilevaEAggiorna() {
        if (immagine == null || parole.isEmpty()) {
            return;
        }
        for (Parola p : parole) {
            p.marcata = false;
        }
        List<String> frasi = new ArrayList<>();
        if (cercaEvidenziato.isSelected()) {
            rileva(immagine, parole, sensibilita.getValue());
            int marcate = 0;
            for (Parola p : parole) {
                if (p.marcata) {
                    marcate++;
                }
            }
            frasi = raggruppa(parole);
            // controlli di buon senso: troppo poco o troppo = e' rumore, non evidenziatore
            if (marcate < 3 || marcate > parole.size() * 0.35 || frasi.size() > 20) {
                frasi.clear();
            }
            if (frasi.isEmpty()) {
                for (Parola p : parole) {
                    p.marcata = false;
                }
            }
        }
 
        // Caso A: ci sono parti evidenziate -> si leggono solo quelle (separate da una riga vuota).
        // Caso B: non ce ne sono -> si legge tutto il testo della pagina.
        if (!frasi.isEmpty()) {
            testoLetto.setText(String.join("\n\n", frasi));
            etichettaTesto.setText("1. Parti evidenziate (leggo solo queste)");
            messaggio("Trovate " + frasi.size() + " parti evidenziate/sottolineate: le leggero' in un unico blocco.");
        } else {
            String tutto = testoCompleto(parole);
            testoLetto.setText(tutto);
            etichettaTesto.setText("1. Tutto il testo della pagina (leggo tutto)");
            messaggio(tutto.isEmpty()
                    ? "Non ho trovato testo: prova con una foto piu' nitida."
                    : "Nessuna parte evidenziata: leggero' tutto il testo. Controllalo e correggilo se serve.");
        }
        // Cursore all'inizio del testo e ridisegno della foto con le parole marcate.
        testoLetto.setCaretPosition(0);
        pannelloFoto.imposta(immagine, parole);
    }
 
    /** Saturazione tipica della carta (mediana dei pixel chiari): evita di scambiare carta ingiallita per evidenziatore. */
    static float saturazioneCarta(BufferedImage img) {
        int W = img.getWidth();
        int H = img.getHeight();
        // Si esamina un pixel ogni `passo` (una griglia), per essere veloci. Si considerano solo i pixel luminosi (luminosita' > 0.6 in HSB =
        // tonalita', saturazione, luminosita'), cioe' la carta, e si prende la MEDIANA delle loro saturazioni (ordinando e scegliendo
        // l'elemento centrale): e' il "colore di base" della carta. Serve a non scambiare una carta giallina per evidenziatore.
        int passo = Math.max(4, Math.min(W, H) / 150);
        float[] hsb = new float[3];
        List<Float> valori = new ArrayList<>();
        for (int y = 0; y < H; y += passo) {
            for (int x = 0; x < W; x += passo) {
                int rgb = img.getRGB(x, y);
                Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, hsb);
                if (hsb[2] > 0.6f) {
                    valori.add(hsb[1]);
                }
            }
        }
        if (valori.isEmpty()) {
            return 0f;
        }
        Collections.sort(valori);
        return valori.get(valori.size() / 2);
    }
 
    /** Segna le parole coperte da evidenziatore o con una linea sottile e continua sotto. */
    static void rileva(BufferedImage img, List<Parola> parole, int sens) {
        // Soglie che dipendono dalla sensibilita' (0-100); piu' sensibilita' = soglie piu' basse = si riconosce di piu' (ma si rischia di sbagliare):
        //   satMin    = saturazione minima per considerare un pixel "da evidenziatore": 0.45 (sens. 0) -> 0.15 (sens. 100)
        //   satSoglia = almeno la saturazione della carta + 0.18 (cosi' la carta ingiallita non conta)
        //   fraz      = quanta parte della larghezza della parola deve coprire la linea di sottolineatura: 90% -> 60%
        float satMin = 0.45f - sens * 0.003f;                       // piu' sensibilita' = soglia piu' bassa
        float satSoglia = Math.max(satMin, saturazioneCarta(img) + 0.18f);
        float fraz = 0.90f - sens * 0.003f;                         // lunghezza minima della linea
        int W = img.getWidth();
        int H = img.getHeight();
        float[] hsb = new float[3];
 
        for (Parola p : parole) {
            p.marcata = false;
            // Per ogni parola si esamina il suo rettangolo (limitato ai bordi della foto; se e' vuoto si passa alla parola successiva).
            int x0 = Math.max(0, p.x);
            int x1 = Math.min(W, p.x + p.w);
            int y0 = Math.max(0, p.y);
            int y1 = Math.min(H, p.y + p.h);
            if (x1 <= x0 || y1 <= y0) {
                continue;
            }
 
            // evidenziatore: pixel colorati e luminosi (giallo, verde, rosa, arancio)
            // Si contano i pixel "fluo" (colori da evidenziatore, vedi eFluo) dentro il rettangolo della parola.
            int fluo = 0;
            int totale = 0;
            for (int y = y0; y < y1; y++) {
                for (int x = x0; x < x1; x++) {
                    int rgb = img.getRGB(x, y);
                    Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, hsb);
                    totale++;
                    if (eFluo(hsb, satSoglia)) {
                        fluo++;
                    }
                }
            }
            // La parola e' evidenziata se oltre il 40% dei pixel del suo rettangolo ha il colore di un evidenziatore.
            boolean evidenziata = totale > 0 && fluo / (float) totale > 0.40f;
 
            // sottolineatura: riga scura SOTTILE e CONTINUA sotto la parola (le lettere hanno interruzioni)
            // Sottolineatura: si guarda la fascia di pixel SOTTO la parola (alta circa il 45% dell'altezza della parola).
            // Per ogni riga di pixel si cerca la sequenza continua piu' lunga di pixel scuri (media RGB < 110). Se copre almeno `fraz`
            // della larghezza della parola, quella riga fa parte di una linea. `spessore` conta le righe consecutive "linea":
            // una vera sottolineatura e' sottile e continua (le lettere invece hanno interruzioni).
            int fascia = Math.max(3, Math.round(p.h * 0.45f));
            int maxSpessore = Math.max(6, Math.round(p.h * 0.4f));
            int yMax = Math.min(H, y1 + 1 + fascia);
            int spessore = 0;
            for (int y = y1 + 1; y < yMax; y++) {
                int migliore = 0;
                int corrente = 0;
                for (int x = x0; x < x1; x++) {
                    int rgb = img.getRGB(x, y);
                    int media = (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255)) / 3;
                    if (media < 110) {
                        corrente++;
                        if (corrente > migliore) {
                            migliore = corrente;
                        }
                    } else {
                        corrente = 0;
                    }
                }
                if (migliore / (float) (x1 - x0) >= fraz) {
                    spessore++;
                } else if (spessore > 0) {
                    break;
                }
            }
            // Sottolineata se c'e' una linea ma non troppo spessa (massimo il 40% dell'altezza, almeno 6 pixel) e la parola ha almeno 3 caratteri:
            // una banda spessa sarebbe testo o altro. Una parola e' "marcata" se e' evidenziata oppure sottolineata.
            boolean sottolineata = spessore > 0 && spessore <= maxSpessore && p.testo.length() >= 3;
            p.marcata = evidenziata || sottolineata;
        }
 
        // parole corte (di, e, il...) tra due parole marcate sulla stessa riga: fanno parte della frase
        // Una parola non marcata, con vicine marcate prima e dopo, di al massimo 3 caratteri e sulla stessa riga
        // (differenza verticale minore della sua altezza) diventa marcata: cosi' "di", "e", "il" restano dentro la frase evidenziata.
        for (int i = 1; i < parole.size() - 1; i++) {
            Parola a = parole.get(i - 1);
            Parola p = parole.get(i);
            Parola b = parole.get(i + 1);
            if (!p.marcata && a.marcata && b.marcata && p.testo.length() <= 3
                    && Math.abs(a.y - p.y) < p.h && Math.abs(b.y - p.y) < p.h) {
                p.marcata = true;
            }
        }
    }
 
    private static boolean eFluo(float[] hsb, float satMin) {
        // hsb = {tonalita' (0-1), saturazione, luminosita'}. Si scartano subito i pixel poco saturi o scuri.
        // Poi si accettano le tonalita' tipiche degli evidenziatori:
        //   giallo 0.10-0.20 | arancio 0.04-0.10 (ma con saturazione maggiore, perche' la pelle ha tonalita' simili) |
        //   verde 0.20-0.45 | rosa 0.82-0.97
        float h = hsb[0];
        float s = hsb[1];
        float b = hsb[2];
        if (s < satMin || b < 0.6f) {
            return false;
        }
        boolean giallo = h >= 0.10f && h <= 0.20f;
        boolean arancio = h >= 0.04f && h < 0.10f && s >= satMin + 0.20f;   // la pelle e' in questo intervallo
        boolean verde = h > 0.20f && h <= 0.45f;
        boolean rosa = h >= 0.82f && h <= 0.97f;
        return giallo || arancio || verde || rosa;
    }
 
    /** Unisce le parole marcate consecutive in frasi (scartando quelle troppo corte o piene di simboli). */
    static List<String> raggruppa(List<Parola> parole) {
        List<String> frasi = new ArrayList<>();
        // Scorre le parole: finche' sono marcate le accumula in `corrente`; appena trova una parola non marcata (o la fine della lista,
        // per questo i <= size) chiude la frase con ricomponi(). La frase si tiene solo se ha almeno 6 lettere e le lettere sono almeno
        // il 70% dei caratteri: si scartano cosi' i pezzi fatti di simboli o numeri.
        List<Integer> corrente = new ArrayList<>();
        for (int i = 0; i <= parole.size(); i++) {
            if (i < parole.size() && parole.get(i).marcata) {
                corrente.add(i);
            } else if (!corrente.isEmpty()) {
                String f = ricomponi(parole, corrente);
                String lettere = f.replaceAll("[^\\p{L}]", "");
                if (lettere.length() >= 6 && lettere.length() >= f.length() * 0.7) {
                    frasi.add(f);
                }
                corrente.clear();
            }
        }
        return frasi;
    }
 
    // ------------------------------------------------------------------ generazione audio
    // Prepara il testo e crea l'audio in un thread separato.
    //   1) Pulizia: le righe vuote si scartano; se una riga non finisce con . ! ? ; : si aggiunge un punto, cosi' la voce fa una pausa
    //      tra un pezzo e l'altro; poi le righe si uniscono con spazi.
    //   2) Se non c'e' testo, errore.
    //   3) Velocita': il cursore (75-150) diventa un moltiplicatore (0.75-1.5).
    //   4) Thread "tts": crea la cartella, nome del file = data e ora + estensione, chiama sintetizza(), poi aggiunge la traccia
    //      alla lista (nel thread grafico) e la seleziona.
    private void generaAudio() {
        StringBuilder sb = new StringBuilder();
        for (String riga : testoLetto.getText().split("\\R")) {
            String r = riga.trim();
            if (r.isEmpty()) {
                continue;
            }
            if (!r.matches(".*[.!?;:]$")) {
                r += ".";   // la pausa tra un pezzo e l'altro
            }
            sb.append(r).append(' ');
        }
        final String testo = sb.toString().trim();
        if (testo.isEmpty()) {
            errore("Non c'e' testo da leggere. Apri una foto o scrivi il testo nella casella.");
            return;
        }
        // Velocita' della voce: dal valore del cursore (75-150) a un moltiplicatore (0.75-1.5).
        final double vel = velocita.getValue() / 100.0;
        btnGenera.setEnabled(false);
        messaggio("Creo l'audio...");
        new Thread(() -> {
            try {
                // Lavoro lento nel thread "tts": crea la cartella se manca, genera il nome del file con data e ora (yyyyMMdd_HHmmss),
                // sintetizza la voce e poi aggiorna la lista dalla parte grafica (invokeLater).
                cartella.mkdirs();
                String nome = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date()) + estensione();
                File out = new File(cartella, nome);
                sintetizza(testo, out, vel);
                SwingUtilities.invokeLater(() -> {
                    modelloTracce.addElement(out);
                    listaTracce.setSelectedIndex(modelloTracce.size() - 1);
                });
                messaggio("Audio pronto: " + out.getName() + " (cartella " + cartella.getAbsolutePath() + ")");
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> errore("Audio non creato: " + ex.getMessage()));
            } finally {
                SwingUtilities.invokeLater(() -> btnGenera.setEnabled(true));
            }
        }, "tts").start();
    }
 
    // Nome del sistema operativo in minuscolo (es. "windows 11", "mac os x", "linux").
    private static String sistema() {
        return System.getProperty("os.name", "").toLowerCase();
    }
 
    // Formato del file audio: .aiff su macOS (il comando say produce AIFF), .wav sugli altri sistemi.
    private static String estensione() {
        return sistema().contains("mac") ? ".aiff" : ".wav";
    }
 
    /** Crea il file audio con la voce italiana del sistema operativo. */
    static void sintetizza(String testo, File uscita, double vel) throws Exception {
        // Il testo viene scritto in un file temporaneo UTF-8 e passato al motore vocale: cosi' si evitano problemi di virgolette,
        // accenti e lunghezza della riga di comando. Poi si costruisce il comando specifico del sistema operativo.
        Path txt = Files.createTempFile("studyaudio_", ".txt");
        try {
            Files.write(txt, testo.getBytes(StandardCharsets.UTF_8));
            String os = sistema();
            List<String> cmd;
            // WINDOWS: script PowerShell che usa System.Speech (la voce di sistema). `rate` va da -10 a 10: la velocita' 0.75-1.5 viene
            // convertita (1.0 -> 0, 0.75 -> -5, 1.5 -> 10). Lo script seleziona una voce italiana (it-IT; se non c'e' resta quella predefinita),
            // imposta la velocita', scrive su un file WAV e legge il testo del file temporaneo.
            if (os.contains("win")) {
                int rate = (int) Math.round((vel - 1.0) * 10.0 / 0.5);   // 0.75..1.5 -> circa -5..10
                rate = Math.max(-10, Math.min(10, rate));
                String script = "Add-Type -AssemblyName System.Speech;"
                        + "$s=New-Object System.Speech.Synthesis.SpeechSynthesizer;"
                        + "try{$s.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::NotSet,"
                        + "[System.Speech.Synthesis.VoiceAge]::NotSet,0,"
                        + "[System.Globalization.CultureInfo]::GetCultureInfo('it-IT'))}catch{};"
                        + "$s.Rate=" + rate + ";"
                        + "$s.SetOutputToWaveFile('" + uscita.getAbsolutePath() + "');"
                        + "$s.Speak([System.IO.File]::ReadAllText('" + txt + "',[System.Text.Encoding]::UTF8));"
                        + "$s.Dispose()";
                cmd = Arrays.asList("powershell", "-NoProfile", "-Command", script);
            // MACOS: comando `say` con la voce italiana "Alice"; -r = parole al minuto (175 * velocita'), -o = file di uscita, -f = file di testo.
            } else if (os.contains("mac")) {
                int wpm = (int) Math.round(175 * vel);
                cmd = Arrays.asList("say", "-v", "Alice", "-r", String.valueOf(wpm),
                        "-o", uscita.getAbsolutePath(), "-f", txt.toString());
            } else {
                // LINUX (e altri): espeak-ng con voce italiana (-v it); -s = parole al minuto (150 * velocita'), -w = file WAV di uscita, -f = file di testo.
                int wpm = (int) Math.round(150 * vel);
                cmd = Arrays.asList("espeak-ng", "-v", "it", "-s", String.valueOf(wpm),
                        "-w", uscita.getAbsolutePath(), "-f", txt.toString());
            }
            // Esecuzione del comando, con l'output scartato. Se il programma non esiste, errore "motore vocale non trovato".
            // Dopo l'attesa si controlla che il comando sia finito bene e che il file esista e non sia vuoto.
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            Process p;
            try {
                p = pb.start();
            } catch (IOException e) {
                throw new Exception("Motore vocale del sistema non trovato (vedi istruzioni).");
            }
            if (p.waitFor() != 0 || !uscita.exists() || uscita.length() == 0) {
                throw new Exception("il motore vocale non ha creato il file. "
                        + "Controlla che esista una voce italiana installata.");
            }
        } finally {
            // Il file temporaneo si cancella sempre.
            Files.deleteIfExists(txt);
        }
    }
 
    // ------------------------------------------------------------------ libreria + player
    // All'avvio carica nella lista gli audio gia' salvati (.wav e .aiff) in <cartella utente>/StudyAudio, in ordine di nome
    // (cioe' di data, perche' il nome contiene data e ora). Se la cartella non esiste, listFiles restituisce null e non si fa nulla.
    private void caricaLibreria() {
        File[] f = cartella.listFiles((d, n) -> n.endsWith(".wav") || n.endsWith(".aiff"));
        if (f == null) {
            return;
        }
        Arrays.sort(f);
        for (File x : f) {
            modelloTracce.addElement(x);
        }
    }
 
    // Elimina la traccia selezionata: se e' quella in riproduzione la ferma prima (altrimenti il file resterebbe bloccato),
    // chiede conferma e poi cancella il file dal disco e dalla lista.
    private void eliminaTraccia() {
        int i = listaTracce.getSelectedIndex();
        if (i < 0) {
            return;
        }
        if (i == indiceCorrente) {
            fermaClip();
        }
        File f = modelloTracce.get(i);
        if (JOptionPane.showConfirmDialog(this, "Eliminare " + f.getName() + "?",
                "Conferma", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            f.delete();
            modelloTracce.remove(i);
            indiceCorrente = -1;
        }
    }
 
    // Pulsante Play/Pausa. Se c'e' un audio caricato: se sta suonando va in pausa (clip.stop() mantiene la posizione),
    // altrimenti riprende (clip.start()). Se non c'e' nessun audio caricato, avvia la traccia selezionata (o la prima).
    private void playPausa() {
        if (clip != null) {
            if (clip.isRunning()) {
                clip.stop();                      // pausa: la posizione resta
                messaggio("In pausa");
            } else {
                clip.start();
                messaggio("In riproduzione: " + modelloTracce.get(indiceCorrente).getName());
            }
            return;
        }
        int i = listaTracce.getSelectedIndex();
        if (i < 0 && !modelloTracce.isEmpty()) {
            i = 0;
        }
        if (i >= 0) {
            riproduci(i);
        }
    }
 
    // Passa alla traccia i (usato dai pulsanti << e >>). Il calcolo ((i % n) + n) % n rende la lista circolare anche con indici negativi:
    // dalla prima si va all'ultima e viceversa.
    private void vaiA(int i) {
        if (modelloTracce.isEmpty()) {
            return;
        }
        int n = modelloTracce.size();
        riproduci(((i % n) + n) % n);
    }
 
    // Riproduce la traccia i: ferma quella attuale, apre il file con AudioSystem, crea un Clip (carica tutto l'audio in memoria),
    // lo seleziona nella lista e lo avvia. Il LineListener riceve gli eventi del Clip: quando arriva STOP e la posizione ha raggiunto
    // la fine, la traccia e' finita da sola (non e' stata fermata dall'utente) e si chiama trackFinita().
    private void riproduci(int i) {
        fermaClip();
        try {
            File f = modelloTracce.get(i);
            AudioInputStream audio = AudioSystem.getAudioInputStream(f);
            final Clip c = AudioSystem.getClip();
            c.open(audio);
            clip = c;
            indiceCorrente = i;
            listaTracce.setSelectedIndex(i);
            c.addLineListener(ev -> {
                if (ev.getType() == LineEvent.Type.STOP && c == clip
                        && c.getFramePosition() >= c.getFrameLength()) {
                    SwingUtilities.invokeLater(this::trackFinita);
                }
            });
            c.start();
            messaggio("In riproduzione: " + f.getName());
        } catch (Exception ex) {
            clip = null;
            errore("Non riesco a riprodurre il file: " + ex.getMessage());
        }
    }
 
    // A fine traccia: passa alla successiva; dopo l'ultima ricomincia da capo se "Ripeti" e' attivo, altrimenti si ferma ("Fine della lista").
    private void trackFinita() {
        int prossimo = indiceCorrente + 1;
        if (prossimo >= modelloTracce.size()) {
            if (ripeti.isSelected()) {
                prossimo = 0;
            } else {
                fermaClip();
                messaggio("Fine della lista.");
                return;
            }
        }
        riproduci(prossimo);
    }
 
    // Ferma e chiude il Clip (libera le risorse). Prima mette clip = null: cosi' il listener non scambia lo stop per una fine naturale della traccia.
    private void fermaClip() {
        Clip c = clip;
        clip = null;
        if (c != null) {
            c.stop();
            c.close();
        }
    }
 
    // ------------------------------------------------------------------ anteprima foto
    // Pannello personalizzato che disegna la foto adattata alle dimensioni disponibili e, sopra, un rettangolo colorato su ogni parola
    // marcata (cosi' si vede cosa e' stato riconosciuto come evidenziato o sottolineato).
    static class PannelloFoto extends JPanel {
        private BufferedImage img;
        private List<Parola> parole = new ArrayList<>();
 
        PannelloFoto() {
            setBackground(new Color(0x20242D));
            setPreferredSize(new Dimension(600, 500));
        }
 
        // Cambia foto e parole e chiede di ridisegnare il pannello (repaint).
        void imposta(BufferedImage i, List<Parola> p) {
            img = i;
            parole = p;
            repaint();
        }
 
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            // Si lavora su una copia del contesto grafico (create), cosi' le impostazioni non influenzano gli altri componenti; si libera con dispose().
            Graphics2D g = (Graphics2D) g0.create();
            if (img == null) {
                g.setColor(Color.LIGHT_GRAY);
                g.drawString("Qui compare la foto con le parti evidenziate trovate", 20, 30);
                g.dispose();
                return;
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            // s = fattore di scala che fa stare la foto nel pannello mantenendo le proporzioni (si prende il minore tra i rapporti di larghezza
            // e altezza). ox e oy sono gli scarti per centrarla.
            double s = Math.min(getWidth() / (double) img.getWidth(), getHeight() / (double) img.getHeight());
            int w = (int) (img.getWidth() * s);
            int h = (int) (img.getHeight() * s);
            int ox = (getWidth() - w) / 2;
            int oy = (getHeight() - h) / 2;
            g.drawImage(img, ox, oy, w, h, null);
            for (Parola p : parole) {
                if (!p.marcata) {
                    continue;
                }
                // Per ogni parola marcata: coordinate dalla foto originale alla scala del pannello; riempimento semitrasparente (alpha 80) + bordo.
                int x = ox + (int) (p.x * s);
                int y = oy + (int) (p.y * s);
                int ww = (int) (p.w * s);
                int hh = (int) (p.h * s);
                g.setColor(new Color(124, 140, 255, 80));
                g.fillRect(x, y, ww, hh);
                g.setColor(new Color(124, 140, 255));
                g.drawRect(x, y, ww, hh);
            }
            g.dispose();
        }
    }
 
    // ------------------------------------------------------------------ avvio
    // Punto di avvio: prova a usare l'aspetto nativo del sistema (se fallisce va bene quello standard).
    // La finestra viene creata con invokeLater, cioe' nel thread grafico di Swing (regola per le interfacce Swing).
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignorata) {
            // si usa l'aspetto predefinito
        }
        SwingUtilities.invokeLater(() -> new StudyAudio().setVisible(true));
    }
}
