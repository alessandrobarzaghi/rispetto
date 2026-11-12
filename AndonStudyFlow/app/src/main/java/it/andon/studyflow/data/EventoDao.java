package it.andon.studyflow.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface EventoDao {
    @Insert
    void inserisci(EventoLog e);

    @Query("SELECT * FROM log_eventi ORDER BY id DESC LIMIT :n")
    List<EventoLog> ultimi(int n);

    @Query("SELECT * FROM log_eventi ORDER BY id DESC LIMIT :n")
    LiveData<List<EventoLog>> osservaUltimi(int n);
}
