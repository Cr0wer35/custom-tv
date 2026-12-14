package tv.salon.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.os.SystemClock;
import android.util.Log;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Peint le tableau plein écran, puis le verre uniquement là où il y en a. */
final class Scene implements GLSurfaceView.Renderer {
  private static final String VS = "#version 300 es\nvoid main(){vec2 p=vec2(gl_VertexID&1,gl_VertexID>>1)*4.-1.;gl_Position=vec4(p,0.,1.);}";
  private static final String VG = "#version 300 es\nuniform vec4 q;out highp vec2 p;void main(){p=mix(q.xy,q.zw,vec2(gl_VertexID&1,gl_VertexID>>1));gl_Position=vec4(p.x/960.-1.,1.-p.y/540.,0.,1.);}";
  private static final String VI = "#version 300 es\nuniform vec4 q;uniform vec2 rot;out highp vec2 uv;void main(){uv=vec2(gl_VertexID&1,gl_VertexID>>1);vec2 d=(uv-.5)*q.zw;"
      + "vec2 p=q.xy+vec2(d.x*rot.x-d.y*rot.y,d.x*rot.y+d.y*rot.x);gl_Position=vec4(p.x/960.-1.,1.-p.y/540.,0.,1.);}";
  /** Marge rognée sur chaque bord : les reproductions montrent souvent la toile brute ou un bout de cadre. */
  private static final float EDGE = .02f;
  private static final long DRIFT_MS = 38000;

  // Écrits par l'interface, lus par le rendu.
  volatile float frame;
  /** Luminosité du tableau une fois la veille installée (1 = pleine). */
  volatile float lumiere = 1;
  volatile float mat, blobX, blobY, blobW, blobH, blobR, scroll;
  volatile int cards, style;
  volatile boolean ready;
  volatile float fps;

  volatile Sprite[] sprites = {};
  private final Map<String, Bitmap> uploads = new LinkedHashMap<>();
  private final Map<String, Integer> images = new HashMap<>();
  private final Runnable lost;
  private int paste;

  private final Context ctx;
  private final ExecutorService loader = Executors.newSingleThreadExecutor();
  private final Library library;
  private volatile List<Art> wanted;
  private volatile Art current;
  private Bitmap pending, pendingSoft;
  private Art pendingArt;

  private int back, glass, width, height;
  private final int[] tex = new int[4];   // nette courante, nette précédente, floue courante, floue précédente
  private final float[] ratio = new float[2];
  private final Art[] shown = new Art[2];
  private float fade = 1;
  private long last, fpsFrom;
  private int fpsCount;

  /** @param lost appelé quand la puce a tout oublié et qu'il faut renvoyer les images d'interface */
  Scene(Context c, Runnable lost) { ctx = c.getApplicationContext(); this.lost = lost; library = new Library(ctx); }

  /** Confie une image d'interface à la puce ; null la retire. */
  void image(String key, Bitmap b) { synchronized (uploads) { uploads.put(key, b); } }

  /**
   * Affiche la première œuvre disponible de la liste et prépare les suivantes en avance.
   * @param offline la collection entière, où piocher ce qui est déjà sur la télé si rien ne se télécharge
   * @param failed appelé (hors du fil d'affichage) si les œuvres demandées n'ont pas pu être téléchargées
   */
  void show(List<Art> next, List<Art> offline, Runnable failed) {
    wanted = next;
    loader.execute(() -> {
      for (int i = 0; i < next.size() && wanted == next; i++) {
        if (!put(next.get(i), true)) continue;
        for (int j = i + 1; j < next.size() && wanted == next; j++) library.fetch(next.get(j));
        return;
      }
      if (wanted != next) return;
      failed.run();
      int from = Math.max(0, offline.indexOf(next.get(0)));
      for (int i = 0; i < offline.size() && wanted == next; i++) if (put(offline.get((from + i) % offline.size()), false)) return;
    });
  }

  private boolean put(Art a, boolean online) {
    Bitmap b = library.load(a, online);
    if (b == null) return false;
    Bitmap soft = soften(b);
    synchronized (this) { pending = b; pendingSoft = soft; pendingArt = a; }
    return true;
  }

  /** Œuvre à l'écran, pour le cartel. */
  Art current() { return current; }

