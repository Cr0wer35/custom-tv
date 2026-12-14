package tv.salon.accueil;

/** Une image à poser sur la scène, en coordonnées 1920 x 1080. */
final class Sprite {
  final String key; final float x, y, w, h, alpha, angle;
  Sprite(String key, float x, float y, float w, float h, float alpha, float angle) {
    this.key = key; this.x = x; this.y = y; this.w = w; this.h = h; this.alpha = alpha; this.angle = angle;
  }
}
