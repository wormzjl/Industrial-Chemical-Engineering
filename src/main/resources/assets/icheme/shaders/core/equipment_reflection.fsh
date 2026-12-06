#version 150

// Its Java twin is ReflectionLawMirror.sample (src/test). RGB is premultiplied, and alpha is the share of the chunk colour it replaces.

uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
// The fog colour (the horizon): the sheen's grey is its brightness.
uniform vec3 Horizon;
// The sun or the moon: direction (world, unit) and strength (ReflectionLaw.celestial).
uniform vec4 Light;
// The sky light over which the highlight comes in.
uniform vec2 HighlightSky;
uniform float Strength;
// The range fade: full to x, nothing from y, m.
uniform vec2 Fade;

in float vertexDistance;
in vec3 position;
in vec3 normal;
in vec4 tint;
in vec4 surface;

out vec4 fragColor;

void main() {
    vec3 n = normalize(normal);
    vec3 v = normalize(-position);
    float c = clamp(dot(n, v), 0.0, 1.0);
    vec3 r = reflect(-v, n);
    float blur = tint.g;
    float spread = 0.19 + 0.56 * blur;
    float sky = smoothstep(-spread, spread, r.y);
    float band = 1.0 - smoothstep(0.0, spread + 0.23, abs(r.y - 0.16));
    float side = dot(r.xz, vec2(0.45, 0.89));
    float sideBand = smoothstep(0.15 + 0.40 * blur, 1.0, side * side);
    float luma = dot(Horizon, vec3(0.2126, 0.7152, 0.0722));
    float surround = clamp(luma * (0.39 + 0.42 * sky + 0.34 * band + (0.34 - 0.18 * blur) * sideBand), 0.0, 1.0);
    float m = 1.0 - c;
    float sheen = surface.x + surface.y * m * m * m;
    float skyLight = tint.a;
    float highlight = pow(max(dot(r, Light.xyz), 0.0), surface.z) * surface.w * Light.w * smoothstep(HighlightSky.x, HighlightSky.y, skyLight);
    float fade = 1.0 - smoothstep(Fade.x, Fade.y, length(position));
    // As linear_fog mixes the terrain towards the fog colour, the reflection fades by the same share.
    float fog = vertexDistance <= FogStart ? 0.0 : (vertexDistance < FogEnd ? smoothstep(FogStart, FogEnd, vertexDistance) : 1.0);
    float scale = skyLight * tint.r * Strength * fade * (1.0 - fog * FogColor.a);
    float reflected = min(sheen * scale, 1.0);
    float direct = (1.0 - reflected) * highlight * min(scale, 1.0);
    fragColor = vec4(vec3(surround * reflected + direct), reflected + direct);
}
