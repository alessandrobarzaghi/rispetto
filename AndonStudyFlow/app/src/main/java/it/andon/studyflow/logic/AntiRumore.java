package it.andon.studyflow.logic;

/** Anti-rumore: dopo 3 settimane suggerisce di cambiare testo o orario delle notifiche. */
public final class AntiRumore {
    public static final long TRE_SETTIMANE_MS = 21L * 24 * 60 * 60 * 1000;

    private AntiRumore() { }

    /**
     * @param primoUso      istante del primo avvio
     * @param ultimoAvviso  ultima volta che il suggerimento è stato mostrato/ignorato (0 = mai)
     */
    public static boolean suggerimentoDovuto(long primoUso, long ultimoAvviso, long adesso) {
        if (primoUso <= 0 || adesso - primoUso < TRE_SETTIMANE_MS) {
            return false;
        }
        return ultimoAvviso == 0 || adesso - ultimoAvviso >= TRE_SETTIMANE_MS;
    }
}
