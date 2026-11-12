package it.andon.studyflow.logic;

import java.util.Calendar;
import java.util.Locale;

/** Utilità di data in Java puro (testabili senza Android). Settimana = lun(1)...dom(7). */
public final class DateUtil {
    private DateUtil() { }

    /** 1 = lunedì ... 7 = domenica. */
    public static int giornoLavorativo(Calendar c) {
        // Calendar: dom=1, lun=2 ... sab=7  ->  lun=1 ... dom=7
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
    }

    public static String isoGiorno(Calendar c) {
        return String.format(Locale.ROOT, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** Data ISO del lunedì della settimana a cui appartiene c. */
    public static String lunediIso(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.add(Calendar.DAY_OF_YEAR, -(giornoLavorativo(x) - 1));
        return isoGiorno(x);
    }

    /**
     * Prossimo istante (strettamente dopo "adesso") in cui cade il giorno
     * indicato (1=lun..7=dom) all'ora ora:min:00.
     */
    public static long prossimaOccorrenza(int giornoLav, int ora, int min, long adesso) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(adesso);
        c.set(Calendar.HOUR_OF_DAY, ora);
        c.set(Calendar.MINUTE, min);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int diff = (giornoLav - giornoLavorativo(c) + 7) % 7;
        c.add(Calendar.DAY_OF_YEAR, diff);
        if (c.getTimeInMillis() <= adesso) {
            c.add(Calendar.DAY_OF_YEAR, 7);
        }
        return c.getTimeInMillis();
    }
}
