package tv.salon.accueil;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reçoit les photos d'un téléphone du même Wi-Fi. Ne tourne que pendant que le QR code est affiché,
 * et n'écoute que l'adresse secrète qu'il contient (tirée au hasard à chaque fois).
 */
final class PhotoServer {
  private static final int MAX_BODY = 12 << 20, MAX_PHOTOS = 500;
  final String url;
  volatile int received;
  volatile long lastUse = System.nanoTime();
  private final String secret;
  private final File dir;
  private final byte[] page;
  private final Runnable changed;
  private final ServerSocket socket;
  private final ExecutorService pool = Executors.newFixedThreadPool(6);

  /** @param changed appelé après chaque ajout ou suppression, hors du fil d'affichage */
  PhotoServer(File dir, byte[] page, Runnable changed) throws IOException {
    this.dir = dir; this.page = page; this.changed = changed;
    InetAddress ip = address();
    if (ip == null) throw new IOException("pas de réseau local");
    String letters = "abcdefghjkmnpqrstuvwxyz23456789";
    StringBuilder s = new StringBuilder();
    SecureRandom r = new SecureRandom();
    for (int i = 0; i < 10; i++) s.append(letters.charAt(r.nextInt(letters.length())));
    secret = s.toString();
    socket = new ServerSocket(0, 16, ip);
    url = "http://" + ip.getHostAddress() + ":" + socket.getLocalPort() + "/" + secret;
    new Thread(this::listen, "photos").start();
  }

  /** Le Wi-Fi ou le câble d'abord : la télé ouvre parfois un second réseau à elle (partage d'écran). */
  private static InetAddress address() throws IOException {
    InetAddress other = null;
    for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
      if (!n.isUp() || n.isLoopback()) continue;
      for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
        if (n.getName().matches("(wlan|eth)0")) return a;
        if (other == null) other = a;
      }
    }
    return other;
  }

  /** Photos déjà reçues, de la plus récente à la plus ancienne. */
  static String[] list(File dir) {
    String[] l = dir.list((d, n) -> n.matches("\\d+\\.jpg"));
    if (l == null) return new String[0];
    Arrays.sort(l, Collections.reverseOrder());
    return l;
  }

  void stop() { try { socket.close(); } catch (IOException ignored) { } pool.shutdownNow(); }

  private void listen() {
    while (!socket.isClosed()) {
      try { Socket s = socket.accept(); pool.execute(() -> serve(s)); }
      catch (IOException | java.util.concurrent.RejectedExecutionException closed) { /* arrêt demandé */ }
    }
  }

  private void serve(Socket s) {
    try (Socket c = s; InputStream in = new BufferedInputStream(c.getInputStream()); OutputStream out = c.getOutputStream()) {
      c.setSoTimeout(20000);
      String[] first = line(in).split(" ");
      int length = 0;
      for (String h = line(in); !h.isEmpty(); h = line(in))
        if (h.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(h.substring(15).trim());
      if (first.length < 2 || !(first[1] + "/").startsWith("/" + secret + "/")) { reply(out, "404 Not Found", "text/plain", "Scannez le code affiché sur la télé.".getBytes(StandardCharsets.UTF_8)); return; }
      lastUse = System.nanoTime();
      route(first[0], first[1].substring(secret.length() + 1), length, in, out);
    } catch (IOException | NumberFormatException gone) { /* le téléphone a coupé : il peut recommencer */ }
  }

  private void route(String verb, String path, int length, InputStream in, OutputStream out) throws IOException {
    boolean named = path.matches("/p/\\d+\\.jpg");
    if (verb.equals("GET") && (path.isEmpty() || path.equals("/"))) reply(out, "200 OK", "text/html; charset=utf-8", page);
    else if (verb.equals("GET") && path.equals("/liste")) reply(out, "200 OK", "text/plain", String.join("\n", list(dir)).getBytes(StandardCharsets.UTF_8));
    else if (verb.equals("GET") && named) {
      File f = new File(dir, path.substring(3));
      if (f.exists()) reply(out, "200 OK", "image/jpeg", Files.readAllBytes(f.toPath())); else reply(out, "404 Not Found", "text/plain", new byte[0]);
    } else if (verb.equals("DELETE") && named) {
      new File(dir, path.substring(3)).delete();
      changed.run();
      reply(out, "200 OK", "text/plain", new byte[0]);
    } else if (verb.equals("POST") && path.equals("/photo")) {
      if (length <= 0 || length > MAX_BODY || list(dir).length >= MAX_PHOTOS) { reply(out, "413 Payload Too Large", "text/plain", new byte[0]); return; }
      byte[] b = in.readNBytes(length);
      if (b.length != length || (b[0] & 255) != 0xff || (b[1] & 255) != 0xd8) { reply(out, "400 Bad Request", "text/plain", new byte[0]); return; }
      save(b);
      changed.run();
      reply(out, "200 OK", "text/plain", new byte[0]);
    } else reply(out, "404 Not Found", "text/plain", new byte[0]);
  }

  /** Écrit à côté puis renomme, pour ne jamais laisser une photo tronquée. */
  private synchronized void save(byte[] b) throws IOException {
    long id = System.currentTimeMillis();
    while (new File(dir, id + ".jpg").exists()) id++;
    File tmp = new File(dir, id + ".tmp");
    Files.write(tmp.toPath(), b);
    if (!tmp.renameTo(new File(dir, id + ".jpg"))) throw new IOException("renommage impossible");
    received++;
  }

  private static String line(InputStream in) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    for (int c = in.read(); c != '\n'; c = in.read()) {
      if (c < 0 || b.size() > 8192) throw new IOException("requête illisible");
      if (c != '\r') b.write(c);
    }
    return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
  }

  private static void reply(OutputStream out, String status, String type, byte[] body) throws IOException {
    out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
        + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
    out.write(body);
    out.flush();
  }
}
