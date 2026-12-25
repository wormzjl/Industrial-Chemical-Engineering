"""Textured orthographic views of exported game geometry: each polygon samples its material's game sprite at its own
texture coordinates, nearest texel, shaded by its vertex normals as NeoForge shades chunk quads. It shows what the
sprites do to a model, which the flat engineering palette of rendering.py cannot. No sky or block light, no tint, no
shader pack: a fluid device's look (its materials are untinted), or an equipment's at its bare paint.

Batch 2026-12-01-equipment-visual-refinements (owner, on the automated shutoff valve: "Improve the texture as well it
looks too cheap right now").

Usage (the geometry from update.ps1 -OutputDirectory tmp/equipment-drawings/<run>, its geometry/ folder):
  textured.py [--paint[=<body>,<structure>]] <model json> <out dir> <geometry dir> <id>[:<x>,<y>,<z>] ...
<model json> maps material names to sprites (src/main/resources/assets/icheme/models/block/fluid_device.json or
equipment_shell.json); a material it does not name takes its "particle" sprite, as the game does. Each id gets
<id>-iso.png and <id>-iso-back.png, or one view along the given direction. The body is drawn from the export's "tiled"
polygons where it has them (split where a sprite repeats, as the game tiles it), not its whole facets, which stretch one
sprite over each facet (ROTATING_TEXTURES_REVIEW.md).

--paint (equipment only; a line device is never painted) tints each painted material's sprite as the game's block tint
does: the channel's colour scaled by 255 / Paint.SPRITE_VALUE, per channel, at most 255. The channels are read from
Mesh.Material in the sources (Paint.BODY or Paint.STRUCTURE, else none), the colours from Paint.DEFAULT, or given as
two hex colours (--paint=A1A1A0,5B686D). Batch 2026-12-01-equipment-visual-refinements (TEXTURE_FAMILIES_REVIEW.md)."""
import json, math, pathlib, re, sys
import numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/icheme'
TEXTURES = ASSETS / 'textures'


# The drawings' own markers (the socket's identification ring), not game materials.
FLAT = {'DATA': (37, 177, 196), 'FE': (231, 135, 57)}


def model_textures(model):
    with open(model, encoding='utf-8') as source:
        data = json.load(source)
    parent = data.get('parent', '')
    # Native fixture models such as the rack override a few entries in the line-device sprite table.
    names = model_textures(ASSETS / 'models' / (parent.split(':', 1)[1] + '.json')) if parent.startswith('icheme:') else {}
    names.update(data.get('textures', {}))
    return names


def sprites(model):
    names = model_textures(model)
    cache = {}

    def load(material):
        key = material.lower()
        ref = names.get(key, names.get('particle'))
        while ref and ref.startswith('#'): ref = names.get(ref[1:])
        if ref is None or not ref.startswith('icheme:'): return None
        if ref not in cache:
            f = TEXTURES / (ref.split(':', 1)[1] + '.png')
            cache[ref] = np.asarray(Image.open(f).convert('RGB'), float) if f.exists() else None
        return cache[ref]
    return load


EQUIPMENT = ROOT / 'src/main/java/com/wormzjl/icheme/science/equipment'


def paint_channels():
    """Material name -> 0 (body), 1 (structure), from the Mesh.Material constructors in the sources."""
    source = (EQUIPMENT / 'Mesh.java').read_text(encoding='utf-8')
    enum = source[source.index('public enum Material'):]
    enum = enum[:enum.index('private final double period')]
    return {name: (0 if channel == 'BODY' else 1)
            for name, channel in re.findall(r'\b([A-Z][A-Z0-9_]*)\(\s*[\d.]+\s*,\s*Paint\.(BODY|STRUCTURE)\s*\)', enum)}


def default_paint():
    """Paint.DEFAULT's body and structure colours and Paint.SPRITE_VALUE, from the sources."""
    source = (EQUIPMENT / 'Paint.java').read_text(encoding='utf-8')
    body, structure = re.search(r'DEFAULT\s*=\s*new Paint\(0x([0-9A-Fa-f]{6}),\s*0x([0-9A-Fa-f]{6})\)', source).groups()
    value = int(re.search(r'SPRITE_VALUE\s*=\s*(\d+)', source).group(1))
    return [body, structure], value


def painted(load, colours):
    """`load` with each painted material's sprite tinted by its channel's colour, as the block tint does."""
    channels, (defaults, value) = paint_channels(), default_paint()
    colours = colours or defaults
    tints = [np.minimum(255, np.round(np.array([int(c[i:i + 2], 16) for i in (0, 2, 4)], float) * 255 / value)) / 255 for c in colours]
    cache = {}

    def tinted(material):
        tex = load(material)
        if tex is None or material not in channels: return tex
        if material not in cache: cache[material] = tex * tints[channels[material]]
        return cache[material]
    return tinted


def shade(n):
    """NeoForge's normal-based diffuse light (the chunk mesh's per-vertex shade)."""
    x, y, z = n[..., 0], n[..., 1], n[..., 2]
    return np.minimum(x * x * .6 + y * y * ((3 + y) / 4) + z * z * .8, 1)


