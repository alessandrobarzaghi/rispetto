package it.andon.studyflow.sched;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

import it.andon.studyflow.data.SettingsStore;

/** Registra / rimuove il geofence "casa" (solo transizione ENTER). */
public final class GeofenceManager {
    private static final String ID_CASA = "casa";

    private GeofenceManager() { }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, GeofenceReceiver.class);
        // I geofence richiedono un PendingIntent MUTABILE da Android 12.
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        return PendingIntent.getBroadcast(c, 200, i, flags);
    }

    public static boolean haPermessiPosizione(Context c) {
        boolean fine = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean bg = Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(c,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        return fine && bg;
    }

    @SuppressLint("MissingPermission")
    public static void registra(Context c) {
        SettingsStore s = new SettingsStore(c);
        if (s.isModalitaSemplice()) {
            EventLogger.scrivi(c, "GEOFENCE", "Non registrato: modalità semplice attiva", false);
            return;
        }
        if (!s.haCasa()) {
            EventLogger.scrivi(c, "GEOFENCE", "Non registrato: casa non impostata", false);
            return;
        }
        if (!haPermessiPosizione(c)) {
            EventLogger.scrivi(c, "GEOFENCE",
                    "Non registrato: manca il permesso posizione (serve 'Sempre')", false);
            return;
        }
        Geofence g = new Geofence.Builder()
                .setRequestId(ID_CASA)
                .setCircularRegion(s.getCasaLat(), s.getCasaLng(), s.getRaggio())
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build();
        // initialTrigger 0: se sei già a casa durante la registrazione NON scatta subito.
        GeofencingRequest req = new GeofencingRequest.Builder()
                .setInitialTrigger(0).addGeofence(g).build();
        GeofencingClient client = LocationServices.getGeofencingClient(c);
        client.addGeofences(req, pending(c))
                .addOnSuccessListener(v -> EventLogger.scrivi(c, "GEOFENCE",
                        "Geofence registrato (raggio " + (int) s.getRaggio() + " m)", true))
                .addOnFailureListener(e -> EventLogger.scrivi(c, "GEOFENCE",
                        "Registrazione FALLITA: " + e.getMessage(), false));
    }

    public static void rimuovi(Context c) {
        LocationServices.getGeofencingClient(c).removeGeofences(pending(c));
    }
}
