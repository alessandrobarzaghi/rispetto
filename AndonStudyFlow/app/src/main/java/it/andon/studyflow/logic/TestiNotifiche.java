package it.andon.studyflow.logic;

/** Testi delle notifiche, con varianti per l'anti-rumore (rotazione opzionale). */
public final class TestiNotifiche {
    private TestiNotifiche() { }

    public static final String[] ISTRUZIONI = {
            "Rileggi le sottolineature, chiudi il libro, ripeti a voce 3 concetti. "
                    + "Segna con '?' quelli dimenticati.",
            "Apri il libro solo sulle parti sottolineate, poi chiudilo e racconta a voce "
                    + "3 idee. Metti un '?' su quelle che ti sfuggono.",
            "Parti dalle sottolineature: leggile, chiudi il libro e dì ad alta voce "
                    + "3 concetti. Quelli persi, con '?'."
    };

    public static final String RIDOTTO =
            "Giornata piena: bastano 5 minuti. Rileggi solo le sottolineature della pagina.";

    public static final String DOMENICA = "Rileggi solo i punti col '?' (max 30 minuti)";

    /** Testi fissi della "Modalità semplice", indice 0 = lunedì ... 3 = giovedì. */
    public static final String[] SEMPLICE = {
            "Lunedì: apri il libro, rileggi le sottolineature e ripeti 3 concetti a voce.",
            "Martedì: rileggi le sottolineature, chiudi il libro, ripeti 3 concetti.",
            "Mercoledì: 20 minuti sulle sottolineature, poi 3 concetti a voce.",
            "Giovedì: rileggi le sottolineature e segna con '?' ciò che dimentichi."
    };

    /** Sceglie la variante: fissa (0) oppure a rotazione se attiva. */
    public static String istruzioni(int indiceCorrente, boolean rotazione) {
        int i = rotazione ? Math.floorMod(indiceCorrente, ISTRUZIONI.length) : 0;
        return ISTRUZIONI[i];
    }

    /** Titolo del compito, es. "Italiano, 20 min: Leopardi, pagg. 312-315". */
    public static String titoloCompito(String materia, int durataMin, String descrizione) {
        return materia + ", " + durataMin + " min: " + descrizione;
    }
}
