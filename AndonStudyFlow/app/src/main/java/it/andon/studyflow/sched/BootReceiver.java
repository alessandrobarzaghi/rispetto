package it.andon.studyflow.sched;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import it.andon.studyflow.data.AppDatabase;

/** Dopo riavvio (o aggiornamento dell'app) ripristina allarmi e geofence. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult pr = goAsync();
        AppDatabase.IO.execute(() -> {
            try {
                EventLogger.scrivi(app, "SISTEMA", "Riavvio/aggiornamento: " + intent.getAction(), true);
                Pianificatore.riprogramma(app);
            } finally {
                pr.finish();
            }
        });
    }
}
