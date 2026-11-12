package it.andon.studyflow.logic;

import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.Stato;

import java.util.List;

/**
 * Logica del "cuscinetto del venerdì" e dello slittamento dei salti.
 * Regola: il venerdì assorbe UN SOLO salto a settimana. Il secondo salto è
 * "non recuperabile" e NON crea debito (nessun accumulo verso la settimana dopo).
 * Java puro: nessuna dipendenza da Android, quindi testabile in JVM.
 */
public final class BufferVenerdi {

    public enum Esito {
        /** Il blocco è stato spostato al venerdì. */
        SLITTATO_A_VENERDI,
        /** Il venerdì era già occupato: blocco perso senza debito. */
        NON_RECUPERABILE,
        /** Il blocco non era più "pianificato": nessuna modifica. */
        GIA_CHIUSO
    }

    private BufferVenerdi() { }

    /** true se un altro blocco della settimana occupa già il cuscinetto. */
    public static boolean venerdiOccupato(BloccoStudio daEscludere, List<BloccoStudio> settimana) {
        for (BloccoStudio b : settimana) {
            if (b.id != daEscludere.id && Stato.SLITTATO.equals(b.stato)) {
                return true;
            }
        }
        return false;
    }

    /** Applica "Salto": modifica lo stato del blocco e dice cosa è successo. */
    public static Esito gestisciSalto(BloccoStudio salto, List<BloccoStudio> settimana) {
        if (!Stato.PIANIFICATO.equals(salto.stato)) {
            return Esito.GIA_CHIUSO;
        }
        if (venerdiOccupato(salto, settimana)) {
            salto.stato = Stato.NON_RECUPERABILE;
            return Esito.NON_RECUPERABILE;
        }
        salto.stato = Stato.SLITTATO;
        return Esito.SLITTATO_A_VENERDI;
    }

    /** "Giornata piena": solo 5 minuti, completato-ridotto. Non occupa il cuscinetto. */
    public static boolean applicaGiornataPiena(BloccoStudio b) {
        if (!Stato.PIANIFICATO.equals(b.stato)) {
            return false;
        }
        b.stato = Stato.RIDOTTO;
        return true;
    }

    /** "Fatto". Vale anche per il blocco slittato recuperato di venerdì. */
    public static boolean applicaFatto(BloccoStudio b) {
        if (Stato.PIANIFICATO.equals(b.stato) || Stato.SLITTATO.equals(b.stato)) {
            b.stato = Stato.FATTO;
            return true;
        }
        return false;
    }
}
