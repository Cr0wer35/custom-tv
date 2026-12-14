package tv.salon.accueil;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.widget.FrameLayout;

/** La scène peinte et l'interface posée dessus, communes à l'accueil et à la veille. */
final class Stage extends FrameLayout {
  Hud hud;
  private final GLSurfaceView surface;
  private final Scene scene;

  Stage(Context c, boolean dream) {
    super(c);
    scene = new Scene(c, () -> { if (Stage.this.hud != null) Stage.this.hud.forget(); });
    surface = new GLSurfaceView(c);
    surface.setEGLContextClientVersion(3);
    surface.setEGLConfigChooser(8, 8, 8, 0, 0, 0);
    // Sur un appareil à peu de mémoire (le projecteur), on rend la mémoire graphique dès qu'une appli
    // passe devant ; la scène se reconstruit seule au retour (Scene.onSurfaceCreated).
    surface.setPreserveEGLContextOnPause(!leger(c));
    surface.setRenderer(scene);
    surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
    surface.setFocusable(false);
    hud = new Hud(c, scene, surface, dream);
    addView(surface, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    addView(hud, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
  }

  /** Moins de 2,2 Go de mémoire : le projecteur (1,86 Go), pas la télé (2,45 Go). */
  static boolean leger(Context c) {
    android.app.ActivityManager am = c.getSystemService(android.app.ActivityManager.class);
    android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
    am.getMemoryInfo(m);
    return am.isLowRamDevice() || m.totalMem < 2_200_000_000L;
  }

  void resume() { surface.onResume(); hud.start(); hud.requestFocus(); }
  void pause() { hud.stop(); surface.onPause(); }
  void release() { scene.release(); }
}
