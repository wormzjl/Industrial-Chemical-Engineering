#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform int GlyphIntensity;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
flat in ivec4 glyphBounds;
out vec4 fragColor;

vec4 glyphTexel(ivec2 position) {
    vec4 texel = texelFetch(Sampler0, position, 0);
    // Filter premultiplied texels so transparent black never darkens the glyph's surviving coverage.
    return GlyphIntensity != 0 ? vec4(texel.r) : vec4(texel.rgb * texel.a, texel.a);
}

vec4 glyphCoverage(vec2 position, vec2 footprint) {
    // Bound the work at a distance. An interval of width six intersects at most seven texels.
    footprint = clamp(footprint, vec2(0.001), vec2(6.0));
    vec2 start = position - 0.5 * footprint;
    vec2 end = position + 0.5 * footprint;
    ivec2 first = max(ivec2(floor(start)), glyphBounds.xy);
    ivec2 last = min(ivec2(ceil(end)) - 1, glyphBounds.zw);
    vec4 sum = vec4(0.0);
    for (int y = first.y; y <= last.y; ++y) {
        float height = min(end.y, float(y + 1)) - max(start.y, float(y));
        for (int x = first.x; x <= last.x; ++x) {
            float width = min(end.x, float(x + 1)) - max(start.x, float(x));
            sum += glyphTexel(ivec2(x, y)) * (width * height);
        }
    }
    // The part of the footprint outside the glyph contributes transparent coverage.
    return sum / (footprint.x * footprint.y);
}

void main() {
    ivec2 size = textureSize(Sampler0, 0);
    vec2 position = texCoord0 * vec2(size);
    vec2 footprint = fwidth(position);
    float minification = max(footprint.x, footprint.y);
    if (minification <= 1.0) {
        vec4 texel = texelFetch(Sampler0, clamp(ivec2(floor(position)), ivec2(0), size - 1), 0);
        vec4 color = (GlyphIntensity != 0 ? texel.rrrr : texel) * vertexColor * ColorModulator;
        if (color.a < 0.1) discard;
        fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
        return;
    }

    vec4 glyph = glyphCoverage(position, footprint);
    if (glyph.a <= 0.001) discard;
    // Give small strokes more contrast, equivalent to a second pass at two or more texels per pixel.
    float opacity = glyph.a + smoothstep(1.0, 2.0, minification) * glyph.a * (1.0 - glyph.a);
    vec4 color = vec4(glyph.rgb / glyph.a, opacity) * vertexColor * ColorModulator;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
