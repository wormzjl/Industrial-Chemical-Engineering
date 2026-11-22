#version 150

// Matches ReflectionLaw.added and kept. RGB adds neutral light and alpha sets how much of the chunk colour it replaces.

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
    float sky = smoothstep(-0.50, 0.56, r.y);
    float band = (r.y - 0.27) / 0.30;
    float side = max(0.0, dot(r.xz, vec2(0.45, 0.89)));
    float brightness = dot(Horizon, vec3(0.2126, 0.7152, 0.0722));
    float surround = brightness * (0.17 + 0.52 * sky + 0.17 * exp(-band * band) + 0.44 * side * side * side);
    float m = 1.0 - c;
    float sheen = surface.x + surface.y * m * m * m;
    float skyLight = tint.a;
    float highlight = pow(max(dot(r, Light.xyz), 0.0), surface.z) * surface.w * Light.w * smoothstep(HighlightSky.x, HighlightSky.y, skyLight);
    float fade = 1.0 - smoothstep(Fade.x, Fade.y, length(position));
    // As linear_fog mixes the terrain towards the fog colour, the reflection fades by the same share.
    float fog = vertexDistance <= FogStart ? 0.0 : (vertexDistance < FogEnd ? smoothstep(FogStart, FogEnd, vertexDistance) : 1.0);
    float scale = skyLight * tint.r * Strength * fade * (1.0 - fog * FogColor.a);
    float added = (surround * sheen + highlight) * scale;
    fragColor = vec4(vec3(added), min(sheen * scale, 1.0));
}
