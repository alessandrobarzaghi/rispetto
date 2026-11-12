package it.andon.studyflow.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import it.andon.studyflow.R;
import it.andon.studyflow.data.AppDatabase;
import it.andon.studyflow.data.BloccoStudio;
import it.andon.studyflow.data.EventoLog;
import it.andon.studyflow.data.SettingsStore;
import it.andon.studyflow.data.Stato;
import it.andon.studyflow.logic.AntiRumore;
import it.andon.studyflow.logic.DateUtil;
import it.andon.studyflow.sched.FlussoCasa;
import it.andon.studyflow.sched.GeofenceManager;
import it.andon.studyflow.sched.NotificationHelper;
import it.andon.studyflow.sched.Pianificatore;

/**
 * Pannello di prova della Fase 1A: permette di configurare e collaudare il motore
 * del Modulo 1 prima di costruire la UI definitiva (Home, onboarding, programma a 4 card).
 */
public class MainActivity extends AppCompatActivity {

    private SettingsStore s;
    private TextView txtStato;

    private final ActivityResultLauncher<String[]> permessi = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), r -> {
                chiediBackgroundSePossibile();
                aggiorna();
            });

    private final ActivityResultLauncher<String> permessoBackground = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), r -> aggiorna());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        s = new SettingsStore(this);
        txtStato = findViewById(R.id.txtStato);

        findViewById(R.id.btnPermessi).setOnClickListener(v -> spiegaEChiediPermessi());
        findViewById(R.id.btnAllarmi).setOnClickListener(v -> apriAllarmiEsatti());
        findViewById(R.id.btnBatteria).setOnClickListener(v -> apriBatteria());
        findViewById(R.id.btnCasa).setOnClickListener(v -> impostaCasa());
        findViewById(R.id.btnProgramma).setOnClickListener(v -> caricaProgrammaEsempio());
        findViewById(R.id.btnAttiva).setOnClickListener(v -> {
            AppDatabase.IO.execute(() -> Pianificatore.riprogramma(getApplicationContext()));
            Toast.makeText(this, "Riprogrammato", Toast.LENGTH_SHORT).show();
            v.postDelayed(this::aggiorna, 1500);
        });
        findViewById(R.id.btnSimula).setOnClickListener(v -> {
            AppDatabase.IO.execute(() ->
                    FlussoCasa.gestisciArrivo(getApplicationContext(), true, 1));
            Toast.makeText(this, "Simulato: la notifica del compito arriva tra ~1 minuto",
                    Toast.LENGTH_LONG).show();
            v.postDelayed(this::aggiorna, 1500);
        });
        findViewById(R.id.btnAggiorna).setOnClickListener(v -> aggiorna());

        com.google.android.material.materialswitch.MaterialSwitch sw = findViewById(R.id.swSemplice);
        sw.setChecked(s.isModalitaSemplice());
        sw.setOnCheckedChangeListener((b, on) -> {
            s.setModalitaSemplice(on);
            AppDatabase.IO.execute(() -> Pianificatore.riprogramma(getApplicationContext()));
            b.postDelayed(this::aggiorna, 1500);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        aggiorna();
    }

    // ---------- Permessi con spiegazione ----------

    private void spiegaEChiediPermessi() {
        new AlertDialog.Builder(this)
                .setTitle("Perché servono")
                .setMessage("Posizione: per accorgermi quando arrivi a casa e far partire il riposo. "
                        + "Alla fine ti chiederò di scegliere \"Consenti sempre\", altrimenti "
                        + "non posso vederlo a telefono bloccato.\n\n"
                        + "Notifiche: per dirti quale compito fare.\n\n"
                        + "La posizione resta sul telefono e non viene mai inviata.")
                .setPositiveButton("Continua", (d, w) -> {
                    List<String> l = new ArrayList<>();
                    l.add(Manifest.permission.ACCESS_FINE_LOCATION);
                    l.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                    if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS);
                    permessi.launch(l.toArray(new String[0]));
                })
                .setNegativeButton("Annulla", null).show();
    }

    private void chiediBackgroundSePossibile() {
        boolean fine = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (fine && Build.VERSION.SDK_INT >= 29 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this)
                    .setTitle("Ultimo passo: posizione \"Sempre\"")
                    .setMessage("Nella schermata che si apre scegli \"Consenti sempre\". "
                            + "Serve solo per riconoscere l'arrivo a casa.")
                    .setPositiveButton("Ok", (d, w) ->
                            permessoBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    .show();
        }
    }

    private void apriAllarmiEsatti() {
        if (Build.VERSION.SDK_INT >= 31) {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } else {
            Toast.makeText(this, "Su questa versione di Android non serve", Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("BatteryLife")
    private void apriBatteria() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Già esclusa dal risparmio batteria", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + getPackageName())));
    }

    // ---------- Casa e programma ----------

    @SuppressLint("MissingPermission")
    private void impostaCasa() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Prima concedi il permesso posizione", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Cerco la posizione...", Toast.LENGTH_SHORT).show();
        LocationServices.getFusedLocationProviderClient(this)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(loc -> {
                    if (loc == null) {
                        Toast.makeText(this, "Posizione non disponibile: attiva il GPS", Toast.LENGTH_LONG).show();
                        return;
                    }
                    s.setCasa(loc.getLatitude(), loc.getLongitude());
                    s.setRaggio(150f);
                    Toast.makeText(this, "Casa impostata", Toast.LENGTH_SHORT).show();
                    aggiorna();
                });
    }

    private void caricaProgrammaEsempio() {
        final String sett = DateUtil.lunediIso(Calendar.getInstance());
        final String[][] dati = {
                {"Italiano", "20", "Leopardi, pagg. 312-315"},
                {"Storia", "20", "Cap. 7, pagg. 140-144"},
                {"Inglese", "15", "Unit 5, pagg. 88-90"},
                {"Matematica", "20", "Limiti, es. 12-18"}
        };
        AppDatabase.IO.execute(() -> {
            AppDatabase db = AppDatabase.get(getApplicationContext());
            db.bloccoDao().eliminaSettimana(sett);
            for (int i = 0; i < 4; i++) {
                BloccoStudio b = new BloccoStudio();
                b.settimana = sett;
                b.giorno = i + 1;
                b.materia = dati[i][0];
                b.durataMin = Integer.parseInt(dati[i][1]);
                b.descrizione = dati[i][2];
                b.stato = Stato.PIANIFICATO;
                b.aggiornatoIl = System.currentTimeMillis();
                db.bloccoDao().inserisci(b);
            }
            runOnUiThread(() -> {
                Toast.makeText(this, "Programma di esempio caricato", Toast.LENGTH_SHORT).show();
                aggiorna();
            });
        });
    }

    // ---------- Stato e log ----------

    private static String ok(boolean v) { return v ? "OK" : "MANCA"; }

    private void aggiorna() {
        final StringBuilder sb = new StringBuilder();
        boolean fine = ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        sb.append("CHECKLIST\n");
        sb.append("Posizione: ").append(ok(fine)).append('\n');
        sb.append("Posizione sempre: ").append(ok(GeofenceManager.haPermessiPosizione(this))).append('\n');
        sb.append("Notifiche: ").append(ok(androidx.core.app.NotificationManagerCompat
                .from(this).areNotificationsEnabled())).append('\n');
        sb.append("Allarmi esatti: ").append(ok(Pianificatore.puoAllarmiEsatti(this))).append('\n');
        sb.append("Batteria non limitata: ").append(ok(getSystemService(PowerManager.class)
                .isIgnoringBatteryOptimizations(getPackageName()))).append('\n');
        sb.append("Casa impostata: ").append(ok(s.haCasa())).append('\n');
        sb.append("Modalità: ").append(s.isModalitaSemplice() ? "semplice" : "geofence").append('\n');
        if (AntiRumore.suggerimentoDovuto(s.getPrimoUso(), s.getUltimoAvvisoRumore(),
                System.currentTimeMillis())) {
            sb.append("\nSUGGERIMENTO: sono passate 3 settimane. Prova a cambiare testo o orario "
                    + "delle notifiche (attiva la rotazione dei testi).\n");
        }
        final String sett = DateUtil.lunediIso(Calendar.getInstance());
        AppDatabase.IO.execute(() -> {
            AppDatabase db = AppDatabase.get(getApplicationContext());
            sb.append("\nPROGRAMMA DELLA SETTIMANA\n");
            for (BloccoStudio b : db.bloccoDao().perSettimana(sett)) {
                sb.append(b.giorno).append(") ").append(b.materia).append(" - ").append(b.stato).append('\n');
            }
            sb.append("\nLOG (ultimi 15)\n");
            DateFormat df = DateFormat.getTimeInstance(DateFormat.SHORT);
            for (EventoLog e : db.eventoDao().ultimi(15)) {
                sb.append(df.format(new Date(e.timestamp))).append(e.esito ? " [ok] " : " [NO] ")
                        .append(e.tipo).append(": ").append(e.dettaglio).append('\n');
            }
            runOnUiThread(() -> txtStato.setText(sb.toString()));
        });
    }
}
