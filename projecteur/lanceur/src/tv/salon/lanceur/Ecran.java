package tv.salon.lanceur;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tout l'accueil dans une seule vue, dessinée sur une toile de 1920×1080 mise à l'échelle de l'écran
 * (rien ne dépasse, quelle que soit la définition). Mêmes cartes, police et gestes que l'accueil de la télé :
 * OK ouvre, appui long sur OK pour déplacer, « + » pour ajouter ou retirer des applis, Réglages en haut à droite.
 */
final class Ecran extends View {
    private static final float W = 1920, H = 1080;
    private static final float CW = 252, CH = 142, PITCH = 276, X0 = 96, CY = 884, PLUS_W = 72;
    private static final float PANEL_W = 640, ROW_H = 64;
    private static final int WHITE = 0xfff4f4f2, INK = 0xff131415, SOFT = 0xffb5b6b4, CARTE = 0xd917181a;
    private static final String CANAL = "com.canal.android.canal", WEB = "com.phlox.tvwebbrowser";
    private static final String[] DEFAUT = {"com.netflix.ninja", "com.google.android.youtube.tv", CANAL, WEB};

    /** Logo détouré connu (assets/logos), sinon on prend la bannière fournie par l'appli. */
    private static final Map<String, String> LOGOS = new HashMap<>();
    private static final Map<String, String> NOMS = new HashMap<>();
    static {
        marque("com.google.android.youtube.tv", "youtube", "YouTube");
        marque("com.netflix.ninja", "netflix", "Netflix");
        marque(CANAL, null, "Canal+");
        marque(WEB, null, "Navigateur");
        marque("com.amazon.amazonvideo.livingroom", "prime", "Prime Video");
        marque("deezer.android.app", "deezer", "Deezer");
        marque("com.disney.disneyplus", "disney", "Disney+");
        marque("fr.tf1.mytf1", "tf1", "TF1+");
        marque("fr.m6.m6replay", "m6", "M6+");
        marque("tv.arte.plus7", "arte", "Arte");
        marque("fr.francetv.pluzz", "francetv", "France.tv");
        marque("tv.molotov.app", "molotov", "Molotov");
        marque("com.spotify.tv.android", "spotify", "Spotify");
        marque("tv.twitch.android.app", "twitch", "Twitch");
    }
    private static void marque(String p, String logo, String nom) { if (logo != null) LOGOS.put(p, logo); NOMS.put(p, nom); }

    private final Activity act;
    private final PackageManager pm;
    private final SharedPreferences sp;
    private final List<String> apps = new ArrayList<>();
    private final List<String> liste = new ArrayList<>();
    private int sel, selRangee, ligne;      // sel : 0..n-1 cartes, n = « + », n+1 = Réglages
    private boolean moving, armed, panneau;
    private float scroll, defil;
    private String toast;
    private long toastJusqua;

    private final Bitmap fond;
    private final Map<String, Bitmap> images = new HashMap<>();
    private final Map<String, String> noms = new HashMap<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
            voile = new Paint();
    private final Typeface medium, semibold;
    private final RectF r = new RectF();
    private final Path clip = new Path();
    private final SimpleDateFormat heure = new SimpleDateFormat("HH:mm", Locale.FRANCE),
            jour = new SimpleDateFormat("EEEE d MMMM", Locale.FRANCE);
    private float k = 1, ox, oy;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tic = new Runnable() {
        public void run() {
            invalidate();
            h.postDelayed(this, 60_050 - System.currentTimeMillis() % 60_000);
        }
    };

    Ecran(Activity a) {
        super(a);
        act = a;
        pm = a.getPackageManager();
        sp = a.getSharedPreferences("accueil", 0);
        setFocusable(true);
        setFocusableInTouchMode(true);
        medium = police(500);
        semibold = police(600);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        fond = chargerFond();
        charger();
    }

    // ---------- données ----------
    private int n() { return apps.size(); }

