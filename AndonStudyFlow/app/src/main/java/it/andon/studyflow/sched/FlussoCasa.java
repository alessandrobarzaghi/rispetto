package it.andon.studyflow.sched;

import android.content.Context;

import java.util.Calendar;

import it.andon.studyflow.data.AppDatabase;
import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.data.Stato;
import it.andon.studyflow.logic.DateUtil;

/**
 * Catena "SE arrivo a casa ALLORA riposo ALLORA compito".
 * Da chiamare SEMPRE fuori dal thread principale (accede al DB).
 */
public final class FlussoCasa {
    private FlussoCasa() { }

    public static void gestisciArrivo(Context c, boolean test, int riposoMinOverride) {
        Calendar now = Calendar.getInstance();
        int g = DateUtil.giornoLavorativo(now);
        String oggi = DateUtil.isoGiorno(now);
        SettingsStore s = new SettingsStore(c);
        EventLogger.scrivi(c, "GEOFENCE", (test ? "[TEST] " : "") + "Arrivo a casa rilevato", true);

        if (!test) {
            if (g > 4) {
                EventLogger.scrivi(c, "GEOFENCE", "Ignorato: oggi non è lun-gio", false);
                return;
            }
            if (oggi.equals(s.getArrivoGestito())) {
                EventLogger.scrivi(c, "GEOFENCE", "Ignorato: arrivo di oggi già gestito", false);
                return;
            }
            BloccoStudio b = AppDatabase.get(c).bloccoDao()
                    .perGiorno(DateUtil.lunediIso(now), g);
            if (b == null || !Stato.PIANIFICATO.equals(b.stato)) {
                EventLogger.scrivi(c, "GEOFENCE",
                        "Nessun compito pianificato oggi: niente riposo", false);
                return;
            }
        }
        s.setArrivoGestito(oggi);
        int min = riposoMinOverride > 0 ? riposoMinOverride : s.getRiposoMin();
        long fine = System.currentTimeMillis() + min * 60_000L;
        Pianificatore.schedulaFineRiposo(c, fine, test);
        NotificationHelper.mostraRiposo(c, min);
    }
}
