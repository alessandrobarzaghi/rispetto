package it.andon.studyflow.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;

import org.junit.Test;

public class DateUtilTest {

    private static Calendar data(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m, d, h, min, 0);
        return c;
    }

    @Test
    public void giornoLavorativoGiovedi() {
        // 12 novembre 2026 è un giovedì
        assertEquals(4, DateUtil.giornoLavorativo(data(2026, Calendar.NOVEMBER, 12, 10, 0)));
        // 15 novembre 2026 è una domenica
        assertEquals(7, DateUtil.giornoLavorativo(data(2026, Calendar.NOVEMBER, 15, 10, 0)));
    }

    @Test
    public void lunediDellaSettimana() {
        assertEquals("2026-11-09", DateUtil.lunediIso(data(2026, Calendar.NOVEMBER, 12, 10, 0)));
        assertEquals("2026-11-09", DateUtil.lunediIso(data(2026, Calendar.NOVEMBER, 15, 23, 0)));
        assertEquals("2026-11-09", DateUtil.lunediIso(data(2026, Calendar.NOVEMBER, 9, 0, 1)));
    }

    @Test
    public void prossimoVenerdi1700() {
        long adesso = data(2026, Calendar.NOVEMBER, 12, 10, 0).getTimeInMillis();
        long t = DateUtil.prossimaOccorrenza(5, 17, 0, adesso);
        assertEquals(data(2026, Calendar.NOVEMBER, 13, 17, 0).getTimeInMillis(), t);
    }

    @Test
    public void domenica2030GiaPassataVaAllaSettimanaDopo() {
        long adesso = data(2026, Calendar.NOVEMBER, 15, 21, 0).getTimeInMillis();
        long t = DateUtil.prossimaOccorrenza(7, 20, 30, adesso);
        assertEquals(data(2026, Calendar.NOVEMBER, 22, 20, 30).getTimeInMillis(), t);
    }

    @Test
    public void stessoGiornoPrimaDellOra() {
        long adesso = data(2026, Calendar.NOVEMBER, 15, 9, 0).getTimeInMillis();
        long t = DateUtil.prossimaOccorrenza(7, 20, 30, adesso);
        assertEquals(data(2026, Calendar.NOVEMBER, 15, 20, 30).getTimeInMillis(), t);
    }

    @Test
    public void antiRumoreDopoTreSettimane() {
        long uso = 1_000_000L;
        assertFalse(AntiRumore.suggerimentoDovuto(uso, 0, uso + 10L * 24 * 3600 * 1000));
        assertTrue(AntiRumore.suggerimentoDovuto(uso, 0, uso + AntiRumore.TRE_SETTIMANE_MS));
        long ora = uso + AntiRumore.TRE_SETTIMANE_MS;
        assertFalse(AntiRumore.suggerimentoDovuto(uso, ora, ora + 1000));
    }

    @Test
    public void rotazioneTesti() {
        assertEquals(TestiNotifiche.ISTRUZIONI[0], TestiNotifiche.istruzioni(5, false));
        assertEquals(TestiNotifiche.ISTRUZIONI[2], TestiNotifiche.istruzioni(5, true));
    }
}
