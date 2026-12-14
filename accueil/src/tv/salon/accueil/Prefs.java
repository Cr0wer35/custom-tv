package tv.salon.accueil;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Choix gardés d'un démarrage à l'autre. */
final class Prefs {
  static final int BRAND = 0, GLASS = 1, MATTE = 2;
  static final String[] STYLES = {"Couleur de marque", "Verre", "Mat"};
  private static final String DEFAULT_APPS = "com.google.android.youtube.tv,com.netflix.ninja,com.canal.android.canal,com.amazon.amazonvideo.livingroom,deezer.android.app,com.tcl.browser";

  /** Chaînes en direct, ajoutées une seule fois : si on les retire ensuite, elles ne reviennent pas. */
  private static final String[] CHANNELS = {"fr.tf1.mytf1", "fr.francetv.pluzz", "fr.m6.m6replay", "tv.arte.plus7"};

  private final SharedPreferences sp;
  final List<String> apps;
  int style;
  boolean frame;
  /** Luminosité du tableau en veille, en pourcentage (choisie parmi LUMIERES). */
  int lumiere;
  static final int[] LUMIERES = {100, 80, 60, 40};
  String collection;
  private final Map<String, List<Art>> all;
  private final Context ctx;
  private List<Art> photos;

  Prefs(Context c) {
    ctx = c;
    sp = c.getSharedPreferences("accueil", Context.MODE_PRIVATE);
    apps = new ArrayList<>(Arrays.asList(TextUtils.split(sp.getString("apps", DEFAULT_APPS), ",")));
    if (!sp.getBoolean("chaines", false)) {
      int at = Math.min(3, apps.size());
      for (String p : CHANNELS) if (!apps.contains(p)) apps.add(at++, p);
      sp.edit().putBoolean("chaines", true).putString("apps", TextUtils.join(",", apps)).apply();
    }
    style = sp.getInt("style", GLASS);
    frame = sp.getBoolean("cadre", true);
    lumiere = sp.getInt("lumiere", 60);
    all = Art.collections(c);
    refresh();
  }

  /** Relit l'ambiance (la veille a pu la changer) et les photos présentes. */
  void refresh() {
    photos = Art.photos(ctx);
    collection = sp.getString("collection", "");
    if (!collections().contains(collection)) collection = all.keySet().iterator().next();
  }

  List<Art> arts() { return collection.equals(Art.PHOTOS) ? photos : all.get(collection); }

  int photoCount() { return photos.size(); }

  List<String> collections() {
    List<String> l = new ArrayList<>(all.keySet());
    if (!photos.isEmpty()) l.add(0, Art.PHOTOS);
    return l;
  }

  int lastArt() { return Math.min(sp.getInt("art:" + collection, 0), arts().size() - 1); }

  void saveArt(int i) { sp.edit().putInt("art:" + collection, i).apply(); }

  void save() {
    sp.edit().putString("apps", TextUtils.join(",", apps)).putInt("style", style).putBoolean("cadre", frame).putInt("lumiere", lumiere).putString("collection", collection).apply();
  }
}
