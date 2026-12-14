#version 300 es
precision highp float;
// Passe plein écran : le tableau, l'assombrissement derrière l'interface et le liseré de la veille.
uniform sampler2D A, P;
uniform vec4 ca, cp;
uniform float k, m, g, fr, lu;
uniform vec2 R;
out vec4 o;
void main() {
  vec2 p = vec2(gl_FragCoord.x, R.y - gl_FragCoord.y) * 1920. / R.x, u = p / vec2(1920., 1080.) - .5;
  vec3 c = texture(A, ca.xy + u * ca.zw).rgb;
  if (k < 1.) c = mix(texture(P, cp.xy + u * cp.zw).rgb, c, k);
  c *= 1. - g * (.30 * smoothstep(330., 0., p.y) + .34 * smoothstep(640., 1080., p.y));
  c *= 1. - m * .30 * smoothstep(800., 1080., p.y) * smoothstep(1100., 200., p.x);
  if (m > .001 && fr > 0.) {
    vec2 e = min(p, vec2(1920., 1080.) - p) - (fr * m - 4. * (1. - m));
    float d = min(e.x, e.y);
    if (d < 0.) c = d > -1.6 ? vec3(.17, .165, .155) : vec3(0.);   // noir, pour prolonger le bord de la télé
    else c *= 1. - .20 * m * exp(-d / 5.);
  }
  c *= mix(1., lu, m);   // en veille, le tableau baisse à la luminosité choisie (Réglages)
  o = vec4(c, 1.);
}
