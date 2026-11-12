package it.andon.studyflow.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Riga del log interno: serve a capire perché un'automazione non è partita. */
@Entity(tableName = "log_eventi")
public class EventoLog {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long timestamp;
    /** GEOFENCE, ALLARME, NOTIFICA, AZIONE, SISTEMA... */
    public String tipo;
    public String dettaglio;
    /** true = andato a buon fine. */
    public boolean esito;
}
