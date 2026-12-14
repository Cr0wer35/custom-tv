#version 300 es
precision mediump float;
// Une plaque de verre : réfraction du tableau au bord, reflets, ombre portée. Alpha prémultiplié.
uniform sampler2D A, P, AF, PF;   // image nette et image floutée, courante et précédente
uniform highp vec4 ca, cp;
uniform highp vec4 b;             // centre et demi-taille
uniform highp float br;
uniform float k, g, lens;
in highp vec2 p;
out vec4 o;
const vec2 L = vec2(-.55, -.83);
const vec3 Y = vec3(.3, .6, .1);
highp float rr(highp vec2 c) { highp vec2 q = abs(c) - b.zw + br; return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - br; }
vec3 look(highp vec2 s) {
  highp vec2 u = s / vec2(1920., 1080.) - .5;
  // Niveau de détail imposé : calculé par la puce, il sauterait à la limite des zones et laisserait des pointillés.
  vec3 c = lens > .5 ? textureLod(A, ca.xy + u * ca.zw, 0.).rgb : textureLod(AF, ca.xy + u * ca.zw, 0.).rgb;
  if (k < 1.) c = mix(lens > .5 ? textureLod(P, cp.xy + u * cp.zw, 0.).rgb : textureLod(PF, cp.xy + u * cp.zw, 0.).rgb, c, k);
  return c;
}
void main() {
  highp vec2 c = p - b.xy;
  highp float d = rr(c);
  float sh = 0.;
  if (d > -1.) {
    sh = g * .22 * exp(-max(rr(c - vec2(0., 12.)), 0.) / 20.);
    if (d > 1.2) { o = vec4(0., 0., 0., sh); return; }
  }
  vec3 f;
  if (d < -30.) f = look(p);
  else {
    highp vec2 q = abs(c) - b.zw + br;
    vec2 n = sign(c) * (min(q.x, q.y) > 0. ? normalize(q) : q.x > q.y ? vec2(1., 0.) : vec2(0., 1.));
    float t = 1. + d / 30.;
    t = clamp(t * t * mix(1., t, .4), 0., 1.);
    highp vec2 s = p - n * t * 62.;
    f = look(s);
    if (t > .06) { f.g = look(s + n * t * 7.).g; f.b = look(s + n * t * 15.).b; }
    float li = dot(n, L), w = smoothstep(2.6, .3, abs(d + 1.5)), up = max(li, 0.), lo = max(-li, 0.);
    if (lens > .5) {
      f = f * .98 + .12; f *= 1. - .2 * smoothstep(.45, .9, dot(f, Y));
      f += w * (.36 + .5 * up * up + .3 * lo * lo * lo);
    } else {
      f = mix(vec3(dot(f, Y)), f, .86) * .74 + .05; f *= 1. - .36 * smoothstep(.34, .7, dot(f, Y));
      f += w * (.09 + .5 * up * up * up + .26 * lo * lo * lo * lo) + t * .05 * up;
    }
    float a = smoothstep(1.2, -1., d) * g;
    o = vec4(clamp(f, 0., 1.) * a, a + sh * (1. - a));
    return;
  }
  if (lens > .5) { f = f * .98 + .12; f *= 1. - .2 * smoothstep(.45, .9, dot(f, Y)); }
  else { f = mix(vec3(dot(f, Y)), f, .86) * .74 + .05; f *= 1. - .36 * smoothstep(.34, .7, dot(f, Y)); }
  o = vec4(clamp(f, 0., 1.) * g, g);
}
