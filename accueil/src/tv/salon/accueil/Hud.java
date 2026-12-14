package tv.salon.accueil;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** L'interface : prépare les images (cartes, heure, panneaux, cartel) que la scène assemble, et répond à la télécommande. */
final class Hud extends View implements Choreographer.FrameCallback {
  // Repère fixe 1920 x 1080, partagé avec le shader.
  static final float CW = 252, CH = 142, PITCH = 276, X0 = 96, CY = 884, PLUS_W = 72;
  private static final float PANEL_W = 640, ROW_H = 64, FRAME = 26;
  private static final long STEP_MS = 2 * 60_000L, RETURN_MS = 60_000L;
  private static final long CARTEL_MS = 9000;
  /** Mesure de fluidité : `setprop log.tag.Accueil VERBOSE` puis relancer l'appli. */
  private static final boolean FULL_SPEED = Log.isLoggable("Accueil", Log.VERBOSE);
  private static final String[] TOOLS = {"Ambiance", "Sources", "Réglages"};
  private static final String ADD = "Ajouter nos photos";
  /** Temps laissé à un envoi en cours après la fermeture du panneau. */
  private static final long SERVER_IDLE_NS = 60_000_000_000L;
  private static final int WHITE = 0xfff4f4f2, INK = 0xff131415, DARK = 0xff17181a, SOFT = 0xffb5b6b4;

  private static final class Brand {
    final String logo, name; final int color;
    Brand(String logo, String name, int color) { this.logo = logo; this.name = name; this.color = color; }
  }
  private static final Map<String, Brand> BRANDS = new HashMap<>();
  static {
    BRANDS.put("com.google.android.youtube.tv", new Brand("youtube", "YouTube", 0xfff6f6f6));
    BRANDS.put("com.netflix.ninja", new Brand("netflix", "Netflix", 0xff0b0b0b));
    BRANDS.put("com.canal.android.canal", new Brand("canal", "Canal+", 0xff1c1f23));
    BRANDS.put("com.amazon.amazonvideo.livingroom", new Brand("prime", "Prime Video", 0xff0578ff));
    BRANDS.put("deezer.android.app", new Brand("deezer", "Deezer", 0xff17111f));
    BRANDS.put("com.tcl.browser", new Brand(null, "Navigateur", 0xff2b5560));
    BRANDS.put("com.phlox.tvwebbrowser", new Brand(null, "Navigateur", 0xff2b5560));
    BRANDS.put("com.disney.disneyplus", new Brand("disney", "Disney+", 0xff0a3a52));
    BRANDS.put("fr.tf1.mytf1", new Brand("tf1", "TF1+", 0xff0a1a5c));
    BRANDS.put("fr.m6.m6replay", new Brand("m6", "M6+", 0xff15161a));
    BRANDS.put("tv.arte.plus7", new Brand("arte", "Arte", 0xfffb4d12));
    BRANDS.put("fr.francetv.pluzz", new Brand("francetv", "France.tv", 0xff101114));
    BRANDS.put("tv.molotov.app", new Brand("molotov", "Molotov", 0xffffbe00));
    BRANDS.put("com.spotify.tv.android", new Brand("spotify", "Spotify", 0xff101512));
    BRANDS.put("tv.twitch.android.app", new Brand("twitch", "Twitch", 0xff9246ff));
  }

  private static final class Row {
    final String title, app, value; final boolean on; final Runnable run;
    Row(String title, String app, boolean on, Runnable run) { this(title, app, on, "", run); }
    Row(String title, String app, boolean on, String value, Runnable run) { this.title = title; this.app = app; this.on = on; this.value = value; this.run = run; }
  }

