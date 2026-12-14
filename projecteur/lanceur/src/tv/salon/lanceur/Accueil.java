package tv.salon.lanceur;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;

/** Accueil léger du projecteur : une seule vue dessinée, même allure que l'accueil de la télé. */
public class Accueil extends Activity {
    private Ecran ecran;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ecran = new Ecran(this);
        setContentView(ecran);
    }

    @Override protected void onResume() { super.onResume(); ecran.reprendre(); }
    @Override protected void onPause() { ecran.pause(); super.onPause(); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); ecran.retourAccueil(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        return ecran.touche(e) || super.dispatchKeyEvent(e);
    }

    @Override public void onBackPressed() { /* accueil : rien */ }
}
