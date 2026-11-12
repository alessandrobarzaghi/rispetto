package it.andon.studyflow.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {BloccoStudio.class, NotaRipasso.class, EventoLog.class},
        version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    /** Esecutore a thread singolo (FIFO): tutte le scritture sul DB passano da qui. */
    public static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private static volatile AppDatabase istanza;

    public abstract BloccoDao bloccoDao();
    public abstract NotaDao notaDao();
    public abstract EventoDao eventoDao();

    public static AppDatabase get(Context ctx) {
        if (istanza == null) {
            synchronized (AppDatabase.class) {
                if (istanza == null) {
                    istanza = Room.databaseBuilder(ctx.getApplicationContext(),
                            AppDatabase.class, "andon_study_flow.db").build();
                }
            }
        }
        return istanza;
    }
}
