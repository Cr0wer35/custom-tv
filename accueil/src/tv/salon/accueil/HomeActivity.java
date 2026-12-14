package tv.salon.accueil;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public final class HomeActivity extends Activity {
  private Stage stage;

  @Override protected void onCreate(Bundle b) { super.onCreate(b); stage = new Stage(this, false); setContentView(stage); }
  @Override protected void onResume() { super.onResume(); stage.resume(); }
  @Override protected void onPause() { stage.pause(); super.onPause(); }
  @Override protected void onDestroy() { stage.release(); super.onDestroy(); }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); stage.hud.home(); }
}
