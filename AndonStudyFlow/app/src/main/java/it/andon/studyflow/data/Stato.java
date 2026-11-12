package it.andon.studyflow.data;

/** Stati possibili di un blocco di studio (costanti stringa, salvate nel DB). */
public final class Stato {
    public static final String PIANIFICATO = "PIANIFICATO";
    /** Completato per intero. */
    public static final String FATTO = "FATTO";
    /** "Giornata piena": completato in versione ridotta (5 minuti). */
    public static final String RIDOTTO = "RIDOTTO";
    /** Saltato e slittato al venerdì (il cuscinetto è occupato). */
    public static final String SLITTATO = "SLITTATO";
    /** Saltato ma il venerdì era già occupato: nessun debito, nessun recupero. */
    public static final String NON_RECUPERABILE = "NON_RECUPERABILE";

    private Stato() { }
}
