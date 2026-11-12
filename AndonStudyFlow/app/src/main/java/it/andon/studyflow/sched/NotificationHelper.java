package it.andon.studyflow.sched;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.Calendar;

import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.logic.DateUtil;
import it.andon.studyflow.logic.TestiNotifiche;
import it.andon.studyflow.ui.MainActivity;

/** Costruisce e invia tutte le notifiche dell'app (e registra l'esito nel log). */
public final class NotificationHelper {
    public static final String CH_COMPITI = "compiti";
    public static final String CH_RIPOSO = "riposo";
    public static final String CH_PROMEMORIA = "promemoria";

    public static final int ID_RIPOSO = 1;
    public static final int ID_COMPITO = 2;
    public static final int ID_VENERDI = 3;
    public static final int ID_DOMENICA = 4;
    public static final int ID_SEMPLICE = 5;
    public static final int ID_INFO = 6;

    private NotificationHelper() { }

    public static void creaCanali(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH_COMPITI,
                "Compiti di studio", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_RIPOSO,
                "Riposo", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CH_PROMEMORIA,
                "Promemoria", NotificationManager.IMPORTANCE_DEFAULT));
    }

    /** Dal venerdì (dopo la risposta) fino a domenica non arriva altro. */
    public static boolean inSilenzio(Context c) {
        Calendar now = Calendar.getInstance();
        SettingsStore s = new SettingsStore(c);
        return s.getSilenzioSettimana().equals(DateUtil.lunediIso(now))
                && DateUtil.giornoLavorativo(now) < 7;
    }

    // ---------- Notifiche ----------

    public static void mostraRiposo(Context c, int minuti) {
        if (inSilenzio(c)) { saltata(c, "Riposo"); return; }
        NotificationCompat.Builder nb = base(c, CH_RIPOSO)
                .setContentTitle("Riposo: " + minuti + " minuti")
                .setContentText("Staccati. Ti avviso io quando è ora.")
                .setTimeoutAfter(minuti * 60_000L);
        invia(c, ID_RIPOSO, nb, "Riposo " + minuti + " min");
    }

    public static void mostraCompito(Context c, BloccoStudio b) {
        if (inSilenzio(c)) { saltata(c, "Compito"); return; }
        SettingsStore s = new SettingsStore(c);
        String titolo = TestiNotifiche.titoloCompito(b.materia, b.durataMin, b.descrizione);
        String istr = TestiNotifiche.istruzioni(
                s.isRotazioneTesti() ? s.prossimoIndiceVariante() : 0, s.isRotazioneTesti());
        NotificationCompat.Builder nb = base(c, CH_COMPITI)
                .setContentTitle(titolo)
                .setContentText(istr)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(istr))
                .addAction(0, "Fatto", azione(c, AzioniNotificaReceiver.A_FATTO, b.id))
                .addAction(0, "Giornata piena", azione(c, AzioniNotificaReceiver.A_RIDOTTO, b.id))
                .addAction(0, "Salto", azione(c, AzioniNotificaReceiver.A_SALTO, b.id));
        invia(c, ID_COMPITO, nb, "Compito: " + titolo);
    }

    public static void mostraVenerdi(Context c, BloccoStudio slittato) {
        if (inSilenzio(c)) { saltata(c, "Venerdì"); return; }
        String testo = "Ripasso finito?";
        if (slittato != null) {
            testo += " (recupero di oggi: "
                    + TestiNotifiche.titoloCompito(slittato.materia, slittato.durataMin,
                    slittato.descrizione) + ")";
        }
        NotificationCompat.Builder nb = base(c, CH_PROMEMORIA)
                .setContentTitle("Ripasso finito?")
                .setContentText(testo)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(testo))
                .addAction(0, "Sì", azione(c, AzioniNotificaReceiver.A_VEN_SI, 0))
                .addAction(0, "No", azione(c, AzioniNotificaReceiver.A_VEN_NO, 0));
        invia(c, ID_VENERDI, nb, "Venerdì: ripasso finito?");
    }

    /** Domenica: l'unico promemoria. Il collegamento audio ai "?" arriva col Modulo 2. */
    public static void mostraDomenica(Context c) {
        NotificationCompat.Builder nb = base(c, CH_PROMEMORIA)
                .setContentTitle("Ripasso della domenica")
                .setContentText(TestiNotifiche.DOMENICA)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(TestiNotifiche.DOMENICA));
        invia(c, ID_DOMENICA, nb, "Domenica 20:30");
    }

    public static void mostraSemplice(Context c, int giorno) {
        if (inSilenzio(c)) { saltata(c, "Semplice"); return; }
        String t = TestiNotifiche.SEMPLICE[Math.max(0, Math.min(3, giorno - 1))];
        NotificationCompat.Builder nb = base(c, CH_COMPITI)
                .setContentTitle("Ora di studiare")
                .setContentText(t)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(t));
        invia(c, ID_SEMPLICE, nb, "Modalità semplice, giorno " + giorno);
    }

    public static void mostraInfo(Context c, String titolo, String testo) {
        NotificationCompat.Builder nb = base(c, CH_PROMEMORIA)
                .setContentTitle(titolo).setContentText(testo);
        invia(c, ID_INFO, nb, titolo);
    }

    // ---------- Interni ----------

    private static NotificationCompat.Builder base(Context c, String canale) {
        Intent i = new Intent(c, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(c, canale)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
    }

    private static PendingIntent azione(Context c, String action, long idBlocco) {
        Intent i = new Intent(c, AzioniNotificaReceiver.class)
                .setAction(action).putExtra(AzioniNotificaReceiver.EXTRA_ID, idBlocco);
        return PendingIntent.getBroadcast(c, action.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void saltata(Context c, String nome) {
        EventLogger.scrivi(c, "NOTIFICA", nome + " NON inviata: silenzio fino a domenica", false);
    }

    @SuppressLint("MissingPermission")
    private static void invia(Context c, int id, NotificationCompat.Builder nb, String descr) {
        NotificationManagerCompat nm = NotificationManagerCompat.from(c);
        if (!nm.areNotificationsEnabled()) {
            EventLogger.scrivi(c, "NOTIFICA", descr + " NON inviata: notifiche disattivate", false);
            return;
        }
        try {
            nm.notify(id, nb.build());
            EventLogger.scrivi(c, "NOTIFICA", "Inviata: " + descr, true);
        } catch (SecurityException e) {
            EventLogger.scrivi(c, "NOTIFICA", descr + " NON inviata: permesso negato", false);
        }
    }
}
