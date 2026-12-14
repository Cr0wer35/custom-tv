package tv.salon.accueil;

import java.nio.charset.StandardCharsets;

/** QR code d'un texte court (42 octets au plus) : version 3, correction M, masque 0. */
final class Qr {
  static final int SIZE = 29;
  private static final int DATA = 44, ECC = 26, FORMAT = 0x5412;   // format M + masque 0, déjà codé

  private final boolean[][] dark = new boolean[SIZE][SIZE], fixed = new boolean[SIZE][SIZE];

  static boolean[][] of(String s) { return new Qr(codewords(s.getBytes(StandardCharsets.UTF_8))).dark; }

  private static byte[] codewords(byte[] s) {
    if (s.length > DATA - 2) throw new IllegalArgumentException("texte trop long pour ce QR code : " + s.length);
    byte[] out = new byte[DATA + ECC];
    // Mode octet (4 bits), longueur (8 bits), texte, fin (4 bits) : tout est décalé d'un demi-octet.
    int[] nib = new int[DATA * 2];
    int n = 0;
    nib[n++] = 4; nib[n++] = s.length >> 4; nib[n++] = s.length & 15;
    for (byte b : s) { nib[n++] = b >> 4 & 15; nib[n++] = b & 15; }
    n++;
    for (int pad = 0xec; n < nib.length; pad ^= 0xec ^ 0x11) { nib[n++] = pad >> 4; nib[n++] = pad & 15; }
    for (int i = 0; i < DATA; i++) out[i] = (byte) (nib[2 * i] << 4 | nib[2 * i + 1]);
    // Reed-Solomon
    int[] gen = new int[ECC];
    gen[ECC - 1] = 1;
    for (int i = 0, root = 1; i < ECC; i++, root = mul(root, 2))
      for (int j = 0; j < ECC; j++) gen[j] = mul(gen[j], root) ^ (j + 1 < ECC ? gen[j + 1] : 0);
    int[] rest = new int[ECC];
    for (int i = 0; i < DATA; i++) {
      int f = (out[i] & 255) ^ rest[0];
      System.arraycopy(rest, 1, rest, 0, ECC - 1);
      rest[ECC - 1] = 0;
      for (int j = 0; j < ECC; j++) rest[j] ^= mul(gen[j], f);
    }
    for (int i = 0; i < ECC; i++) out[DATA + i] = (byte) rest[i];
    return out;
  }

  private static int mul(int a, int b) {
    int z = 0;
    for (int i = 7; i >= 0; i--) { z = z << 1 ^ (z >>> 7) * 0x11d; z ^= (b >>> i & 1) * a; }
    return z;
  }

  private Qr(byte[] words) {
    for (int i = 0; i < SIZE; i++) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0); }
    finder(3, 3); finder(SIZE - 4, 3); finder(3, SIZE - 4);
    for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) set(22 + x, 22 + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
    for (int i = 0; i < 15; i++) {
      boolean b = (FORMAT >> i & 1) != 0;
      if (i < 6) set(8, i, b); else if (i < 8) set(8, i + 1, b); else if (i == 8) set(7, 8, b); else set(14 - i, 8, b);
      if (i < 8) set(SIZE - 1 - i, 8, b); else set(8, SIZE - 15 + i, b);
    }
    set(8, SIZE - 8, true);
    int i = 0;
    for (int right = SIZE - 1; right >= 1; right -= 2) {
      if (right == 6) right = 5;
      for (int v = 0; v < SIZE; v++) for (int j = 0; j < 2; j++) {
        int x = right - j, y = (right + 1 & 2) == 0 ? SIZE - 1 - v : v;
        if (fixed[y][x]) continue;
        boolean b = i < words.length * 8 && (words[i >> 3] >> 7 - (i & 7) & 1) != 0;
        i++;
        dark[y][x] = b ^ (x + y) % 2 == 0;
      }
    }
  }

  private void set(int x, int y, boolean on) { dark[y][x] = on; fixed[y][x] = true; }

  private void finder(int cx, int cy) {
    for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) {
      int d = Math.max(Math.abs(x), Math.abs(y)), px = cx + x, py = cy + y;
      if (px >= 0 && px < SIZE && py >= 0 && py < SIZE) set(px, py, d != 2 && d != 4);
    }
  }
}
