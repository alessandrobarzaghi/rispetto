package it.andon.studyflow.sched;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.DateFormat;
import java.util.Date;

import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.logic.DateUtil;

/** Pianifica gli allarmi (AlarmManager.setExactAndAllowWhileIdle) e li riprogramma. */
public final class Pianificatore {
    public static final String A_FINE_RIPOSO = "it.andon.studyflow.FINE_RIPOSO";
    public static final String A_VENERDI = "it.andon.studyflow.VENERDI";
    public static final String A_DOMENICA = "it.andon.studyflow.DOMENICA";
    public static final String A_SEMPLICE = "it.andon.studyflow.SEMPLICE";
    public static final String EXTRA_GIORNO = "giorno";
    public static final String EXTRA_TEST = "test";

    private static final int RC_RIPOSO = 100;
    private static final int RC_VENERDI = 101;
    private static final int RC_DOMENICA = 102;
    private static final int RC_SEMPLICE = 110; // + giorno (1..4)

    private Pianificatore() { }

    public static boolean puoAllarmiEsatti(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static PendingIntent pi(Context c, int rc, String action, int giorno, boolean test) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action)
                .putExtra(EXTRA_GIORNO, giorno).putExtra(EXTRA_TEST, test);
        return PendingIntent.getBroadcast(c, rc, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void imposta(Context c, long quando, PendingIntent p, String etichetta) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        boolean esatto = puoAllarmiEsatti(c);
        try {
            if (esatto) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, p);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, p);
            }
        } catch (SecurityException e) {
            esatto = false;
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, p);
        }
        EventLogger.scrivi(c, "ALLARME", etichetta + " programmato per "
                + DateFormat.getDateTimeInstance().format(new Date(quando))
                + (esatto ? "" : " (NON esatto: manca il permesso allarmi esatti)"), esatto);
    }

    public static void schedulaFineRiposo(Context c, long fine, boolean test) {
        new SettingsStore(c).setRiposo(fine, test);
        imposta(c, fine, pi(c, RC_RIPOSO, A_FINE_RIPOSO, 0, test), "Fine riposo");
    }

    public static void schedulaVenerdi(Context c) {
        SettingsStore s = new SettingsStore(c);
        long t = DateUtil.prossimaOccorrenza(5, s.getOraVenerdi(), s.getMinVenerdi(),
                System.currentTimeMillis() + 60_000);
        imposta(c, t, pi(c, RC_VENERDI, A_VENERDI, 0, false), "Venerdì 'Ripasso finito?'");
    }

    public static void schedulaDomenica(Context c) {
        long t = DateUtil.prossimaOccorrenza(7, 20, 30, System.currentTimeMillis() + 60_000);
        imposta(c, t, pi(c, RC_DOMENICA, A_DOMENICA, 0, false), "Domenica 20:30");
    }

    /** Modalità semplice: un promemoria per ciascun giorno lun-gio. */
    public static void schedulaSemplice(Context c, int giorno) {
        SettingsStore s = new SettingsStore(c);
        long t = DateUtil.prossimaOccorrenza(giorno, s.getOraSemplice(), s.getMinSemplice(),
                System.currentTimeMillis() + 60_000);
        imposta(c, t, pi(c, RC_SEMPLICE + giorno, A_SEMPLICE, giorno, false),
                "Promemoria semplice giorno " + giorno);
    }

    public static void cancellaSemplice(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (int g = 1; g <= 4; g++) {
            am.cancel(pi(c, RC_SEMPLICE + g, A_SEMPLICE, g, false));
        }
    }

    /** Riprogramma TUTTO: usata da pulsante "Attiva", dal riavvio e dall'aggiornamento app. */
    public static void riprogramma(Context c) {
        SettingsStore s = new SettingsStore(c);
        schedulaVenerdi(c);
        schedulaDomenica(c);
        if (s.isModalitaSemplice()) {
            GeofenceManager.rimuovi(c);
            for (int g = 1; g <= 4; g++) schedulaSemplice(c, g);
        } else {
            cancellaSemplice(c);
            GeofenceManager.registra(c);
            long fine = s.getRiposoFine();
            if (fine > System.currentTimeMillis()) { // riposo ancora in corso dopo un riavvio
                schedulaFineRiposo(c, fine, s.isRiposoTest());
            }
        }
        EventLogger.scrivi(c, "SISTEMA", "Riprogrammazione completata (modalità "
                + (s.isModalitaSemplice() ? "semplice" : "geofence") + ")", true);
    }
}
