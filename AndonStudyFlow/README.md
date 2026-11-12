# Andon Study Flow — Fase 1A (motore Modulo 1)

## Compilare ed eseguire
1. Android Studio (Koala o più recente), JDK 17 (Settings > Build > Gradle > Gradle JDK = 17).
2. File > Open > cartella `AndonStudyFlow`. Accetta di sincronizzare Gradle
   (il wrapper punta a Gradle 8.9; se manca il jar, Android Studio lo genera da solo).
3. Collega un telefono reale (Android 8+, con Google Play Services) oppure un emulatore con Google APIs.
   Il geofence va provato su telefono vero.
4. Run 'app'.
5. Test unitari: `./gradlew testDebugUnitTest` oppure tasto destro su `app/src/test` > Run Tests.

## Prova rapida (10 minuti)
1. Pulsanti 1, 2, 3 (permessi, allarmi esatti, batteria).
2. Pulsante 4 a casa (imposta casa), pulsante 5 (programma di esempio).
3. Pulsante 6 (Attiva).
4. "TEST: simula arrivo": dopo ~1 minuto arriva la notifica col compito e 3 pulsanti.
5. Leggi il log in fondo alla schermata: ogni passaggio è registrato con [ok]/[NO].