  /** Copie réduite et floutée une fois pour toutes : le verre dépoli n'a plus qu'une lecture à faire par pixel. */
  private static Bitmap soften(Bitmap src) {
    int w = 320, h = Math.max(1, Math.round(320f * src.getHeight() / src.getWidth()));
    Bitmap half = Bitmap.createScaledBitmap(src, w * 2, h * 2, true), small = Bitmap.createScaledBitmap(half, w, h, true);
    half.recycle();
    int[] a = new int[w * h], b = new int[w * h];
    small.getPixels(a, 0, w, 0, 0, w, h);
    small.recycle();
    for (int i = 0; i < 2; i++) { box(a, b, w, h); box(b, a, h, w); }
    return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888);
  }

  /** Moyenne glissante horizontale, écrite transposée : deux appels floutent dans les deux sens. */
  private static void box(int[] in, int[] out, int w, int h) {
    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
      int r = 0, g = 0, b = 0;
      for (int d = -1; d <= 1; d++) { int c = in[y * w + Math.max(0, Math.min(w - 1, x + d))]; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; }
      out[x * h + y] = 0xff000000 | r / 3 << 16 | g / 3 << 8 | b / 3;
    }
  }

  void release() { loader.shutdownNow(); }

  boolean busy() { synchronized (this) { return pending != null || fade < 1; } }

  @Override public void onSurfaceCreated(GL10 gl, EGLConfig cfg) {
    back = program("fond.glsl");
    glass = program("verre.glsl");
    paste = program("image.glsl");
    images.clear();
    lost.run();
    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
    java.util.Arrays.fill(tex, 0);
    locs.clear();
    shown[0] = shown[1] = null;
    List<Art> again = wanted;
    boolean none;
    synchronized (this) { none = pending == null; }
    if (again != null && none) show(again, again, () -> { });
    last = fpsFrom = SystemClock.uptimeMillis();
  }

  private int program(String file) {
    String fs;
    try (InputStream in = ctx.getAssets().open(file)) { fs = new String(in.readAllBytes()); }
    catch (Exception e) { throw new IllegalStateException(e); }
    int p = GLES30.glCreateProgram();
    GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, file.equals("image.glsl") ? VI : file.equals("verre.glsl") ? VG : VS));
    GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs));
    GLES30.glLinkProgram(p);
    GLES30.glUseProgram(p);
    String[] units = {"A", "P", "AF", "PF"};
    for (int i = 0; i < 4; i++) GLES30.glUniform1i(GLES30.glGetUniformLocation(p, units[i]), i);
    return p;
  }

  private static int compile(int type, String src) {
    int s = GLES30.glCreateShader(type);
    GLES30.glShaderSource(s, src);
    GLES30.glCompileShader(s);
    int[] ok = new int[1];
    GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
    if (ok[0] == 0) throw new IllegalStateException("shader : " + GLES30.glGetShaderInfoLog(s));
    return s;
  }

  private int using;
  private final java.util.Map<String, Integer> locs = new java.util.HashMap<>();
  private int loc(String n) { return locs.computeIfAbsent(using + n, x -> GLES30.glGetUniformLocation(using, n)); }
  private void use(int p) { using = p; GLES30.glUseProgram(p); }

  @Override public void onSurfaceChanged(GL10 gl, int w, int h) { width = w; height = h; GLES30.glViewport(0, 0, w, h); }

  private void upload() {
    Bitmap b, f; Art a;
    synchronized (this) {
      if (pending == null || fade < 1) return;
      b = pending; f = pendingSoft; a = pendingArt; pending = pendingSoft = null;
    }
    GLES30.glDeleteTextures(2, new int[] {tex[1], tex[3]}, 0);
    tex[1] = tex[0]; tex[3] = tex[2]; ratio[1] = ratio[0]; shown[1] = shown[0];
    ratio[0] = b.getWidth() / (float) b.getHeight();
    tex[0] = texture(b, true); tex[2] = texture(f, false); shown[0] = a; current = a;
    fade = shown[1] == null ? 1 : 0;
    ready = true;
  }

  private static int texture(Bitmap b, boolean mips) {
    int[] t = new int[1];
    GLES30.glGenTextures(1, t, 0);
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0]);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, mips ? GLES30.GL_LINEAR_MIPMAP_NEAREST : GLES30.GL_LINEAR);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_MIRRORED_REPEAT);
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_MIRRORED_REPEAT);
    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, b, 0);
    if (mips) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
    b.recycle();
    return t[0];
  }

  private void camera(String name, int i, double s) {
    float r = ratio[i], k = 16f / 9f;
    float w = Math.min(1, k / r) / 1.07f, h = Math.min(1, r / k) / 1.07f;
    GLES30.glUniform4f(loc(name), clamp((float) (.38 + .24 * s), w), clamp((float) (.36 + .24 * s), h), w, h);
  }

  private void paste() {
    synchronized (uploads) {
      for (Map.Entry<String, Bitmap> e : uploads.entrySet()) {
        Integer old = images.remove(e.getKey());
        if (old != null) GLES30.glDeleteTextures(1, new int[] {old}, 0);
        if (e.getValue() != null) images.put(e.getKey(), texture(e.getValue(), false));
      }
      uploads.clear();
    }
    use(paste);
    GLES30.glEnable(GLES30.GL_BLEND);
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
    for (Sprite s : sprites) {
      Integer t = images.get(s.key);
      if (t == null || s.alpha <= 0) continue;
      GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t);
      GLES30.glUniform4f(loc("q"), s.x + s.w / 2, s.y + s.h / 2, s.w, s.h);
      GLES30.glUniform2f(loc("rot"), (float) Math.cos(s.angle), (float) Math.sin(s.angle));
      GLES30.glUniform1f(loc("al"), s.alpha);
      GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
    }
    GLES30.glDisable(GLES30.GL_BLEND);
  }

  private void common(double s, float g) {
    GLES30.glUniform1f(loc("k"), fade * fade * (3 - 2 * fade));
    GLES30.glUniform1f(loc("g"), g);
    GLES30.glUniform2f(loc("R"), width, height);
    camera("ca", 0, s);
    if (fade < 1) camera("cp", 1, s);
  }

  /** Une plaque de verre et son ombre ; la loupe de sélection lit l'image nette, les cartes l'image floutée. */
  private void plate(float x, float y, float hw, float hh, float r, boolean lens) {
    if (x + hw < -40 || x - hw > 1960) return;
    GLES30.glUniform4f(loc("q"), x - hw - 40, y - hh - 30, x + hw + 40, y + hh + 56);
    GLES30.glUniform4f(loc("b"), x, y, hw, hh);
    GLES30.glUniform1f(loc("br"), r);
    GLES30.glUniform1f(loc("lens"), lens ? 1 : 0);
    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
  }

  private static float clamp(float v, float size) { return Math.min(1 - EDGE - size / 2, Math.max(EDGE + size / 2, v)); }

  @Override public void onDrawFrame(GL10 gl) {
    long now = SystemClock.uptimeMillis();
    float dt = Math.min(.05f, (now - last) / 1000f);
    last = now;
    synchronized (this) { fade = Math.min(1, fade + dt / 1.8f); }
    upload();
    if (shown[0] == null) { GLES30.glClearColor(0, 0, 0, 1); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT); return; }
    double s = .5 - .5 * Math.cos(now % (DRIFT_MS * 2) / (double) DRIFT_MS * Math.PI);
    for (int i = 0; i < 4; i++) { GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[i]); }
    float m = mat, g = Math.max(0, 1 - m * 1.8f);
    use(back);
    common(s, g);
    GLES30.glUniform1f(loc("m"), m);
    GLES30.glUniform1f(loc("fr"), frame);
    GLES30.glUniform1f(loc("lu"), lumiere);
    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
    if (g > 0 && style != Prefs.MATTE) {
      use(glass);
      common(s, g);
      GLES30.glEnable(GLES30.GL_BLEND);
      plate(1692, 112, 132, 42, 16, false);
      if (style == Prefs.GLASS) {
        int n = cards;
        for (int i = 0; i < n; i++) plate(Hud.X0 + i * Hud.PITCH + Hud.CW / 2 - scroll, Hud.CY, Hud.CW / 2, Hud.CH / 2, 14, false);
        plate(Hud.X0 + n * Hud.PITCH + Hud.PLUS_W / 2 - scroll, Hud.CY, Hud.PLUS_W / 2, Hud.CH / 2, 14, false);
      }
      plate(blobX, blobY, blobW / 2, blobH / 2, Math.min(blobR, Math.min(blobW, blobH) / 2), true);
      GLES30.glDisable(GLES30.GL_BLEND);
    }
    paste();
    if (++fpsCount >= 60) { fps = fpsCount * 1000f / (now - fpsFrom); fpsCount = 0; fpsFrom = now; Log.d("Accueil", "images/s " + fps); }
  }
}
