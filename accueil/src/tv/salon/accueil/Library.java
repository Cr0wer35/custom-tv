package tv.salon.accueil;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;

/** Va chercher les œuvres : d'abord dans l'appli, puis sur le disque de la télé, sinon chez Wikimedia. */
final class Library {
  private static final int KEEP = 600;
  private final Context ctx;
  private final File dir;

  Library(Context c) { ctx = c; dir = new File(c.getFilesDir(), "oeuvres"); dir.mkdirs();
    File[] stale = dir.listFiles((d, n) -> n.startsWith("encours"));   // téléchargements interrompus
    if (stale != null) for (File f : stale) f.delete();
  }

  private static String key(Art a) { return Integer.toHexString(a.file.hashCode()) + "-" + a.file.length(); }

  /** Image prête à peindre, ou null si elle est introuvable (hors ligne, fichier supprimé). */
  Bitmap load(Art a) { return load(a, true); }

  /** @param online faux pour se contenter de ce qui est déjà sur la télé */
  Bitmap load(Art a, boolean online) {
    File photo = a.local(ctx);
    if (photo != null) return BitmapFactory.decodeFile(photo.getPath());
    try (InputStream in = ctx.getAssets().open("oeuvres/" + key(a) + ".jpg")) { return BitmapFactory.decodeStream(in); }
    catch (IOException notBundled) { /* on continue avec le disque */ }
    File f = online ? fetch(a) : new File(dir, key(a));
    if (f == null || !f.exists()) return null;
    Bitmap b = BitmapFactory.decodeFile(f.getPath());
    if (b == null) f.delete();
    return b;
  }

  /** Télécharge si besoin. Passe par un fichier temporaire pour ne jamais garder une image tronquée. */
  File fetch(Art a) {
    File photo = a.local(ctx);
    if (photo != null) return photo;
    File f = new File(dir, key(a));
    if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return f; }
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL("https://commons.wikimedia.org/wiki/Special:FilePath/" + Uri.encode(a.file) + "?width=1920").openConnection();
      c.setConnectTimeout(8000);
      c.setReadTimeout(20000);
      c.setRequestProperty("User-Agent", "tv-art-frame/1.0");
      if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
      File tmp = File.createTempFile("encours", null, dir);
      try (InputStream in = c.getInputStream()) { Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING); }
      if (c.getContentLengthLong() > 0 && tmp.length() != c.getContentLengthLong()) { tmp.delete(); throw new IOException("téléchargement tronqué"); }
      if (!tmp.renameTo(f)) throw new IOException("renommage impossible");
      trim();
      return f;
    } catch (IOException e) { Log.w("Accueil", "œuvre indisponible : " + a.file + " (" + e.getMessage() + ")"); return null; }
    finally { if (c != null) c.disconnect(); }
  }

  private void trim() {
    File[] all = dir.listFiles();
    if (all == null || all.length <= KEEP) return;
    Arrays.sort(all, Comparator.comparingLong(File::lastModified));
    for (int i = 0; i < all.length - KEEP; i++) all[i].delete();
  }
}