def camera(direction):
    n = np.array(direction, float); n /= np.linalg.norm(n)
    r = np.cross([0, 1, 0], n)
    if np.linalg.norm(r) < 1e-6: r = np.array([1.0, 0, 0])  # straight down or up: x to the right
    r /= np.linalg.norm(r)
    return np.array([r, np.cross(n, r), n])


def render(polys, sprite, direction, path, pixels=900):
    basis = camera(direction)
    allv = np.concatenate([p['v'] for p in polys]) @ basis.T
    low, high = allv[:, :2].min(0) - .02, allv[:, :2].max(0) + .02
    span = high - low; scale = pixels / max(span)
    iw, ih = int(math.ceil(span[0] * scale)), int(math.ceil(span[1] * scale))
    image = np.full((ih, iw, 3), 255.0); depth = np.full((ih, iw), -np.inf)
    for p in polys:
        v = p['v']; q = v @ basis.T
        q[:, :2] = (q[:, :2] - low) * scale; q[:, 1] = ih - q[:, 1]
        face = np.cross(v[1:-1] - v[0], v[2:] - v[0]).sum(0)  # the whole outline: a tile may repeat a corner
        if np.linalg.norm(face) < 1e-12 or face @ basis[2] < 0: continue  # the game culls back faces
        flat = FLAT.get(p['m']) or (tuple(int(p['m'][5 + i:7 + i], 16) for i in (0, 2, 4)) if p['m'].startswith('ARGB_') else None)
        tex = None if flat else sprite(p['m'])
        uv = p.get('uv'); nn = p.get('n')
        if nn is None or np.allclose(nn, 0): nn = np.repeat((face / np.linalg.norm(face))[None], len(v), 0)
        for j in range(1, len(v) - 1):
            idx = [0, j, j + 1]; t = q[idx]
            x0, x1 = max(0, math.floor(t[:, 0].min())), min(iw - 1, math.ceil(t[:, 0].max()))
            y0, y1 = max(0, math.floor(t[:, 1].min())), min(ih - 1, math.ceil(t[:, 1].max()))
            if x1 < x0 or y1 < y0: continue
            a, b, c = t; den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
            if abs(den) < 1e-9: continue
            yy, xx = np.mgrid[y0:y1 + 1, x0:x1 + 1] + .5
            l0 = ((b[1] - c[1]) * (xx - c[0]) + (c[0] - b[0]) * (yy - c[1])) / den
            l1 = ((c[1] - a[1]) * (xx - c[0]) + (a[0] - c[0]) * (yy - c[1])) / den; l2 = 1 - l0 - l1
            z = l0 * a[2] + l1 * b[2] + l2 * c[2]
            region = depth[y0:y1 + 1, x0:x1 + 1]
            mask = (l0 >= -1e-7) & (l1 >= -1e-7) & (l2 >= -1e-7) & (z >= region - 1e-7)
            if not mask.any(): continue
            w = np.stack([l0[mask], l1[mask], l2[mask]], -1)
            normal = w @ nn[idx]; normal /= np.linalg.norm(normal, axis=-1, keepdims=True) + 1e-12
            if flat: colour = np.repeat(np.array(flat, float)[None], len(w), 0)
            elif tex is None: colour = np.full((len(w), 3), 200.0)
            elif uv is None: colour = np.repeat(tex.reshape(-1, 3).mean(0)[None], len(w), 0)
            else:
                st = w @ uv[idx]; h, wd = tex.shape[:2]
                tu = np.clip(np.floor(st[:, 0] * wd), 0, wd - 1).astype(int)
                tv = np.clip(np.floor(st[:, 1] * h), 0, h - 1).astype(int)
                colour = tex[tv, tu]
            region[mask] = z[mask]
            image[y0:y1 + 1, x0:x1 + 1][mask] = colour * shade(normal)[:, None]
    Image.fromarray(np.clip(image, 0, 255).astype(np.uint8)).save(path)


def main():
    args = sys.argv[1:]
    paint = None
    if args and args[0].startswith('--paint'):
        option = args.pop(0)
        paint = option.partition('=')[2].split(',') if '=' in option else []
    model, out, geo = args[0], pathlib.Path(args[1]), pathlib.Path(args[2])
    out.mkdir(parents=True, exist_ok=True); sprite = sprites(model)
    if paint is not None: sprite = painted(sprite, paint)
    for arg in args[3:]:
        name, _, view = arg.partition(':')
        g = json.load(open(geo / f'{name}.json'))
        polys = []
        # The body tiled as the game tiles it (the export's "tiled"), in place of its whole facets (one sprite each).
        source = g['tiled'] + g['polygons'][g['tiledReplaces']:] if 'tiled' in g else g['polygons']
        for p in source:
            v = np.array(p['v'], float).reshape(-1, 3)
            polys.append({'v': v, 'm': p['m'],
                          'uv': np.array(p['uv'], float).reshape(-1, 2) if 'uv' in p else None,
                          'n': np.array(p['n'], float).reshape(-1, 3) if 'n' in p and len(p['n']) == v.size else None})
        views = [(view.replace(',', '_'), [float(c) for c in view.split(',')])] if view else [('iso', [1, .7, -1]), ('iso-back', [-1, .7, 1])]
        for tag, d in views: render(polys, sprite, d, out / f'{name}-{tag}.png')
        print(name, len(polys), 'polygons')


if __name__ == '__main__':
    main()
