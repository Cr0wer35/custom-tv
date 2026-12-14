package tv.salon.accueil;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

/** Écran de veille : le tableau encadré. Les flèches changent d'œuvre, toute autre touche réveille. */
public final class VeilleService extends DreamService {
  private Stage stage;

  @Override public void onAttachedToWindow() {
    super.onAttachedToWindow();
    setInteractive(true);
    setFullscreen(true);
    stage = new Stage(this, true);
    setContentView(stage);
  }

  @Override public void onDreamingStarted() { super.onDreamingStarted(); stage.resume(); }
  @Override public void onDreamingStopped() { stage.pause(); super.onDreamingStopped(); }
  @Override public void onDetachedFromWindow() { stage.release(); super.onDetachedFromWindow(); }

  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    switch (e.getKeyCode()) {
      case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
        if (e.getAction() == KeyEvent.ACTION_DOWN) stage.hud.onKeyDown(e.getKeyCode(), e);
        return true;
      default:
        if (e.getAction() == KeyEvent.ACTION_UP) wakeUp();
        return true;
    }
  }
}
