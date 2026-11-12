package it.andon.studyflow.sched;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import it.andon.studyflow.data.AppDatabase;

/** Riceve la transizione ENTER del geofence "casa". */
public class GeofenceReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult pr = goAsync();
        GeofencingEvent ev = GeofencingEvent.fromIntent(intent);
        AppDatabase.IO.execute(() -> {
            try {
                if (ev == null) {
                    EventLogger.scrivi(app, "GEOFENCE", "Evento nullo", false);
                } else if (ev.hasError()) {
                    EventLogger.scrivi(app, "GEOFENCE",
                            "Errore geofence, codice " + ev.getErrorCode(), false);
                } else if (ev.getGeofenceTransition() == Geofence.GEOFENCE_TRANSITION_ENTER) {
                    FlussoCasa.gestisciArrivo(app, false, 0);
                } else {
                    EventLogger.scrivi(app, "GEOFENCE", "Transizione ignorata", false);
                }
            } finally {
                pr.finish();
            }
        });
    }
}
