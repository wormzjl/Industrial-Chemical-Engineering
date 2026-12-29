"""Draws a built plant of a saved world: from above, and cuts across it.

python above.py <world folder> <out.png> [--pixels 8] [--cut z=<z>|x=<x>]...
"""
import argparse
import re
import collections
import pathlib

from PIL import Image, ImageDraw, ImageFont

from region import chunks, section

GROUND = {'air', 'cave_air', 'dirt', 'grass_block', 'bedrock', 'barrier', 'iron_block', 'beacon', 'stone', 'structure_block', 'command_block', 'lime_stained_glass',
          'red_stained_glass', 'stone_button', 'equipment_interior', 'light_gray_stained_glass', 'gray_stained_glass', 'lectern'}
FLAT = {'gray_concrete': '#a8adb2', 'smooth_stone': '#c9c9c4', 'data_cable': '#e07b00', 'power_cable': '#7a3b9a', 'creative_power': '#7a3b9a', 'fluid_generator': '#1c9c4c', 'fluid_void': '#b3342d',
        'shaft': '#555555', 'local_controller': '#0b5ea8', 'dcs': '#0b5ea8', 'display_panel': '#101820', 'process_simulator': '#0b8ea8', 'alarm_beacon': '#d02020'}
STEEL, LANE = '#8a929a', {2: (0, -1), 3: (0, 1), 4: (-1, 0), 5: (1, 0)}


def colour(argb):
    return '#%06x' % (int(argb) & 0xFFFFFF)


def shade(hexa, k):
    return tuple(max(0, min(255, int(int(hexa[i:i + 2], 16) * k))) for i in (1, 3, 5))


def read(world):
    """Every block that is no ground, by its place, as (name, block entity)."""
    blocks, entities = {}, {}
    for chunk in chunks(world):
        for e in chunk['block_entities']: entities[e['x'], e['y'], e['z']] = e
        x0, z0 = chunk['xPos'] * 16, chunk['zPos'] * 16
        for s in chunk['sections']:
            if 'block_states' not in s: continue
            palette, index = section(s['block_states'])
            for k, state in enumerate(palette):
                name = state['Name'].split(':')[1]
                if name in GROUND: continue
                for y, z, x in zip(*(index == k).nonzero()): blocks[x0 + int(x), s['Y'] * 16 + int(y), z0 + int(z)] = name
    return {at: (name, entities.get(at, {})) for at, name in blocks.items()}


def lanes(entity):
    """The lines of a rack's bay: axis ('x' or 'z'), place across the bay 0 to 1, width in positions, its colour."""
    for lane in entity.get('Lanes', []):
        option, width, arms = lane['Option'], lane['Width'], lane['Arms']
        place = .5 if option == 8 else 0 if option in (15, 16) else 7 / 32 + 3 / 16 * (option % 4 + (width - 1) / 2)
        yield arms, place, width, colour(lane['Paint']) if 'Paint' in lane and not hasattr(lane['Paint'], '__len__') else '#1f6fb5'


