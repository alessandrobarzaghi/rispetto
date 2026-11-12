package it.andon.studyflow.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Nota del venerdì: risposta a "Ripasso finito?" con data. */
@Entity(tableName = "note_ripasso")
public class NotaRipasso {
    @PrimaryKey(autoGenerate = true)
    public long id;
    /** Data yyyy-MM-dd. */
    public String data;
    public boolean finito;
    public String testo;
}
