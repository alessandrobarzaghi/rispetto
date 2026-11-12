package it.andon.studyflow.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface BloccoDao {
    @Insert
    long inserisci(BloccoStudio b);

    @Update
    void aggiorna(BloccoStudio b);

    @Query("DELETE FROM blocchi WHERE settimana = :sett")
    void eliminaSettimana(String sett);

    @Query("SELECT * FROM blocchi WHERE settimana = :sett ORDER BY giorno")
    List<BloccoStudio> perSettimana(String sett);

    @Query("SELECT * FROM blocchi WHERE settimana = :sett ORDER BY giorno")
    LiveData<List<BloccoStudio>> osservaSettimana(String sett);

    @Query("SELECT * FROM blocchi WHERE settimana = :sett AND giorno = :g LIMIT 1")
    BloccoStudio perGiorno(String sett, int g);

    @Query("SELECT * FROM blocchi WHERE settimana = :sett AND stato = 'SLITTATO' LIMIT 1")
    BloccoStudio slittato(String sett);

    @Query("SELECT * FROM blocchi WHERE id = :id")
    BloccoStudio perId(long id);
}
