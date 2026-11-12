package it.andon.studyflow.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Un blocco del programma settimanale (uno per giorno lun-gio). */
@Entity(tableName = "blocchi")
public class BloccoStudio {
    @PrimaryKey(autoGenerate = true)
    public long id;
    /** Data (yyyy-MM-dd) del lunedì della settimana a cui appartiene. */
    public String settimana;
    /** 1 = lunedì ... 4 = giovedì. */
    public int giorno;
    public String materia;
    public int durataMin;
    /** Descrizione / pagine, es. "Leopardi, pagg. 312-315". */
    public String descrizione;
    public String stato = Stato.PIANIFICATO;
    public long aggiornatoIl;
}
