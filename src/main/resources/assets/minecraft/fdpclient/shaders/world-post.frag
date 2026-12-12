#version 120
uniform sampler2D scene;
uniform sampler2D history;
uniform vec2 pixel;
uniform float persistence;
uniform float threshold;
varying vec2 uv;

float brightness(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 smoothEdge(vec3 center) {
    float nw = brightness(texture2D(scene, uv - pixel).rgb);
    float ne = brightness(texture2D(scene, uv + vec2(pixel.x, -pixel.y)).rgb);
    float sw = brightness(texture2D(scene, uv + vec2(-pixel.x, pixel.y)).rgb);
    float se = brightness(texture2D(scene, uv + pixel).rgb);
    float low = min(brightness(center), min(min(nw, ne), min(sw, se)));
    float high = max(brightness(center), max(max(nw, ne), max(sw, se)));
    if (high - low < max(0.025, threshold * high)) return center;
    vec2 direction = vec2(sw + se - nw - ne, nw + sw - ne - se);
    float reduce = max((nw + ne + sw + se) / 32.0, 0.0078125);
    direction /= min(abs(direction.x), abs(direction.y)) + reduce;
    vec2 stepSize = pixel * clamp(direction, vec2(-8.0), vec2(8.0));
    vec3 inner = 0.5 * (texture2D(scene, uv - stepSize / 6.0).rgb +
                        texture2D(scene, uv + stepSize / 6.0).rgb);
    vec3 outer = inner * 0.5 + 0.25 * (texture2D(scene, uv - stepSize * 0.5).rgb +
                                       texture2D(scene, uv + stepSize * 0.5).rgb);
    float intensity = brightness(outer);
    return intensity < low || intensity > high ? inner : outer;
}

void main() {
    vec4 color = texture2D(scene, uv);
    if (threshold > 0.0) color.rgb = smoothEdge(color.rgb);
    if (persistence > 0.0) color.rgb = mix(color.rgb, texture2D(history, uv).rgb, persistence);
    gl_FragColor = color;
}
