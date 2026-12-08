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
 

public class StudyAudio extends JFrame {
 
    // ------------------------------------------------------------------ dati
    static class Parola {
        String testo;
        int x, y, w, h;       // posizione nella foto originale
        int blocco;           // colonna trovata dall'OCR
        int paragrafo;        // paragrafo dentro il blocco
        int riga;             // riga dentro il paragrafo
        boolean marcata;      // evidenziata o sottolineata
    }
 
    private BufferedImage immagine;
    private List<Parola> parole = new ArrayList<>();
    private final DefaultListModel<File> modelloTracce = new DefaultListModel<>();
    private final File cartella = new File(System.getProperty("user.home"), "StudyAudio");
 
    // ------------------------------------------------------------------ UI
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
    private Clip clip;
    private int indiceCorrente = -1;
 
    public StudyAudio() {
        super("Study Audio: dalle foto agli audio");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1150, 740);
        setLocationRelativeTo(null);
        costruisciInterfaccia();
        caricaLibreria();
    }
 
    private void costruisciInterfaccia() {
        JPanel radice = new JPanel(new BorderLayout(12, 12));
        radice.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setContentPane(radice);
 
        // ---- sinistra: foto + sensibilita
        JPanel sinistra = new JPanel(new BorderLayout(8, 8));
        cercaEvidenziato.addActionListener(e -> rilevaEAggiorna());
        sinistra.add(cercaEvidenziato, BorderLayout.NORTH);
        sinistra.add(pannelloFoto, BorderLayout.CENTER);
        JPanel barraSens = new JPanel(new BorderLayout(8, 0));
        barraSens.add(new JLabel("Sensibilita' evidenziatore:"), BorderLayout.WEST);
        barraSens.add(sensibilita, BorderLayout.CENTER);
        JButton btnRileva = new JButton("Rileva di nuovo");
        barraSens.add(btnRileva, BorderLayout.EAST);
        sinistra.add(barraSens, BorderLayout.SOUTH);
 
        // ---- destra: testo + audio + player
        JPanel destra = new JPanel();
        destra.setLayout(new BoxLayout(destra, BoxLayout.Y_AXIS));
        destra.setPreferredSize(new Dimension(430, 100));
 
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
 
        radice.add(sinistra, BorderLayout.CENTER);
        radice.add(destra, BorderLayout.EAST);
 
        JPanel basso = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        basso.add(btnApri);
        basso.add(stato);
        radice.add(basso, BorderLayout.SOUTH);
 
        // ---- azioni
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
 
    private JLabel titolo(String s) {
        JLabel l = new JLabel(s);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 14f));
        l.setBorder(BorderFactory.createEmptyBorder(12, 0, 4, 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
 
    private void messaggio(String testo) {
        SwingUtilities.invokeLater(() -> stato.setText(testo));
    }
 
    private void errore(String m) {
        JOptionPane.showMessageDialog(this, m, "Attenzione", JOptionPane.WARNING_MESSAGE);
    }
 
    // ------------------------------------------------------------------ foto + OCR
    private void apriFoto() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Scegli la foto della pagina");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Immagini (jpg, png, bmp)", "jpg", "jpeg", "png", "bmp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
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
        btnApri.setEnabled(false);
        messaggio("Lettura del testo (OCR) in corso, puo' richiedere qualche secondo...");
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
     * Prepara la foto per l'OCR: toglie le ombre (divide per lo sfondo locale), aumenta il contrasto
     * e porta la risoluzione a un valore adatto. fattore[0] = ingrandimento applicato.
     */
    static BufferedImage preparaPerOcr(BufferedImage src, double[] fattore) {
        int W = src.getWidth();
        int H = src.getHeight();
        int[] grigio = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int rgb = src.getRGB(x, y);
                grigio[y * W + x] = (299 * ((rgb >> 16) & 255) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255)) / 1000;
            }
        }
 
        // livello della carta in ogni blocco: media dei pixel piu' chiari della media del blocco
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
 
        BufferedImage piatta = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int v = (norm[y * W + x] - basso) * 255 / (255 - basso);
                v = Math.max(0, Math.min(255, v));
                piatta.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
 
        // risoluzione: Tesseract lavora bene con pagine larghe 2200-3200 pixel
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
        String[] candidati = {
                "C:\\Program Files\\Tesseract-OCR\\tesseract.exe",
                "C:\\Program Files (x86)\\Tesseract-OCR\\tesseract.exe",
                System.getProperty("user.home") + "\\AppData\\Local\\Programs\\Tesseract-OCR\\tesseract.exe",
                "/opt/homebrew/bin/tesseract",
                "/usr/local/bin/tesseract",
                "/usr/bin/tesseract"
        };
        for (String c : candidati) {
            if (new File(c).isFile()) {
                return c;
            }
        }
        return "tesseract";
    }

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
 
    /** Chiama Tesseract e legge le parole con le loro caselle (formato TSV). */
    static List<Parola> ocr(BufferedImage originale) throws Exception {
        double[] fattore = {1.0};
        BufferedImage pulita;
        try {
            pulita = preparaPerOcr(originale, fattore);
        } catch (OutOfMemoryError e) {
            pulita = originale;   // foto enorme: si usa cosi' com'e'
            fattore[0] = 1.0;
        }
        final double f = fattore[0];
 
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
            try {
                p = pb.start();
            } catch (IOException e) {
                throw new Exception("Tesseract non trovato. Installalo e riprova (vedi istruzioni).");
            }
            if (!p.waitFor(90, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new Exception("L'OCR sta impiegando troppo tempo. Prova una foto piu' piccola o ritagliata sulla pagina.");
            }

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
                    String t = c[11].trim();
                    if (t.isEmpty() || !t.matches(".*[\\p{L}\\p{N}].*")) {
                        continue;   // niente simboli isolati
                    }
                    try {
                        if (Double.parseDouble(c[10]) < 35) {
                            continue;   // lettura poco sicura: quasi sempre rumore
                        }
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
    }
 
    // ------------------------------------------------------------------ pulizia del testo
    /** Toglie i numeri di riga/nota e i numeretti attaccati alle parole. */
    static String pulisciParola(String t) {
        String s = t.trim();
        if (s.matches("\\d{1,3}")) {
            return "";
        }
        return s.replaceAll("(?<=[\\p{L}.,;:!?)])\\d{1,2}(?=[.,;:!?)]*$)", "");
    }
 
    /** Ricompone il testo di un gruppo di parole, unendo quelle spezzate col trattino a fine riga. */
    static String ricomponi(List<Parola> parole, List<Integer> idx) {
        StringBuilder sb = new StringBuilder();
        boolean trattino = false;
        int rigaPrec = -1;
        for (int w : idx) {
            Parola p = parole.get(w);
            String c = pulisciParola(p.testo);
            if (c.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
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
        testoLetto.setCaretPosition(0);
        pannelloFoto.imposta(immagine, parole);
    }
 
    /** Saturazione tipica della carta (mediana dei pixel chiari): evita di scambiare carta ingiallita per evidenziatore. */
    static float saturazioneCarta(BufferedImage img) {
        int W = img.getWidth();
        int H = img.getHeight();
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
        float satMin = 0.45f - sens * 0.003f;                       // piu' sensibilita' = soglia piu' bassa
        float satSoglia = Math.max(satMin, saturazioneCarta(img) + 0.18f);
        float fraz = 0.90f - sens * 0.003f;                         // lunghezza minima della linea
        int W = img.getWidth();
        int H = img.getHeight();
        float[] hsb = new float[3];
 
        for (Parola p : parole) {
            p.marcata = false;
            int x0 = Math.max(0, p.x);
            int x1 = Math.min(W, p.x + p.w);
            int y0 = Math.max(0, p.y);
            int y1 = Math.min(H, p.y + p.h);
            if (x1 <= x0 || y1 <= y0) {
                continue;
            }
 
            // evidenziatore: pixel colorati e luminosi (giallo, verde, rosa, arancio)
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
            boolean evidenziata = totale > 0 && fluo / (float) totale > 0.40f;
 
            // sottolineatura: riga scura SOTTILE e CONTINUA sotto la parola (le lettere hanno interruzioni)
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
            boolean sottolineata = spessore > 0 && spessore <= maxSpessore && p.testo.length() >= 3;
            p.marcata = evidenziata || sottolineata;
        }
 
        // parole corte (di, e, il...) tra due parole marcate sulla stessa riga: fanno parte della frase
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
        final double vel = velocita.getValue() / 100.0;
        btnGenera.setEnabled(false);
        messaggio("Creo l'audio...");
        new Thread(() -> {
            try {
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
 
    private static String sistema() {
        return System.getProperty("os.name", "").toLowerCase();
    }
 
    private static String estensione() {
        return sistema().contains("mac") ? ".aiff" : ".wav";
    }
 
    /** Crea il file audio con la voce italiana del sistema operativo. */
    static void sintetizza(String testo, File uscita, double vel) throws Exception {
        Path txt = Files.createTempFile("studyaudio_", ".txt");
        try {
            Files.write(txt, testo.getBytes(StandardCharsets.UTF_8));
            String os = sistema();
            List<String> cmd;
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
            } else if (os.contains("mac")) {
                int wpm = (int) Math.round(175 * vel);
                cmd = Arrays.asList("say", "-v", "Alice", "-r", String.valueOf(wpm),
                        "-o", uscita.getAbsolutePath(), "-f", txt.toString());
            } else {
                int wpm = (int) Math.round(150 * vel);
                cmd = Arrays.asList("espeak-ng", "-v", "it", "-s", String.valueOf(wpm),
                        "-w", uscita.getAbsolutePath(), "-f", txt.toString());
            }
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
            Files.deleteIfExists(txt);
        }
    }
 
    // ------------------------------------------------------------------ libreria + player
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
 
    private void vaiA(int i) {
        if (modelloTracce.isEmpty()) {
            return;
        }
        int n = modelloTracce.size();
        riproduci(((i % n) + n) % n);
    }
 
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
 
    private void fermaClip() {
        Clip c = clip;
        clip = null;
        if (c != null) {
            c.stop();
            c.close();
        }
    }
 
    // ------------------------------------------------------------------ anteprima foto
    static class PannelloFoto extends JPanel {
        private BufferedImage img;
        private List<Parola> parole = new ArrayList<>();
 
        PannelloFoto() {
            setBackground(new Color(0x20242D));
            setPreferredSize(new Dimension(600, 500));
        }
 
        void imposta(BufferedImage i, List<Parola> p) {
            img = i;
            parole = p;
            repaint();
        }
 
        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            if (img == null) {
                g.setColor(Color.LIGHT_GRAY);
                g.drawString("Qui compare la foto con le parti evidenziate trovate", 20, 30);
                g.dispose();
                return;
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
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
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignorata) {
            // si usa l'aspetto predefinito
        }
        SwingUtilities.invokeLater(() -> new StudyAudio().setVisible(true));
    }
}
