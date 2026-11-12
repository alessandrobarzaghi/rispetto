package it.andon.studyflow.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface NotaDao {
    @Insert
    long inserisci(NotaRipasso n);

    @Query("SELECT * FROM note_ripasso ORDER BY id DESC")
    List<NotaRipasso> tutte();

    @Query("SELECT * FROM note_ripasso ORDER BY id DESC")
    LiveData<List<NotaRipasso>> osservaTutte();
}
