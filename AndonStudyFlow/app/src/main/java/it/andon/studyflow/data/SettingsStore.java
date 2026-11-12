package it.andon.studyflow.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Impostazioni semplici (SharedPreferences). */
public class SettingsStore {
    private final SharedPreferences p;

    public SettingsStore(Context c) {
        p = c.getApplicationContext().getSharedPreferences("andon_prefs", Context.MODE_PRIVATE);
        if (p.getLong("primo_uso", 0) == 0) {
            p.edit().putLong("primo_uso", System.currentTimeMillis()).apply();
        }
    }

    // --- Casa / geofence ---
    public boolean haCasa() { return p.contains("casa_lat"); }
    public double getCasaLat() { return Double.longBitsToDouble(p.getLong("casa_lat", 0)); }
    public double getCasaLng() { return Double.longBitsToDouble(p.getLong("casa_lng", 0)); }
    public void setCasa(double lat, double lng) {
        p.edit().putLong("casa_lat", Double.doubleToLongBits(lat))
                .putLong("casa_lng", Double.doubleToLongBits(lng)).apply();
    }
    public float getRaggio() { return p.getFloat("raggio", 150f); }
    public void setRaggio(float m) { p.edit().putFloat("raggio", m).apply(); }

    // --- Tempi ---
    public int getRiposoMin() { return p.getInt("riposo_min", 30); }
    public void setRiposoMin(int m) { p.edit().putInt("riposo_min", m).apply(); }
    public int getOraVenerdi() { return p.getInt("ven_ora", 17); }
    public int getMinVenerdi() { return p.getInt("ven_min", 0); }
    public void setOraVenerdi(int h, int m) {
        p.edit().putInt("ven_ora", h).putInt("ven_min", m).apply();
    }
    public int getOraSemplice() { return p.getInt("sem_ora", 18); }
    public int getMinSemplice() { return p.getInt("sem_min", 0); }
    public void setOraSemplice(int h, int m) {
        p.edit().putInt("sem_ora", h).putInt("sem_min", m).apply();
    }

    // --- Modalità ---
    public boolean isModalitaSemplice() { return p.getBoolean("semplice", false); }
    public void setModalitaSemplice(boolean v) { p.edit().putBoolean("semplice", v).apply(); }

    // --- Stato arrivo / riposo ---
    public String getArrivoGestito() { return p.getString("arrivo_gestito", ""); }
    public void setArrivoGestito(String iso) { p.edit().putString("arrivo_gestito", iso).apply(); }
    public long getRiposoFine() { return p.getLong("riposo_fine", 0); }
    public boolean isRiposoTest() { return p.getBoolean("riposo_test", false); }
    public void setRiposo(long fine, boolean test) {
        p.edit().putLong("riposo_fine", fine).putBoolean("riposo_test", test).apply();
    }

    // --- Silenzio del venerdì ---
    public String getSilenzioSettimana() { return p.getString("silenzio", ""); }
    public void setSilenzioSettimana(String lunediIso) { p.edit().putString("silenzio", lunediIso).apply(); }

    // --- Anti-rumore ---
    public long getPrimoUso() { return p.getLong("primo_uso", 0); }
    public long getUltimoAvvisoRumore() { return p.getLong("avviso_rumore", 0); }
    public void setUltimoAvvisoRumore(long t) { p.edit().putLong("avviso_rumore", t).apply(); }
    public boolean isRotazioneTesti() { return p.getBoolean("rotazione", false); }
    public void setRotazioneTesti(boolean v) { p.edit().putBoolean("rotazione", v).apply(); }
    /** Restituisce l'indice corrente e lo incrementa (per la rotazione). */
    public int prossimoIndiceVariante() {
        int i = p.getInt("indice_variante", 0);
        p.edit().putInt("indice_variante", i + 1).apply();
        return i;
    }
}