def above(blocks, pixels, pieces=()):
    xs, zs = [a[0] for a in blocks], [a[2] for a in blocks]
    x0, z0, wide, deep = min(xs) - 1, min(zs) - 1, max(xs) - min(xs) + 3, max(zs) - min(zs) + 3
    low = collections.Counter(a[1] for a, b in blocks.items() if b[0] == 'fluid_pipe').most_common(1)
    low = min((a[1] for a, b in blocks.items() if b[0] == 'equipment_shell'), default=low[0][0] if low else 0)
    image = Image.new('RGB', (wide * pixels, deep * pixels), '#f4f2ea')
    draw = ImageDraw.Draw(image)
    p = pixels
    for (x, y, z), (name, e) in sorted(blocks.items(), key=lambda b: (b[0][1], b[0][2], b[0][0])):
        a, b = (x - x0) * p, (z - z0) * p
        light = 1 + min(max(y - low, -1), 24) * .012 - .1
        if name == 'equipment_shell':
            draw.rectangle((a, b, a + p - 1, b + p - 1), fill=shade(colour(e['Paint'][0]) if len(e.get('Paint', [])) else '#999999', light))
        elif name == 'pipe_rack':
            draw.rectangle((a, b, a + p - 1, b + p - 1), outline=shade(STEEL, light))
            for arms, place, width, paint in lanes(e):
                for face, (dx, dz) in LANE.items():
                    if not arms >> face & 1: continue
                    c = p * place
                    end = (a + c, b + p / 2 + dz * p / 2) if dz else (a + p / 2 + dx * p / 2, b + c)
                    draw.line((a + (c if dz else p / 2), b + (p / 2 if dz else c), *end), fill=shade(paint, light), width=max(1, round(width * p * 3 / 16)))
        elif 'Joints' in e and name not in ('data_cable', 'power_cable'):
            paint = shade(colour(e['Paint']) if 'Paint' in e and not hasattr(e['Paint'], '__len__') else '#66757f', light)
            m = p / 2
            for face, (dx, dz) in LANE.items():
                if e['Joints'] >> face & 1: draw.line((a + m, b + m, a + m + dx * m, b + m + dz * m), fill=paint, width=max(2, round(p * .45)))
            if e['Joints'] & 3: draw.ellipse((a + p * .15, b + p * .15, a + p * .85, b + p * .85), fill=paint, outline='#222222')
        elif name in ('data_cable', 'power_cable'):
            draw.rectangle((a + p * .35, b + p * .35, a + p * .65, b + p * .65), fill=FLAT[name])
        else:
            draw.rectangle((a, b, a + p - 1, b + p - 1), fill=shade(FLAT.get(name, '#c4a24a'), 1 if name in FLAT else light))
    font = ImageFont.load_default(max(12, round(2.5 * p)))
    for tag, x, z in pieces: draw.text(((x - x0 + .5) * p, (z - z0 + .5) * p), tag, fill='black', font=font, anchor='mm', stroke_width=max(1, p // 4), stroke_fill='white')
    for x in range(-(-x0 // 10) * 10, x0 + wide, 10): draw.line(((x - x0) * p, 0, (x - x0) * p, 5), fill='black')
    for z in range(-(-z0 // 10) * 10, z0 + deep, 10): draw.line((0, (z - z0) * p, 5, (z - z0) * p), fill='black')
    return image


def cut(blocks, axis, at, pixels):
    """What stands in the plane `axis` = `at`, from the south or the east."""
    k = 0 if axis == 'x' else 2
    own = {a: b for a, b in blocks.items() if a[k] == at}
    if not own: raise SystemExit(f'Nothing stands at {axis}={at}')
    u = [a[2 - k] for a in own]
    ys = [a[1] for a in own]
    u0, y1, p = min(u) - 1, max(ys) + 1, pixels
    image = Image.new('RGB', ((max(u) - u0 + 2) * p, (y1 - min(ys) + 2) * p), 'white')
    draw = ImageDraw.Draw(image)
    for a, (name, e) in own.items():
        x, y = (a[2 - k] - u0) * p, (y1 - a[1]) * p
        if name == 'pipe_rack':
            draw.rectangle((x, y, x + p, y + p), outline=STEEL, width=max(1, p // 12))
            for arms, place, width, paint in lanes(e):
                across = bool(arms & (12 if axis == 'z' else 48))
                r = p * 3 / 32 * width
                c = x + p * place if across else x + p / 2
                if across: draw.ellipse((c - r, y + p * .5 - r, c + r, y + p * .5 + r), fill=paint)
                else: draw.line((x, y + p / 2, x + p, y + p / 2), fill=paint, width=round(2 * r))
        elif name == 'data_cable': draw.ellipse((x + p * .35, y + p * .35, x + p * .65, y + p * .65), fill=FLAT[name])
        elif 'Joints' in e: draw.rectangle((x + p * .2, y + p * .2, x + p * .8, y + p * .8), fill=colour(e['Paint']) if 'Paint' in e and not hasattr(e['Paint'], '__len__') else '#66757f')
        else: draw.rectangle((x, y, x + p, y + p), fill=FLAT.get(name, '#bdb79c'))
    return image


if __name__ == '__main__':
    args = argparse.ArgumentParser()
    args.add_argument('world')
    args.add_argument('out')
    args.add_argument('--pixels', type=int, default=8)
    args.add_argument('--log', help='the run\'s log, whose world_piece lines give the tags')
    args.add_argument('--cut', action='append', default=[])
    args = args.parse_args()
    out = pathlib.Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    blocks = read(args.world)
    print(len(blocks), 'blocks', collections.Counter(b[0] for b in blocks.values()).most_common(12))
    print('x', min(a[0] for a in blocks), max(a[0] for a in blocks), 'z', min(a[2] for a in blocks), max(a[2] for a in blocks))
    log = pathlib.Path(args.log).read_text(encoding='utf-8', errors='replace') if args.log else ''
    above(blocks, args.pixels, [(t, int(x), int(z)) for t, x, z in re.findall(r'world_piece (\S+) (-?\d+) (-?\d+)', log)]).save(out)
    for place in args.cut:
        axis, at = place.split('=')
        cut(blocks, axis, int(at), 24).save(out.with_name(f'{out.stem}-{axis}{at}.png'))
