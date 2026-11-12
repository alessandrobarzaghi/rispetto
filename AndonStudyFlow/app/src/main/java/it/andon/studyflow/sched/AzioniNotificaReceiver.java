package it.andon.studyflow.sched;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationManagerCompat;

import java.util.Calendar;
import java.util.List;

import it.andon.studyflow.data.AppDatabase;
import it.andon.studyflow.data.BloccoDao;
import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.NotaRipasso;
import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.logic.BufferVenerdi;
import it.andon.studyflow.logic.DateUtil;

/** Pulsanti delle notifiche: Fatto / Giornata piena / Salto e Sì / No del venerdì. */
public class AzioniNotificaReceiver extends BroadcastReceiver {
    public static final String A_FATTO = "it.andon.studyflow.A_FATTO";
    public static final String A_RIDOTTO = "it.andon.studyflow.A_RIDOTTO";
    public static final String A_SALTO = "it.andon.studyflow.A_SALTO";
    public static final String A_VEN_SI = "it.andon.studyflow.A_VEN_SI";
    public static final String A_VEN_NO = "it.andon.studyflow.A_VEN_NO";
    public static final String EXTRA_ID = "id_blocco";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final String action = intent.getAction();
        final long id = intent.getLongExtra(EXTRA_ID, 0);
        final PendingResult pr = goAsync();
        AppDatabase.IO.execute(() -> {
            try {
                if (action == null) return;
                AppDatabase db = AppDatabase.get(app);
                BloccoDao dao = db.bloccoDao();
                switch (action) {
                    case A_FATTO: {
                        BloccoStudio b = dao.perId(id);
                        if (b != null && BufferVenerdi.applicaFatto(b)) {
                            salva(dao, b);
                            EventLogger.scrivi(app, "AZIONE", "Fatto: " + b.materia, true);
                        }
                        NotificationManagerCompat.from(app).cancel(NotificationHelper.ID_COMPITO);
                        break;
                    }
                    case A_RIDOTTO: {
                        BloccoStudio b = dao.perId(id);
                        if (b != null && BufferVenerdi.applicaGiornataPiena(b)) {
                            salva(dao, b);
                            EventLogger.scrivi(app, "AZIONE",
                                    "Giornata piena (5 min): " + b.materia, true);
                            NotificationHelper.mostraInfo(app, "Solo 5 minuti",
                                    "Rileggi solo le sottolineature di " + b.materia + ". Basta così.");
                        } else {
                            NotificationManagerCompat.from(app).cancel(NotificationHelper.ID_COMPITO);
                        }
                        break;
                    }
                    case A_SALTO: {
                        BloccoStudio b = dao.perId(id);
                        if (b != null) {
                            List<BloccoStudio> sett = dao.perSettimana(b.settimana);
                            BufferVenerdi.Esito e = BufferVenerdi.gestisciSalto(b, sett);
                            if (e != BufferVenerdi.Esito.GIA_CHIUSO) salva(dao, b);
                            EventLogger.scrivi(app, "AZIONE", "Salto: " + b.materia + " -> " + e, true);
                            if (e == BufferVenerdi.Esito.SLITTATO_A_VENERDI) {
                                NotificationHelper.mostraInfo(app, "Nessun problema",
                                        b.materia + " slitta a venerdì.");
                            } else if (e == BufferVenerdi.Esito.NON_RECUPERABILE) {
                                NotificationHelper.mostraInfo(app, "Non recuperabile",
                                        "Il venerdì è già occupato. Nessun debito: si riparte.");
                            }
                        }
                        break;
                    }
                    case A_VEN_SI:
                    case A_VEN_NO:
                        rispostaVenerdi(app, db, A_VEN_SI.equals(action));
                        NotificationManagerCompat.from(app).cancel(NotificationHelper.ID_VENERDI);
                        break;
                    default:
                        break;
                }
            } finally {
                pr.finish();
            }
        });
    }

    private static void salva(BloccoDao dao, BloccoStudio b) {
        b.aggiornatoIl = System.currentTimeMillis();
        dao.aggiorna(b);
    }

    private static void rispostaVenerdi(Context app, AppDatabase db, boolean si) {
        Calendar now = Calendar.getInstance();
        String sett = DateUtil.lunediIso(now);
        NotaRipasso n = new NotaRipasso();
        n.data = DateUtil.isoGiorno(now);
        n.finito = si;
        n.testo = si ? "Ripasso finito: sì" : "Ripasso finito: no";
        db.notaDao().inserisci(n);
        if (si) { // il blocco slittato, se c'era, si considera recuperato
            BloccoStudio sl = db.bloccoDao().slittato(sett);
            if (sl != null && BufferVenerdi.applicaFatto(sl)) salva(db.bloccoDao(), sl);
        }
        new SettingsStore(app).setSilenzioSettimana(sett); // silenzio fino a domenica
        EventLogger.scrivi(app, "AZIONE", "Venerdì: " + n.testo + " (silenzio fino a domenica)", true);
    }
}
