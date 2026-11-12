package it.andon.studyflow.sched;

import android.content.Context;
import android.os.Looper;

import it.andon.studyflow.data.AppDatabase;
import it.andon.studyflow.data.EventoLog;

/** Log interno degli eventi: sicuro da chiamare sia dal thread principale sia da background. */
public final class EventLogger {
    private EventLogger() { }

    public static void scrivi(Context ctx, String tipo, String dettaglio, boolean esito) {
        final Context app = ctx.getApplicationContext();
        final EventoLog e = new EventoLog();
        e.timestamp = System.currentTimeMillis();
        e.tipo = tipo;
        e.dettaglio = dettaglio;
        e.esito = esito;
        Runnable r = () -> AppDatabase.get(app).eventoDao().inserisci(e);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            AppDatabase.IO.execute(r);
        } else {
            r.run();
        }
    }
}