  private final Scene scene;
  private final GLSurfaceView surface;
  private final Prefs prefs;
  private final boolean dream;
  private final Map<String, Object> sent = new HashMap<>();
  private final List<Sprite> frame = new ArrayList<>();
  private volatile boolean lost;
  private final Map<String, Bitmap> pictures = new HashMap<>();
  private final Map<String, String> installed = new HashMap<>();
  private final List<String> order = new ArrayList<>();
  private final Map<String, Float> slide = new HashMap<>();
  private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final RectF box = new RectF();
  private final Path clip = new Path();
  private final Typeface medium, semibold;
  private final SimpleDateFormat hour = new SimpleDateFormat("HH:mm", Locale.FRANCE), day = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE);

  private int sel, artIndex;
  private int[] bag; private int bagPos; private String bagFor; private final java.util.Random rng = new java.util.Random();
  private boolean veille, moving, armed, running;
  private String panel, label = "", toast = "", collectionFlash = "", minute = "";
  private List<Row> rows = new ArrayList<>();
  private int row;
  private float mat, scroll, panelOpen, rowScroll, bx, by, bw, bh, br, vx, vy;
  private long last, artAt, toastUntil, flashUntil;
  private boolean even, dirty = true;
  private float labelW;
  private PhotoServer server;
  private boolean[][] code;

  Hud(Context c, Scene scene, GLSurfaceView surface, boolean dream) {
    super(c);
    setWillNotDraw(true);
    this.scene = scene; this.surface = surface; this.dream = dream;
    prefs = new Prefs(c);
    medium = new Typeface.Builder(c.getAssets(), "police.ttf").setFontVariationSettings("'wght' 500").build();
    semibold = new Typeface.Builder(c.getAssets(), "police.ttf").setFontVariationSettings("'wght' 600").build();
    line.setStyle(Paint.Style.STROKE);
    line.setStrokeCap(Paint.Cap.ROUND);
    line.setStrokeJoin(Paint.Join.ROUND);
    veille = dream;
    setFocusable(true);
    setFocusableInTouchMode(true);
    setDefaultFocusHighlightEnabled(false);
    if (!dream) refreshApps();
    startArt();
    scene.style = prefs.style;
    scene.cards = prefs.apps.size();
    scene.frame = prefs.frame ? FRAME : 0;
    scene.lumiere = prefs.lumiere / 100f;
    show();
    float[] t = target();
    bx = t[0]; by = t[1]; bw = t[2]; bh = t[3]; br = t[4];
    rename();
  }

  // ---------- cycle de vie ----------

  /** La puce a perdu ses images : tout renvoyer. */
  void forget() { lost = true; }

  void start() {
    if (running) return;
    running = true;
    last = SystemClock.uptimeMillis();
    String before = prefs.collection;
    prefs.refresh();
    if (!before.equals(prefs.collection)) { startArt(); show(); }
    // Au retour d'une appli, un nouveau tableau attend.
    if (artAt > 0 && last - artAt > RETURN_MS) { startArt(); show(); } else artAt = last;
    Choreographer.getInstance().postFrameCallback(this);
  }

  void stop() { running = false; Choreographer.getInstance().removeFrameCallback(this); if (ADD.equals(panel)) panel = null; closeServer(); }

  private void closeServer() { if (server != null) { server.stop(); server = null; } }

  /** Affiche le QR code et attend les photos. */
  private void receive() {
    closeServer();
    try {
      byte[] page;
      try (InputStream in = getContext().getAssets().open("photos.html")) { page = in.readAllBytes(); }
      server = new PhotoServer(Art.photoDir(getContext()), page, () -> post(this::photosChanged));
      code = Qr.of(server.url);
      open(ADD);
    } catch (java.io.IOException e) { Log.w("Accueil", "réception impossible", e); say("Connectez d'abord la télé au Wi-Fi"); }
  }

  private void photosChanged() {
    String before = prefs.collection;
    prefs.refresh();
    if (before.equals(Art.PHOTOS)) { artIndex = prefs.lastArt(); show(); }
    if (panel != null) fillRows();
    dirty = true;
  }

  /** Touche Accueil : on revient à l'état de départ. */
  void home() {
    if (veille) sleep(false);
    panel = null;
    if (moving) drop();
    go(0);
  }

  void refreshApps() {
    PackageManager pm = getContext().getPackageManager();
    installed.clear();
    order.clear();
    for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
      String p = r.activityInfo.packageName;
      if (p.equals(getContext().getPackageName()) || installed.containsKey(p)) continue;
      Brand b = BRANDS.get(p);
      installed.put(p, b != null ? b.name : String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm)));
      order.add(p);
    }
    order.sort((a, b) -> {
      boolean x = BRANDS.containsKey(a), y = BRANDS.containsKey(b);
      return x != y ? (x ? -1 : 1) : installed.get(a).compareToIgnoreCase(installed.get(b));
    });
    if (prefs.apps.removeIf(p -> !installed.containsKey(p))) Log.i("Accueil", "applis absentes retirées de la rangée");
    sel = Math.min(sel, prefs.apps.size() + TOOLS.length);
  }

  // ---------- état ----------

  private int n() { return prefs.apps.size(); }
  private boolean onTool() { return sel > n(); }

  private float[] target() {
    if (onTool()) return new float[] {1604 + (sel - n() - 1) * 88, 112, 104, 100, 24};
    float w = sel == n() ? PLUS_W : CW;
    return new float[] {X0 + sel * PITCH + w / 2 - scrollTarget(), CY, w * 1.06f + 20, CH * 1.06f + 20, 24};
  }

  private float scrollGoal;
  private float scrollTarget() {
    if (onTool()) return scrollGoal;
    float l = X0 + sel * PITCH, r = l + (sel == n() ? PLUS_W : CW);
    if (r - scrollGoal > 1824) scrollGoal = r - 1824;
    if (l - scrollGoal < X0) scrollGoal = l - X0;
    return scrollGoal = Math.max(0, scrollGoal);
  }

  private void rename() {
    if (moving) label = "Déplacer " + installed.get(prefs.apps.get(sel)) + " : flèches, OK pour poser, bas pour retirer";
    else if (onTool()) label = TOOLS[sel - n() - 1];
    else if (sel == n()) label = "Ajouter";
    else label = installed.get(prefs.apps.get(sel));
    setContentDescription(label);
    scene.cards = n();
    scene.style = prefs.style;
    dirty = true;
  }

  private void go(int i) { sel = Math.max(0, Math.min(n() + TOOLS.length, i)); rename(); }

  private void say(String s) { toast = s; toastUntil = SystemClock.uptimeMillis() + 2600; dirty = true; }

  private void drop() { moving = false; prefs.save(); rename(); }

  void sleep(boolean on) { veille = on; panel = null; if (moving) drop(); artAt = SystemClock.uptimeMillis(); dirty = true; }

  private void step(int d) {
    int size = prefs.arts().size();
    if (size == 0) return;
    if (prefs.collection.equals(Art.PHOTOS)) {
      artIndex = (artIndex + d + size) % size;
    } else {
      if (bag == null || !prefs.collection.equals(bagFor) || bag.length != size) reshuffle();
      bagPos = (bagPos + d + size) % size;
      artIndex = bag[bagPos];
    }
    prefs.saveArt(artIndex);
    artAt = SystemClock.uptimeMillis();
    show();
    dirty = true;
  }

  /** Point de départ : tableau au hasard pour les collections, photo la plus récente pour « Nos photos ». */
  private void startArt() {
    int size = prefs.arts().size();
    if (size == 0) { artIndex = 0; return; }
    if (prefs.collection.equals(Art.PHOTOS)) { artIndex = prefs.lastArt(); return; }
    reshuffle();
    bagPos = rng.nextInt(size);
    artIndex = bag[bagPos];
    prefs.saveArt(artIndex);
  }

  /** Mélange l'ordre des tableaux de la collection courante (ordre différent à chaque fois). */
  private void reshuffle() {
    int n = prefs.arts().size();
    bag = new int[n];
    for (int i = 0; i < n; i++) bag[i] = i;
    for (int i = n - 1; i > 0; i--) { int j = rng.nextInt(i + 1); int t = bag[i]; bag[i] = bag[j]; bag[j] = t; }
    bagFor = prefs.collection;
    bagPos = 0;
  }

  /** L'œuvre choisie, puis quelques suivantes à précharger (ou à prendre à la place si elle est indisponible). */
  private void show() {
    List<Art> all = prefs.arts(), next = new ArrayList<>();
    int size = all.size();
    boolean shuf = bag != null && bag.length == size && prefs.collection.equals(bagFor) && !prefs.collection.equals(Art.PHOTOS);
    for (int i = 0; i < Math.min(6, size); i++) {
      int idx = shuf ? bag[(bagPos + i) % size] : (artIndex + i) % size;
      next.add(all.get(idx));
    }
    scene.show(next, all, () -> post(() -> say("Pas de connexion : seuls les tableaux déjà sur la télé s'affichent")));
  }

  private void collection(String name) {
    if (name.equals(prefs.collection)) { step(1); return; }   // rechoisir la même ambiance : tableau suivant
    prefs.collection = name;
    prefs.save();
    startArt();
    show();
  }

  private void turn(int d) {
    List<String> k = prefs.collections();
    collection(k.get((k.indexOf(prefs.collection) + d + k.size()) % k.size()));
    collectionFlash = prefs.collection;
    flashUntil = SystemClock.uptimeMillis() + 2500;
  }

  // ---------- actions ----------

  private void act() {
    if (sel < n()) launch(prefs.apps.get(sel));
    else if (sel == n()) open("Applications");
    else open(TOOLS[sel - n() - 1]);
  }

  private void launch(String pkg) {
    Intent i = getContext().getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
    if (i == null) say(installed.get(pkg) + " ne peut pas s'ouvrir"); else start(i);
  }

  private void start(Intent i) {
    try { getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    catch (RuntimeException e) { Log.e("Accueil", "ouverture refusée : " + i, e); say("Ouverture impossible"); }
  }

  private void open(String name) {
    panel = name;
    row = 0; rowScroll = 0;
    if (name.equals("Applications")) refreshApps();
    fillRows();
    if (name.equals("Ambiance")) for (int i = 0; i < rows.size(); i++) if (rows.get(i).on) { row = i; break; }
    dirty = true;
  }

  private void fillRows() {
    rows = new ArrayList<>();
    switch (panel) {
      case "Ambiance":
        for (String c : prefs.collections()) rows.add(new Row(c, null, c.equals(prefs.collection), () -> collection(c)));
        rows.add(new Row(ADD, null, false, this::receive));
        break;
      case ADD:
        rows.add(new Row("Terminé", null, false, () -> {
          panel = null;
          if (server != null && server.received > 0 && prefs.photoCount() > 0) {
            if (!prefs.collection.equals(Art.PHOTOS)) collection(Art.PHOTOS);
            artIndex = -1;   // la plus récente d'abord
            step(1);
          }
        }));
        break;
      case "Réglages":
        rows.add(new Row("Cartes", null, false, Prefs.STYLES[prefs.style], () -> { prefs.style = (prefs.style + 1) % Prefs.STYLES.length; prefs.save(); }));
        rows.add(new Row("Cadre en veille", null, false, prefs.frame ? "Fin" : "Sans", () -> { prefs.frame = !prefs.frame; scene.frame = prefs.frame ? FRAME : 0; prefs.save(); }));
        rows.add(new Row("Luminosité en veille", null, false, prefs.lumiere + " %", () -> {
          int i = 0;
          while (i < Prefs.LUMIERES.length && Prefs.LUMIERES[i] != prefs.lumiere) i++;
          prefs.lumiere = Prefs.LUMIERES[(i + 1) % Prefs.LUMIERES.length];
          scene.lumiere = prefs.lumiere / 100f;
          prefs.save();
        }));
        rows.add(new Row("Voir la veille", null, false, () -> sleep(true)));
        rows.add(new Row("Réglages de la télé", null, false, () -> { panel = null; start(new Intent(Settings.ACTION_SETTINGS)); }));
        break;
      case "Applications":
        for (String p : order) rows.add(new Row(installed.get(p), p, prefs.apps.contains(p), () -> {
          if (!prefs.apps.remove(p)) prefs.apps.add(p);
          prefs.save();
          sel = n();
        }));
        break;
      default:
        TvInputManager tv = (TvInputManager) getContext().getSystemService(Context.TV_INPUT_SERVICE);
        List<TvInputInfo> in = tv == null ? new ArrayList<>() : new ArrayList<>(tv.getTvInputList());
        in.removeIf(x -> x.getType() != TvInputInfo.TYPE_HDMI || x.getParentId() != null);
        in.sort((a, b) -> a.getId().compareTo(b.getId()));
        for (TvInputInfo x : in) rows.add(new Row(String.valueOf(x.loadLabel(getContext())), null, false, () -> {
          panel = null;
          start(new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(x.getId())));
        }));
        if (getContext().getPackageManager().getLeanbackLaunchIntentForPackage("com.tcl.tv") != null)
          rows.add(new Row("Chaînes TV", null, false, () -> { panel = null; launch("com.tcl.tv"); }));
        if (rows.isEmpty()) rows.add(new Row("Aucune source", null, false, () -> panel = null));
    }
    row = Math.min(row, rows.size() - 1);
  }

  // ---------- télécommande ----------

  @Override public boolean onKeyDown(int k, KeyEvent e) {
    boolean l = k == KeyEvent.KEYCODE_DPAD_LEFT, r = k == KeyEvent.KEYCODE_DPAD_RIGHT, u = k == KeyEvent.KEYCODE_DPAD_UP, d = k == KeyEvent.KEYCODE_DPAD_DOWN;
    boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER, back = k == KeyEvent.KEYCODE_BACK;
    if (!(l || r || u || d || ok || back)) return super.onKeyDown(k, e);
    boolean again = e.getRepeatCount() > 0;
    if (veille) {
      if (again) return true;
      if (l || r) step(r ? 1 : -1); else if (u || d) turn(d ? 1 : -1); else if (dream) return false; else sleep(false);
      return true;
    }
    if (panel != null) {
      if (u || d) row = (row + (d ? 1 : -1) + rows.size()) % rows.size();
      else if (ok && !again) { rows.get(row).run.run(); rename(); if (panel != null) fillRows(); }
      else if (back || l) panel = null;
      dirty = true;
      return true;
    }
    if (moving) {
      if (l || r) {
        int j = sel + (r ? 1 : -1);
        if (j >= 0 && j < n()) { prefs.apps.add(j, prefs.apps.remove(sel)); go(j); }
      } else if (d) { prefs.apps.remove(sel); drop(); }
      else if (!again) drop();
      return true;
    }
    if (ok) {
      if (!again) armed = true;
      else if (armed && sel < n() && (e.isLongPress() || e.getEventTime() - e.getDownTime() > 500)) { armed = false; moving = true; rename(); }
      return true;
    }
    if (back) { if (!again) sleep(true); return true; }
    if (l && sel != n() + 1) go(sel - 1);
    if (r && sel != n()) go(sel + 1);
    if (u && !onTool()) go(n() + 1);
    if (d && onTool()) go(0);
    return true;
  }

  @Override public boolean onKeyUp(int k, KeyEvent e) {
    if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { if (armed) { armed = false; act(); } return true; }
    return super.onKeyUp(k, e);
  }

  // ---------- animation ----------

  @Override public void doFrame(long nanos) {
    if (!running) return;
    long now = SystemClock.uptimeMillis();
    float dt = Math.min(.033f, (now - last) / 1000f);
    last = now;
    if (now - artAt > STEP_MS) step(1);
    if (scene.current() != seen) { seen = scene.current(); artAt = now; dirty = true; }
    if (server != null && !ADD.equals(panel) && System.nanoTime() - server.lastUse > SERVER_IDLE_NS) closeServer();
    float goal = veille ? 1 : 0;
    boolean busy = scene.busy() || fading(now, toastUntil) || fading(now, flashUntil) || veille && fading(now, artAt + CARTEL_MS);
    if (scene.ready && mat != goal) { mat += (goal - mat) * (1 - Math.exp(-dt * 3.2)); if (Math.abs(goal - mat) < .002f) mat = goal; busy = true; }
    float s = scrollTarget();
    float[] t = target();
    float q = (float) (1 - Math.exp(-dt * 14));
    float ax = (t[0] - bx) * 210 - vx * 23, ay = (t[1] - by) * 210 - vy * 23;
    vx += ax * dt; bx += vx * dt; vy += ay * dt; by += vy * dt;
    bw += (t[2] - bw) * q; bh += (t[3] - bh) * q; br += (t[4] - br) * q; scroll += (s - scroll) * q;
    busy |= Math.abs(t[0] - bx) + Math.abs(t[1] - by) + Math.abs(t[2] - bw) + Math.abs(s - scroll) + Math.abs(vx) * .05f > .4f;
    float po = panel != null ? 1 : 0;
    if (panelOpen != po) { panelOpen += (po - panelOpen) * q; if (Math.abs(po - panelOpen) < .003f) panelOpen = po; busy = true; }
    for (int i = 0; i < n(); i++) {
      String p = prefs.apps.get(i);
      float x = X0 + i * PITCH, c = slide.getOrDefault(p, x);
      if (Math.abs(x - c) > .5f) { slide.put(p, c + (x - c) * q); busy = true; } else slide.put(p, x);
    }
    float stretch = Math.min(70, Math.abs(vx) * .035f);
    scene.mat = mat; scene.blobX = bx; scene.blobY = by; scene.blobW = bw + stretch; scene.blobH = bh - stretch * .25f; scene.blobR = br; scene.scroll = scroll;
    String m = hour.format(new Date());
    if (!m.equals(minute)) { minute = m; dirty = true; }
    busy |= dirty || moving || lost;
    if (busy) compose();
    dirty = false;
    // Au repos, la dérive du tableau se contente d'une image sur deux.
    even = !even;
    if (busy || even || FULL_SPEED) surface.requestRender();
    Choreographer.getInstance().postFrameCallback(this);
  }

  // ---------- dessin ----------

  private interface Painter { void paint(Canvas c); }

  /** Pose une image ; elle n'est redessinée que si son état a changé. */
  private void put(String key, Object state, float x, float y, float w, float h, float a, float scale, float angle, Painter p) {
    if (a <= 0) return;
    if (!state.equals(sent.get(key))) {
      Bitmap b = Bitmap.createBitmap(Math.round(w), Math.round(h), Bitmap.Config.ARGB_8888);
      p.paint(new Canvas(b));
      scene.image(key, b);
      sent.put(key, state);
    }
    frame.add(new Sprite(key, x - w * (scale - 1) / 2, y - h * (scale - 1) / 2, w * scale, h * scale, a, angle));
  }

  private void compose() {
    if (lost) { lost = false; sent.clear(); }
    frame.clear();
    float home = Math.max(0, 1 - mat * 1.8f), cartel = Math.max(0, (mat - .6f) / .4f);
    if (cartel > 0 && scene.current() != null) {
      Art a = scene.current();
      put("cartel", a.title + a.credit, 72, 950, 1300, 90, cartel * ease(artAt + CARTEL_MS), 1, 0, c -> {
        write(c, a.title, 12, 36, 30, semibold, Color.WHITE, Paint.Align.LEFT, true);
        write(c, a.credit, 12, 74, 25, medium, 0xffe9e8e4, Paint.Align.LEFT, true);
      });
      put("collection", collectionFlash, 72, 60, 700, 60, cartel * ease(flashUntil), 1, 0, c -> write(c, collectionFlash, 12, 40, 30, semibold, Color.WHITE, Paint.Align.LEFT, true));
    }
    if (home > 0 && !dream) {
      put("heure", minute, 84, 70, 900, 84, home, 1, 0, c -> {
        write(c, minute, 12, 61, 60, semibold, Color.WHITE, Paint.Align.LEFT, true);
        float w = text.measureText(minute);
        String d = day.format(new Date());
        write(c, Character.toUpperCase(d.charAt(0)) + d.substring(1), 12 + w + 22, 61, 30, medium, Color.WHITE, Paint.Align.LEFT, true);
      });
      boolean matte = prefs.style == Prefs.MATTE;
      put("outils", "" + matte + (matte && onTool() ? sel - n() : 0), 1560, 70, 264, 84, home, 1, 0, c -> { c.translate(-1560, -70); tools(c); });
      for (int i = 0; i < n(); i++) if (i != sel) card(i, home);
      float px = X0 + n() * PITCH - scroll;
      if (matte && sel == n()) ring("cadre+", px, PLUS_W, 1, home);
      if (px < 1960) put("+", prefs.style, px, CY - CH / 2, PLUS_W, CH, home, 1, 0, this::plus);
      if (sel < n()) card(sel, home);
      text.setTypeface(semibold); text.setTextSize(29);
      if (!label.equals(sent.get("nom"))) labelW = (float) Math.ceil(text.measureText(label)) + 24;
      float lx = Math.max(84, Math.min(1836 - labelW, bx - labelW / 2));
      put("nom", label, lx, onTool() ? 172 : 986, labelW, 48, home, 1, 0, c -> write(c, label, 12, 32, 29, semibold, Color.WHITE, Paint.Align.LEFT, true));
      put("message", toast, 96, 700, 1100, 68, home * ease(toastUntil), 1, 0, c -> {
        text.setTypeface(medium); text.setTextSize(28);
        fill.setColor(DARK);
        c.drawRoundRect(0, 0, 52 + text.measureText(toast), 68, 12, 12, fill);
        write(c, toast, 26, 44, 28, medium, Color.WHITE, Paint.Align.LEFT, false);
      });
      if (panelOpen > 0) {
        if (panel != null) panelState = panel + row + (ADD.equals(panel) ? server.url + prefs.photoCount() + server.received : "") + rows.stream().map(r -> r.title + r.on + r.value).collect(java.util.stream.Collectors.joining());
        put("panneau", panelState, 1920 - PANEL_W * panelOpen, 0, PANEL_W, 1080, home, 1, 0, c -> panel(c, 0));
      }
    }
    scene.sprites = frame.toArray(new Sprite[0]);
  }
  private String panelState = "";
  private Art seen;

  private void ring(String key, float x, float w, float scale, float a) {
    put(key, "cadre", x - 6, CY - CH / 2 - 6, w + 12, CH + 12, a, scale, 0, c -> { fill.setColor(Color.WHITE); c.drawRoundRect(1, 1, w + 11, CH + 11, 19, 19, fill); });
  }

  private void card(int i, float a) {
    String p = prefs.apps.get(i);
    boolean on = i == sel;
    float x = slide.getOrDefault(p, X0 + i * PITCH) - scroll, scale = on ? 1.06f : 1;
    if (x > 1960 || x + CW < -40) return;
    if (on && prefs.style == Prefs.MATTE) ring("cadre", x, CW, scale, a);
    put("carte:" + p, prefs.style, x, CY - CH / 2, CW, CH, a, scale, on && moving ? (float) Math.sin(SystemClock.uptimeMillis() / 160.0) * .018f : 0, c -> {
      Brand b = BRANDS.get(p);
      box.set(0, 0, CW, CH);
      if (prefs.style != Prefs.GLASS) { fill.setColor(prefs.style == Prefs.BRAND && b != null ? b.color : DARK); c.drawRoundRect(box, 14, 14, fill); }
      picture(c, p, b, box, 150, 74, 14);
    });
  }

  private static int alpha(int color, float a) { return Color.argb((int) (Color.alpha(color) * Math.max(0, Math.min(1, a))), Color.red(color), Color.green(color), Color.blue(color)); }

  private static boolean fading(long now, long until) { return now > until - 400 && now < until + 400; }

  private static float ease(long until) { return Math.max(0, Math.min(1, (until - SystemClock.uptimeMillis()) / 300f)); }

  private void write(Canvas c, String s, float x, float y, float size, Typeface face, int color, Paint.Align align, boolean shadow) {
    text.setTypeface(face); text.setTextSize(size); text.setColor(color); text.setTextAlign(align);
    if (shadow) text.setShadowLayer(10, 0, 1, 0x99000000); else text.clearShadowLayer();
    c.drawText(s, x, y, text);
    text.setTextAlign(Paint.Align.LEFT);
  }

  /** Logo détouré si on le connaît, sinon la bannière fournie par l'appli. */
  private void picture(Canvas c, String p, Brand b, RectF r, float maxW, float maxH, float radius) {
    if (b != null && b.logo == null) { globe(c, r.centerX(), r.centerY(), maxH * .42f); return; }
    Bitmap bmp = bitmap(p, b);
    if (bmp == null) return;
    if (b != null) {
      float k = Math.min(maxW / bmp.getWidth(), maxH / bmp.getHeight()), w = bmp.getWidth() * k / 2, h = bmp.getHeight() * k / 2;
      c.drawBitmap(bmp, null, new RectF(r.centerX() - w, r.centerY() - h, r.centerX() + w, r.centerY() + h), image);
    } else {
      c.save();
      clip.reset();
      clip.addRoundRect(r, radius, radius, Path.Direction.CW);
      c.clipPath(clip);
      c.drawBitmap(bmp, null, r, image);
      c.restore();
    }
  }

  private Bitmap bitmap(String p, Brand b) {
    if (pictures.containsKey(p)) return pictures.get(p);
    Bitmap out = null;
    try {
      if (b != null) try (InputStream in = getContext().getAssets().open("logos/" + b.logo + ".png")) { out = BitmapFactory.decodeStream(in); }
      else {
        PackageManager pm = getContext().getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        Drawable d = i == null ? null : pm.getActivityBanner(i);
        if (d == null) d = pm.getApplicationBanner(p);
        boolean icon = d == null;
        if (icon) d = pm.getApplicationIcon(p);
        out = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (icon) { c.drawColor(DARK); d.setBounds(110, 40, 210, 140); } else d.setBounds(0, 0, 320, 180);
        d.draw(c);
      }
    } catch (Exception e) { Log.w("Accueil", "pas d'image pour " + p, e); }
    pictures.put(p, out);
    return out;
  }

  private void globe(Canvas c, float x, float y, float r) {
    line.setColor(Color.WHITE); line.setStrokeWidth(r * .13f);
    c.drawCircle(x, y, r, line);
    c.drawOval(x - r * .45f, y - r, x + r * .45f, y + r, line);
    c.drawLine(x - r, y, x + r, y, line);
  }

  private void plus(Canvas c) {
    if (prefs.style != Prefs.GLASS) {
      fill.setColor(prefs.style == Prefs.MATTE ? DARK : 0x80101112);
      c.drawRoundRect(0, 0, PLUS_W, CH, 14, 14, fill);
    }
    float x = PLUS_W / 2, y = CH / 2;
    line.setColor(Color.WHITE); line.setStrokeWidth(3);
    c.drawLine(x - 11, y, x + 11, y, line);
    c.drawLine(x, y - 11, x, y + 11, line);
  }

  private void tools(Canvas c) {
    boolean matte = prefs.style == Prefs.MATTE;
    if (matte) { fill.setColor(DARK); c.drawRoundRect(1560, 70, 1824, 154, 16, 16, fill); }
    for (int i = 0; i < 3; i++) {
      float x = 1604 + i * 88, y = 112;
      boolean on = sel == n() + 1 + i;
      if (matte && on) { fill.setColor(WHITE); c.drawRoundRect(x - 44, 70, x + 44, 154, 16, 16, fill); }
      line.setColor(matte && on ? INK : Color.WHITE); line.setStrokeWidth(2.8f);
      if (i == 0) { c.drawRoundRect(x - 14, y - 12, x + 14, y + 12, 2, 2, line); c.drawRect(x - 8, y - 6, x + 8, y + 6, line); }
      if (i == 1) { c.drawRoundRect(x - 14, y - 13, x + 14, y + 6, 3, 3, line); c.drawLine(x - 6, y + 13, x + 6, y + 13, line); }
      if (i == 2) {
        c.drawLine(x - 13, y - 7, x + 2, y - 7, line); c.drawCircle(x + 6, y - 7, 4, line); c.drawLine(x + 11, y - 7, x + 13, y - 7, line);
        c.drawLine(x - 13, y + 7, x - 11, y + 7, line); c.drawCircle(x - 6, y + 7, 4, line); c.drawLine(x - 1, y + 7, x + 13, y + 7, line);
      }
    }
  }

  /** Le QR code, la marche à suivre et le nombre de photos reçues. */
  private void invite(Canvas c, float x) {
    float side = PANEL_W - 144, k = side / (Qr.SIZE + 6);
    fill.setColor(Color.WHITE);
    c.drawRoundRect(x, 150, x + side, 150 + side, 14, 14, fill);
    fill.setColor(INK);
    fill.setAntiAlias(false);
    for (int j = 0; j < Qr.SIZE; j++) for (int i = 0; i < Qr.SIZE; i++)
      if (code[j][i]) c.drawRect(Math.round(x + (i + 3) * k), Math.round(150 + (j + 3) * k), Math.round(x + (i + 4) * k), Math.round(150 + (j + 4) * k), fill);
    fill.setAntiAlias(true);
    String[] steps = {"Visez ce code avec l'appareil photo", "de l'iPhone, puis touchez le lien.", "Choisissez vos photos : elles arrivent ici."};
    for (int i = 0; i < 3; i++) write(c, steps[i], x, 150 + side + 58 + i * 38, 26, medium, i < 2 ? Color.WHITE : SOFT, Paint.Align.LEFT, false);
    int got = server == null ? 0 : server.received, n = prefs.photoCount();
    String s = got > 0 ? got + (got > 1 ? " photos reçues" : " photo reçue") : n > 0 ? n + (n > 1 ? " photos déjà sur la télé" : " photo déjà sur la télé") : "L'iPhone doit être sur le même Wi-Fi que la télé.";
    write(c, s, x, 150 + side + 190, got > 0 ? 34 : 23, got > 0 ? semibold : medium, got > 0 ? Color.WHITE : SOFT, Paint.Align.LEFT, false);
  }

  private void panel(Canvas c, float x) {
    String shownPanel = panel;
    fill.setColor(0xf5111214);
    c.drawRect(x, 0, x + PANEL_W, 1080, fill);
    write(c, shownPanel, x + 72, 106, 44, semibold, Color.WHITE, Paint.Align.LEFT, false);
    boolean apps = shownPanel.equals("Applications");
    if (apps) write(c, "OK pour ajouter ou retirer de l'accueil", x + 72, 148, 25, medium, SOFT, Paint.Align.LEFT, false);
    if (shownPanel.equals(ADD)) invite(c, x + 72);
    float top = apps ? 176 : shownPanel.equals(ADD) ? 930 : 140, bottom = 1030;
    float at = top + row * ROW_H, goal = Math.max(0, at + ROW_H - rowScroll > bottom ? at + ROW_H - bottom : at - rowScroll < top ? at - top : rowScroll);
    rowScroll = goal;
    c.save();
    c.clipRect(x, top, x + PANEL_W, bottom);
    for (int i = 0; i < rows.size(); i++) {
      Row r = rows.get(i);
      float y = top + i * ROW_H - rowScroll;
      if (y > bottom || y + ROW_H < top) continue;
      boolean s = i == row;
      if (s) { fill.setColor(WHITE); c.drawRoundRect(x + 48, y, x + PANEL_W - 48, y + ROW_H, 12, 12, fill); }
      float tx = x + 72;
      if (r.app != null) {
        Brand b = BRANDS.get(r.app);
        box.set(tx, y + 11, tx + 74, y + 53);
        fill.setColor(b != null ? b.color : DARK);
        c.drawRoundRect(box, 6, 6, fill);
        picture(c, r.app, b, box, 46, 24, 6);
        tx += 96;
      }
      write(c, r.title, tx, y + 42, 30, medium, s ? INK : Color.WHITE, Paint.Align.LEFT, false);
      if (!r.value.isEmpty()) write(c, r.value, x + PANEL_W - 72, y + 42, 27, medium, s ? INK : SOFT, Paint.Align.RIGHT, false);
      if (r.on) {
        line.setColor(s ? INK : Color.WHITE); line.setStrokeWidth(3);
        float k = x + PANEL_W - 96;
        c.drawLine(k - 11, y + 32, k - 4, y + 39, line);
        c.drawLine(k - 4, y + 39, k + 11, y + 23, line);
      }
    }
    c.restore();
  }
}
