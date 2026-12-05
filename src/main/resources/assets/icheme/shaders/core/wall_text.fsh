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
out vec4 fragColor;

vec4 glyphTexel(ivec2 position, ivec2 size) {
    vec4 texel = texelFetch(Sampler0, clamp(position, ivec2(0), size - 1), 0);
    // Filter premultiplied texels so transparent black never darkens the glyph's surviving coverage.
    return GlyphIntensity != 0 ? vec4(texel.r) : vec4(texel.rgb * texel.a, texel.a);
}

void main() {
    ivec2 size = textureSize(Sampler0, 0);
    vec2 position = texCoord0 * vec2(size);
    vec2 footprint = fwidth(position);
    if (max(footprint.x, footprint.y) <= 1.0) {
        vec4 texel = texelFetch(Sampler0, clamp(ivec2(floor(position)), ivec2(0), size - 1), 0);
        vec4 color = (GlyphIntensity != 0 ? texel.rrrr : texel) * vertexColor * ColorModulator;
        if (color.a < 0.1) discard;
        fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
        return;
    }

    // Cover texel edges when one projected pixel spans more than a texel.
    footprint = clamp(footprint, vec2(0.001), vec2(1.0));
    vec2 seam = floor(position + 0.5);
    vec2 blend = clamp((position - seam) / footprint + 0.5, vec2(0.0), vec2(1.0));
    ivec2 lower = ivec2(seam) - 1;
    vec4 north = mix(glyphTexel(lower, size), glyphTexel(lower + ivec2(1, 0), size), blend.x);
    vec4 south = mix(glyphTexel(lower + ivec2(0, 1), size), glyphTexel(lower + 1, size), blend.x);
    vec4 glyph = mix(north, south, blend.y);
    if (glyph.a <= 0.001) discard;
    vec4 color = vec4(glyph.rgb / glyph.a, glyph.a) * vertexColor * ColorModulator;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
