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
    surface.setPreserveEGLContextOnPause(true);
    surface.setRenderer(scene);
    surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
    surface.setFocusable(false);
    hud = new Hud(c, scene, surface, dream);
    addView(surface, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    addView(hud, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
  }

  void resume() { surface.onResume(); hud.start(); hud.requestFocus(); }
  void pause() { hud.stop(); surface.onPause(); }
  void release() { scene.release(); }
}