    private void charger() {
        String s = sp.getString("apps", null);
        apps.clear();
        if (s == null) apps.addAll(Arrays.asList(DEFAUT));
        else if (!s.isEmpty()) apps.addAll(Arrays.asList(s.split(",")));
        apps.removeIf(p -> !installe(p));
        sel = Math.min(sel, n() + 1);
    }

    private void sauver() { sp.edit().putString("apps", TextUtils.join(",", apps)).apply(); }

    private boolean installe(String p) {
        try { return pm.getApplicationInfo(p, 0).enabled; } catch (Exception e) { return false; }
    }

    private String nom(String p) {
        if (NOMS.containsKey(p)) return NOMS.get(p);
        String v = noms.get(p);
        if (v == null) {
            try { v = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); } catch (Exception e) { v = p; }
            noms.put(p, v);
        }
        return v;
    }

    // ---------- cycle de vie ----------
    void reprendre() {
        charger();
        h.removeCallbacks(tic);
        h.post(tic);
        requestFocus();
        invalidate();
    }

    void pause() { h.removeCallbacks(tic); }

    void retourAccueil() {
        panneau = false;
        armed = false;
        if (moving) { moving = false; sauver(); }
        invalidate();
    }

    // ---------- télécommande ----------
    boolean touche(KeyEvent e) {
        int kc = e.getKeyCode(), a = e.getAction();
        if (kc == KeyEvent.KEYCODE_SETTINGS) {       // bouton Réglages de la télécommande (l'accueil Google ne le gère plus)
            if (a == KeyEvent.ACTION_UP) demarrer(new Intent(Settings.ACTION_SETTINGS));
            return true;
        }
        boolean ok = kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER || kc == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean l = kc == KeyEvent.KEYCODE_DPAD_LEFT, rt = kc == KeyEvent.KEYCODE_DPAD_RIGHT,
                u = kc == KeyEvent.KEYCODE_DPAD_UP, d = kc == KeyEvent.KEYCODE_DPAD_DOWN, back = kc == KeyEvent.KEYCODE_BACK;
        if (!(ok || l || rt || u || d || back)) return false;

        if (ok) {
            if (a == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) armed = true;
                else if (armed && !panneau && !moving && sel < n()) { armed = false; moving = true; invalidate(); }
            } else if (a == KeyEvent.ACTION_UP && armed) {
                armed = false;
                valider();
            }
            return true;
        }
        if (a != KeyEvent.ACTION_DOWN) return true;

        if (panneau) {
            if (u) ligne = Math.max(0, ligne - 1);
            if (d) ligne = Math.min(liste.size() - 1, ligne + 1);
            if (back || l) panneau = false;
        } else if (moving) {
            if (l && sel > 0) { Collections.swap(apps, sel, sel - 1); sel--; }
            if (rt && sel < n() - 1) { Collections.swap(apps, sel, sel + 1); sel++; }
            if (back || d || u) { moving = false; sauver(); }
        } else if (sel > n()) {                       // sur Réglages
            if (d || back) sel = Math.min(selRangee, n());
        } else {
            if (l) sel = Math.max(0, sel - 1);
            if (rt) sel = Math.min(n(), sel + 1);
            if (u) { selRangee = sel; sel = n() + 1; }
        }
        invalidate();
        return true;
    }

    private void valider() {
        if (panneau) {
            if (liste.isEmpty()) return;
            String p = liste.get(ligne);
            if (apps.contains(p)) apps.remove(p); else apps.add(p);
            sauver();
            sel = Math.min(sel, n());
        } else if (moving) {
            moving = false;
            sauver();
        } else if (sel < n()) {
            lancer(apps.get(sel));
        } else if (sel == n()) {
            ouvrirPanneau();
        } else {
            demarrer(new Intent(Settings.ACTION_SETTINGS));
        }
        invalidate();
    }

    private void ouvrirPanneau() {
        Set<String> vus = new LinkedHashSet<>();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String p = ri.activityInfo.packageName;
            if (!p.equals(getContext().getPackageName())) vus.add(p);
        }
        liste.clear();
        liste.addAll(vus);
        liste.sort((x, y) -> nom(x).compareToIgnoreCase(nom(y)));
        ligne = 0;
        defil = 0;
        panneau = true;
    }

    private void lancer(String p) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        if (i == null) { message("Appli introuvable"); return; }
        demarrer(i);
    }

    private void demarrer(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { act.startActivity(i); } catch (Exception e) { message("Ouverture impossible"); }
    }

    private void message(String s) {
        toast = s;
        toastJusqua = SystemClock.uptimeMillis() + 2500;
        invalidate();
        postDelayed(this::invalidate, 2600);
    }

    // ---------- dessin ----------
    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        k = Math.min(w / W, hh / H);
        ox = (w - W * k) / 2;
        oy = (hh - H * k) / 2;
        voile.setShader(new LinearGradient(0, 0, 0, hh,
                new int[]{0x99000000, 0x00000000, 0x00000000, 0xc0000000}, new float[]{0f, .28f, .52f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        c.drawColor(Color.BLACK);
        if (fond != null) {
            float s = Math.max(w / (float) fond.getWidth(), hh / (float) fond.getHeight());
            float fw = fond.getWidth() * s, fh = fond.getHeight() * s;
            r.set((w - fw) / 2, (hh - fh) / 2, (w + fw) / 2, (hh + fh) / 2);
            c.drawBitmap(fond, null, r, image);
        }
        c.drawRect(0, 0, w, hh, voile);

        c.save();
        c.translate(ox, oy);
        c.scale(k, k);
        horloge(c);
        outils(c);
        rangee(c);
        if (toast != null && SystemClock.uptimeMillis() < toastJusqua) bulle(c);
        if (panneau) panneau(c);
        c.restore();
        if (moving) postInvalidateOnAnimation();
    }

    private void horloge(Canvas c) {
        Date now = new Date();
        String m = heure.format(now);
        ecrire(c, m, 96, 131, 60, semibold, Color.WHITE, true);
        float mw = text.measureText(m);
        String j = jour.format(now);
        j = Character.toUpperCase(j.charAt(0)) + j.substring(1);
        ecrire(c, j, 96 + mw + 22, 131, 30, medium, Color.WHITE, true);
    }

    private void outils(Canvas c) {
        boolean on = sel == n() + 1;
        float x = 1780, y = 112;
        if (on) { fill.setColor(WHITE); c.drawRoundRect(x - 44, 70, x + 44, 154, 16, 16, fill); }
        line.setColor(on ? INK : Color.WHITE);
        line.setStrokeWidth(2.8f);
        c.drawLine(x - 13, y - 7, x + 2, y - 7, line); c.drawCircle(x + 6, y - 7, 4, line); c.drawLine(x + 11, y - 7, x + 13, y - 7, line);
        c.drawLine(x - 13, y + 7, x - 11, y + 7, line); c.drawCircle(x - 6, y + 7, 4, line); c.drawLine(x - 1, y + 7, x + 13, y + 7, line);
        if (on) ecrireCentre(c, "Réglages", x, 200, 29, semibold, Color.WHITE);
    }

    private void rangee(Canvas c) {
        int n = n();
        int idx = sel <= n ? sel : Math.min(selRangee, n);
        float fx = X0 + idx * PITCH, droite = W - 96 - (idx == n ? PLUS_W : CW);
        scroll = Math.max(0, fx - droite);

        for (int i = 0; i < n; i++) if (i != sel) carte(c, i, false);
        float px = X0 + n * PITCH - scroll;
        if (sel == n) { fill.setColor(Color.WHITE); c.drawRoundRect(px - 6, CY - CH / 2 - 6, px + PLUS_W + 6, CY + CH / 2 + 6, 19, 19, fill); }
        fill.setColor(CARTE);
        c.drawRoundRect(px, CY - CH / 2, px + PLUS_W, CY + CH / 2, 14, 14, fill);
        line.setColor(Color.WHITE);
        line.setStrokeWidth(3);
        c.drawLine(px + PLUS_W / 2 - 11, CY, px + PLUS_W / 2 + 11, CY, line);
        c.drawLine(px + PLUS_W / 2, CY - 11, px + PLUS_W / 2, CY + 11, line);
        if (sel < n) carte(c, sel, true);

        if (panneau || sel > n) return;
        String lab = sel < n ? nom(apps.get(sel)) : "Ajouter une appli";
        float bx = (sel < n ? X0 + sel * PITCH + CW / 2 : px + PLUS_W / 2 + scroll) - scroll;
        text.setTypeface(semibold);
        text.setTextSize(29);
        float lw = text.measureText(lab);
        ecrire(c, lab, Math.max(96, Math.min(W - 96 - lw, bx - lw / 2)), 1012, 29, semibold, Color.WHITE, true);
        if (moving) ecrire(c, "◀ ▶ pour déplacer   ·   OK pour poser", 96, 790, 26, medium, Color.WHITE, true);
    }

    private void carte(Canvas c, int i, boolean on) {
        String p = apps.get(i);
        float x = X0 + i * PITCH - scroll;
        if (x > W + 40 || x + CW < -40) return;
        c.save();
        c.translate(x + CW / 2, CY);
        if (on) {
            c.scale(1.06f, 1.06f);
            if (moving) c.rotate((float) Math.sin(SystemClock.uptimeMillis() / 160.0) * 1.1f);
        }
        r.set(-CW / 2, -CH / 2, CW / 2, CH / 2);
        if (on) { fill.setColor(Color.WHITE); c.drawRoundRect(r.left - 6, r.top - 6, r.right + 6, r.bottom + 6, 19, 19, fill); }
        fill.setColor(CARTE);
        c.drawRoundRect(r, 14, 14, fill);
        logo(c, p);
        c.restore();
    }

    /** Dessine le logo au centre de la carte (repère centré sur la carte). */
    private void logo(Canvas c, String p) {
        if (WEB.equals(p)) { globe(c, 0, 0, 31); return; }
        if (CANAL.equals(p)) { ecrireCentre(c, "CANAL+", 0, 16, 46, semibold, Color.WHITE); return; }
        Bitmap b = bitmap(p);
        if (b == null) { ecrireCentre(c, nom(p), 0, 10, 28, semibold, Color.WHITE); return; }
        if (LOGOS.containsKey(p)) {
            float s = Math.min(150f / b.getWidth(), 74f / b.getHeight()), w = b.getWidth() * s / 2, hh = b.getHeight() * s / 2;
            r.set(-w, -hh, w, hh);
            c.drawBitmap(b, null, r, image);
        } else {
            r.set(-CW / 2, -CH / 2, CW / 2, CH / 2);
            c.save();
            clip.reset();
            clip.addRoundRect(r, 14, 14, Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(b, null, r, image);
            c.restore();
        }
    }

    private Bitmap bitmap(String p) {
        if (images.containsKey(p)) return images.get(p);
        Bitmap out = null;
        try {
            String l = LOGOS.get(p);
            if (l != null) {
                try (InputStream in = getContext().getAssets().open("logos/" + l + ".png")) { out = BitmapFactory.decodeStream(in); }
            } else {
                Intent i = pm.getLeanbackLaunchIntentForPackage(p);
                Drawable d = i == null ? null : pm.getActivityBanner(i);
                if (d == null) d = pm.getApplicationBanner(p);
                boolean icone = d == null;
                if (icone) d = pm.getApplicationIcon(p);
                out = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
                Canvas cc = new Canvas(out);
                if (icone) { cc.drawColor(0xff17181a); d.setBounds(110, 40, 210, 140); } else d.setBounds(0, 0, 320, 180);
                d.draw(cc);
            }
        } catch (Exception e) { out = null; }
        images.put(p, out);
        return out;
    }

    private void globe(Canvas c, float x, float y, float rr) {
        line.setColor(Color.WHITE);
        line.setStrokeWidth(rr * .13f);
        c.drawCircle(x, y, rr, line);
        c.drawOval(x - rr * .45f, y - rr, x + rr * .45f, y + rr, line);
        c.drawLine(x - rr, y, x + rr, y, line);
    }

    private void bulle(Canvas c) {
        text.setTypeface(medium);
        text.setTextSize(28);
        fill.setColor(0xff17181a);
        c.drawRoundRect(96, 700, 96 + 52 + text.measureText(toast), 768, 12, 12, fill);
        ecrire(c, toast, 122, 744, 28, medium, Color.WHITE, false);
    }

    private void panneau(Canvas c) {
        float x = W - PANEL_W;
        fill.setColor(0xf5111214);
        c.drawRect(x, 0, W, H, fill);
        ecrire(c, "Applications", x + 72, 106, 44, semibold, Color.WHITE, false);
        ecrire(c, "OK pour ajouter ou retirer de l'accueil", x + 72, 148, 25, medium, SOFT, false);
        float top = 176, bottom = 1030, at = top + ligne * ROW_H;
        if (at + ROW_H - defil > bottom) defil = at + ROW_H - bottom;
        if (at - defil < top) defil = at - top;
        c.save();
        c.clipRect(x, top, W, bottom);
        for (int i = 0; i < liste.size(); i++) {
            float y = top + i * ROW_H - defil;
            if (y + ROW_H < top || y > bottom) continue;
            boolean on = i == ligne, dedans = apps.contains(liste.get(i));
            if (on) { fill.setColor(WHITE); c.drawRoundRect(x + 48, y + 4, W - 48, y + ROW_H - 4, 12, 12, fill); }
            ecrire(c, nom(liste.get(i)), x + 72, y + 42, 28, medium, on ? INK : Color.WHITE, false);
            coche(c, W - 92, y + ROW_H / 2, dedans, on);
        }
        c.restore();
    }

    private void coche(Canvas c, float x, float y, boolean dedans, boolean on) {
        int fg = on ? INK : Color.WHITE;
        if (dedans) {
            fill.setColor(fg);
            c.drawCircle(x, y, 13, fill);
            line.setColor(on ? WHITE : INK);
            line.setStrokeWidth(3);
            c.drawLine(x - 6, y, x - 2, y + 5, line);
            c.drawLine(x - 2, y + 5, x + 6, y - 5, line);
        } else {
            line.setColor(fg);
            line.setStrokeWidth(2.5f);
            c.drawCircle(x, y, 12, line);
        }
    }

    private void ecrire(Canvas c, String s, float x, float y, float size, Typeface face, int color, boolean ombre) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(Paint.Align.LEFT);
        if (ombre) text.setShadowLayer(10, 0, 1, 0x99000000); else text.clearShadowLayer();
        c.drawText(s, x, y, text);
    }

    private void ecrireCentre(Canvas c, String s, float cx, float y, float size, Typeface face, int color) {
        text.setTypeface(face);
        text.setTextSize(size);
        ecrire(c, s, cx - text.measureText(s) / 2, y, size, face, color, false);
    }

    // ---------- images ----------
    private Typeface police(int poids) {
        try {
            return new Typeface.Builder(getContext().getAssets(), "police.ttf").setFontVariationSettings("'wght' " + poids).build();
        } catch (Exception e) { return Typeface.DEFAULT; }
    }

    private Bitmap chargerFond() {
        try (InputStream is = getContext().getAssets().open("fond.jpg")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(is, null, o);
        } catch (Exception e) { return null; }
    }
}
