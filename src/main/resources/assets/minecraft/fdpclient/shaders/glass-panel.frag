#version 120
uniform sampler2D scene;
uniform vec4 region;
uniform vec2 texel;
uniform vec4 panel;
uniform vec4 tint;
uniform vec4 stroke;
uniform vec2 alpha;
varying vec2 local;

vec3 sampleAt(vec2 p) {
    vec2 uv = clamp(p, vec2(0.5), region.zw - vec2(0.5)) * texel;
    return texture2D(scene, uv).rgb;
}

// Fold two diagonal Kawase passes into one lookup kernel with no intermediate framebuffer.
vec3 diagonal(vec2 p, float offset) {
    vec2 d = vec2(offset);
    return (sampleAt(p + d) + sampleAt(p - d)
          + sampleAt(p + vec2(d.x, -d.y)) + sampleAt(p + vec2(-d.x, d.y))) * 0.25;
}

vec3 frosted(vec2 p) {
    if (panel.w <= 0.0) return sampleAt(p);
    float inner = panel.w / 3.0;
    vec2 d = vec2(inner, -inner) * 2.0;
    return (diagonal(p + d, inner) + diagonal(p - d, inner)
          + diagonal(p + d.xx, inner) + diagonal(p - d.xx, inner)) * 0.25;
}

float roundedBox(vec2 p) {
    vec2 d = abs(p - panel.xy * 0.5) - panel.xy * 0.5 + panel.z;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - panel.z;
}

void main() {
    float dist = roundedBox(local);
    float edge = max(fwidth(dist) * 0.5, 0.001);
    float mask = 1.0 - smoothstep(-edge, edge, dist);
    float rim = smoothstep(-1.0 - edge, -1.0 + edge, dist);
    float shadow = alpha.y * (1.0 - smoothstep(-1.0, 8.0, roundedBox(local - vec2(0.0, 2.0))));
    vec3 color = mix(frosted(gl_FragCoord.xy - region.xy), tint.rgb, tint.a);
    color += vec3(0.07, 0.09, 0.11) * (1.0 - smoothstep(0.0, panel.y, local.y));
    color = mix(color, stroke.rgb, rim * stroke.a);
    float coverage = mask + (1.0 - mask) * shadow;
    gl_FragColor = vec4(color * mask / max(coverage, 0.0001), coverage * alpha.x);
}
