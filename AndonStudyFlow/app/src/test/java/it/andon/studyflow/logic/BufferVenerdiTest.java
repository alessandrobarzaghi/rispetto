package it.andon.studyflow.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.Stato;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

/** Test del cuscinetto del venerdì e dello slittamento dei salti. */
public class BufferVenerdiTest {

    private List<BloccoStudio> settimana;

    private static BloccoStudio blocco(long id, int giorno) {
        BloccoStudio b = new BloccoStudio();
        b.id = id;
        b.giorno = giorno;
        b.stato = Stato.PIANIFICATO;
        return b;
    }

    @Before
    public void prepara() {
        settimana = new ArrayList<>();
        for (int g = 1; g <= 4; g++) {
            settimana.add(blocco(g, g));
        }
    }

    @Test
    public void primoSaltoSlittaAlVenerdi() {
        BloccoStudio lun = settimana.get(0);
        assertEquals(BufferVenerdi.Esito.SLITTATO_A_VENERDI,
                BufferVenerdi.gestisciSalto(lun, settimana));
        assertEquals(Stato.SLITTATO, lun.stato);
    }

    @Test
    public void secondoSaltoNonRecuperabileSenzaDebito() {
        BufferVenerdi.gestisciSalto(settimana.get(0), settimana);
        BloccoStudio mar = settimana.get(1);
        assertEquals(BufferVenerdi.Esito.NON_RECUPERABILE,
                BufferVenerdi.gestisciSalto(mar, settimana));
        assertEquals(Stato.NON_RECUPERABILE, mar.stato);
        // Il cuscinetto resta occupato da UN solo blocco: nessun debito accumulato.
        int slittati = 0;
        for (BloccoStudio b : settimana) {
            if (Stato.SLITTATO.equals(b.stato)) slittati++;
        }
        assertEquals(1, slittati);
    }

    @Test
    public void terzoSaltoResta_NonRecuperabile() {
        BufferVenerdi.gestisciSalto(settimana.get(0), settimana);
        BufferVenerdi.gestisciSalto(settimana.get(1), settimana);
        assertEquals(BufferVenerdi.Esito.NON_RECUPERABILE,
                BufferVenerdi.gestisciSalto(settimana.get(2), settimana));
    }

    @Test
    public void saltoSuBloccoGiaChiusoNonFaNulla() {
        BloccoStudio lun = settimana.get(0);
        lun.stato = Stato.FATTO;
        assertEquals(BufferVenerdi.Esito.GIA_CHIUSO,
                BufferVenerdi.gestisciSalto(lun, settimana));
        assertEquals(Stato.FATTO, lun.stato);
    }

    @Test
    public void giornataPienaNonOccupaIlCuscinetto() {
        assertTrue(BufferVenerdi.applicaGiornataPiena(settimana.get(0)));
        assertEquals(Stato.RIDOTTO, settimana.get(0).stato);
        // Dopo una giornata piena, un salto successivo può ancora usare il venerdì.
        assertEquals(BufferVenerdi.Esito.SLITTATO_A_VENERDI,
                BufferVenerdi.gestisciSalto(settimana.get(1), settimana));
    }

    @Test
    public void giornataPienaSoloSuPianificato() {
        BloccoStudio b = settimana.get(0);
        b.stato = Stato.FATTO;
        assertFalse(BufferVenerdi.applicaGiornataPiena(b));
    }

    @Test
    public void fattoSuSlittatoLiberaIlCuscinetto() {
        BloccoStudio lun = settimana.get(0);
        BufferVenerdi.gestisciSalto(lun, settimana);
        assertTrue(BufferVenerdi.applicaFatto(lun));
        assertEquals(Stato.FATTO, lun.stato);
        assertFalse(BufferVenerdi.venerdiOccupato(settimana.get(1), settimana));
    }

    @Test
    public void venerdiOccupatoEscludeIlBloccoStesso() {
        BloccoStudio lun = settimana.get(0);
        lun.stato = Stato.SLITTATO;
        assertFalse(BufferVenerdi.venerdiOccupato(lun, settimana));
        assertTrue(BufferVenerdi.venerdiOccupato(settimana.get(1), settimana));
    }
}
