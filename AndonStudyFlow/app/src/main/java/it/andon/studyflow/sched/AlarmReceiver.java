package it.andon.studyflow.sched;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;
import java.util.List;

import it.andon.studyflow.data.AppDatabase;
import it.andon.studyflow.data.BloccoDao;
import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.data.Stato;
import it.andon.studyflow.logic.DateUtil;

/** Gestisce gli scatti degli allarmi: fine riposo, venerdì, domenica, modalità semplice. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final String action = intent.getAction();
        final int giorno = intent.getIntExtra(Pianificatore.EXTRA_GIORNO, 0);
        final boolean test = intent.getBooleanExtra(Pianificatore.EXTRA_TEST, false);
        final PendingResult pr = goAsync();
        AppDatabase.IO.execute(() -> {
            try {
                if (action == null) return;
                EventLogger.scrivi(app, "ALLARME", "Scattato: " + action, true);
                switch (action) {
                    case Pianificatore.A_FINE_RIPOSO:
                        fineRiposo(app, test);
                        break;
                    case Pianificatore.A_VENERDI:
                        Pianificatore.schedulaVenerdi(app); // riprogramma subito la prossima settimana
                        BloccoStudio sl = AppDatabase.get(app).bloccoDao()
                                .slittato(DateUtil.lunediIso(Calendar.getInstance()));
                        NotificationHelper.mostraVenerdi(app, sl);
                        break;
                    case Pianificatore.A_DOMENICA:
                        Pianificatore.schedulaDomenica(app);
                        NotificationHelper.mostraDomenica(app);
                        break;
                    case Pianificatore.A_SEMPLICE:
                        if (new SettingsStore(app).isModalitaSemplice() && giorno >= 1) {
                            Pianificatore.schedulaSemplice(app, giorno);
                            NotificationHelper.mostraSemplice(app, giorno);
                        }
                        break;
                    default:
                        break;
                }
            } finally {
                pr.finish();
            }
        });
    }

    private void fineRiposo(Context app, boolean test) {
        Calendar now = Calendar.getInstance();
        String sett = DateUtil.lunediIso(now);
        BloccoDao dao = AppDatabase.get(app).bloccoDao();
        BloccoStudio b = dao.perGiorno(sett, DateUtil.giornoLavorativo(now));
        if ((b == null || !Stato.PIANIFICATO.equals(b.stato)) && test) {
            List<BloccoStudio> lista = dao.perSettimana(sett);
            b = null;
            for (BloccoStudio x : lista) {
                if (Stato.PIANIFICATO.equals(x.stato)) { b = x; break; }
            }
        }
        new SettingsStore(app).setRiposo(0, false);
        if (b == null || !Stato.PIANIFICATO.equals(b.stato)) {
            EventLogger.scrivi(app, "NOTIFICA", "Nessun compito da notificare a fine riposo", false);
            return;
        }
        NotificationHelper.mostraCompito(app, b);
    }
}
