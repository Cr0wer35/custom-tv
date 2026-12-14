package tv.salon.accueil;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Une œuvre du catalogue : son fichier sur Wikimedia Commons et le texte de son cartel. */
final class Art {
  static final String MIX = "Un peu de tout", PHOTOS = "Nos photos";
  private static final String LOCAL = "photo:";
  private static Map<String, List<Art>> collections;

  final String file, title, credit;

  private Art(String file, String title, String credit) { this.file = file; this.title = title; this.credit = credit; }

  /** Photos envoyées depuis un téléphone, sans cartel. */
  static List<Art> photos(Context c) {
    List<Art> l = new ArrayList<>();
    for (String n : PhotoServer.list(photoDir(c))) l.add(new Art(LOCAL + n, "", ""));
    return l;
  }

  static File photoDir(Context c) { File d = new File(c.getFilesDir(), "photos"); d.mkdirs(); return d; }

  /** Fichier de la photo, ou null pour une œuvre du catalogue. */
  File local(Context c) { return file.startsWith(LOCAL) ? new File(photoDir(c), file.substring(LOCAL.length())) : null; }

  /** Collections dans l'ordre du menu ; la première est celle par défaut. */
  static synchronized Map<String, List<Art>> collections(Context c) {
    if (collections != null) return collections;
    Map<String, List<Art>> all = new LinkedHashMap<>();
    try (InputStream in = c.getAssets().open("catalogue.json")) {
      JSONObject json = new JSONObject(new String(in.readAllBytes()));
      for (java.util.Iterator<String> k = json.keys(); k.hasNext(); ) {
        String name = k.next();
        JSONArray a = json.getJSONArray(name);
        List<Art> l = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); l.add(new Art(o.getString("f"), o.getString("t"), o.getString("a"))); }
        if (!l.isEmpty()) all.put(name, l);
      }
    } catch (Exception e) { throw new IllegalStateException("catalogue illisible", e); }
    List<Art> mix = new ArrayList<>();
    int longest = all.values().stream().mapToInt(List::size).max().orElse(0);
    for (int i = 0; i < longest; i++) for (List<Art> l : all.values()) if (i < l.size()) mix.add(l.get(i));
    all.put(MIX, mix);
    Log.i("Accueil", mix.size() + " œuvres au catalogue");
    return collections = all;
  }
}
