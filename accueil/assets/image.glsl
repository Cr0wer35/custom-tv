#version 300 es
precision mediump float;
// Un élément d'interface (logo, texte, panneau) déjà dessiné, posé sur la scène.
uniform sampler2D A;
uniform float al;
in highp vec2 uv;
out vec4 o;
void main() { o = texture(A, uv) * al; }
