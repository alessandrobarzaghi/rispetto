package it.andon.studyflow;

import android.app.Application;

import it.andon.studyflow.sched.NotificationHelper;

public class AndonApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.creaCanali(this);
    }
}
