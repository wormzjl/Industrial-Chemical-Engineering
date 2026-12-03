"""Software preview of a display wall built from the display panel's block models.

It reads the JSON models and sprites the game reads, places them as the blockstate's multipart rules do for a wall
facing north (base on every panel, a trim on each edge with no neighbour, the lamp at the lower right corner), lays an
optional picture half a pixel in front of the glass as `DisplayWallRenderer` does, and draws orthographic views with a
depth buffer and the game's face shades. It judges the look; it does not show the game's lighting.

usage: wall_preview.py <assets/icheme> <out folder> <cols> <rows> [<picture.png> [<crop x,y,w,h>]]
"""
import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

SHADE = {'up': 1.0, 'down': 0.5, 'north': 0.8, 'south': 0.8, 'east': 0.6, 'west': 0.6}


def corners(face, a, b):
    """Top-left, top-right, bottom-left of `face` of the box a..b, seen from outside (the game's UV frame)."""
    x1, y1, z1 = a
    x2, y2, z2 = b
    return {
        'north': ((x2, y2, z1), (x1, y2, z1), (x2, y1, z1)),
        'south': ((x1, y2, z2), (x2, y2, z2), (x1, y1, z2)),
        'west': ((x1, y2, z1), (x1, y2, z2), (x1, y1, z1)),
        'east': ((x2, y2, z2), (x2, y2, z1), (x2, y1, z2)),
        'up': ((x1, y2, z1), (x2, y2, z1), (x1, y2, z2)),
        'down': ((x1, y1, z2), (x2, y1, z2), (x1, y1, z1)),
    }[face]


class Scene:
    def __init__(self, assets):
        self.assets = Path(assets)
        self.quads = []
        self.sprites = {}

    def sprite(self, name):
        if name not in self.sprites:
            path = self.assets / 'textures' / (name.split(':')[1] + '.png')
            self.sprites[name] = np.asarray(Image.open(path).convert('RGB'), dtype=np.float32)
        return self.sprites[name]

    def model(self, name, at):
        m = json.loads((self.assets / 'models' / 'block' / (name + '.json')).read_text())
        for e in m['elements']:
            a = [v / 16 for v in e['from']]
            b = [v / 16 for v in e['to']]
            for face, f in e['faces'].items():
                tex = self.sprite(m['textures'][f['texture'][1:]])
                tl, tr, bl = (np.array(c) + at for c in corners(face, a, b))
                self.quads.append((tl, tr, bl, tex, f['uv'], SHADE[face]))

    def picture(self, image, cols, rows):
        tex = np.asarray(image.convert('RGB'), dtype=np.float32)
        z = 11.5 / 16
        tl, tr, bl = np.array((cols, rows, z)), np.array((0, rows, z)), np.array((cols, 0, z))
        self.quads.append((tl, tr, bl, tex, None, 1.0))

    def wall(self, cols, rows, picture=None):
        for c in range(cols):  # c from the viewer's left; the viewer's left is +x
            for r in range(rows):
                at = np.array((cols - 1 - c, r, 0.0))
                self.model('display_panel', at)
                if c == 0: self.model('display_panel_bezel_left', at)
                if c == cols - 1: self.model('display_panel_bezel_right', at)
                if r == rows - 1: self.model('display_panel_bezel_up', at)
                if r == 0: self.model('display_panel_bezel_down', at)
                if r == 0 and c == cols - 1: self.model('display_panel_lamp', at)
        if picture is not None: self.picture(picture, cols, rows)

    def render(self, yaw, pitch, scale, background=(24, 28, 32)):
        """Orthographic view; yaw 0 looks south at the screen (from the north), pitch down positive, degrees."""
        cy, sy, cp, sp = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)), math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
        forward = np.array((sy * cp, -sp, cy * cp))
        right = np.array((-cy, 0.0, sy))
        up = np.cross(forward, right)
        up = up if up[1] > 0 else -up
        pts = np.array([p for q in self.quads for p in (q[0], q[1], q[2], q[1] + q[2] - q[0])])
        sx, sy_ = pts @ right * scale, -(pts @ up) * scale
        ox, oy = sx.min() - 12, sy_.min() - 12
        w, h = int(sx.max() - ox + 12), int(sy_.max() - oy + 12)
        colour = np.empty((h, w, 3), dtype=np.float32)
        colour[:] = background
        depth = np.full((h, w), np.inf, dtype=np.float32)
        for tl, tr, bl, tex, uv, shade in self.quads:
            if np.dot(np.cross(tr - tl, bl - tl), forward) == 0: continue
            p0 = np.array((tl @ right * scale - ox, -(tl @ up) * scale - oy))
            du = np.array(((tr - tl) @ right * scale, -((tr - tl) @ up) * scale))
            dv = np.array(((bl - tl) @ right * scale, -((bl - tl) @ up) * scale))
            det = du[0] * dv[1] - du[1] * dv[0]
            if abs(det) < 1e-6: continue
            # Back faces: the outward normal of a face points away from the camera.
            normal = np.cross(tr - tl, tl - bl)
            if uv is not None and np.dot(normal, forward) >= 0: continue
            cs = np.array((p0, p0 + du, p0 + dv, p0 + du + dv))
            x0, x1 = max(0, int(math.floor(cs[:, 0].min()))), min(w, int(math.ceil(cs[:, 0].max())) + 1)
            y0, y1 = max(0, int(math.floor(cs[:, 1].min()))), min(h, int(math.ceil(cs[:, 1].max())) + 1)
            if x1 <= x0 or y1 <= y0: continue
            gx, gy = np.meshgrid(np.arange(x0, x1) + .5, np.arange(y0, y1) + .5)
            rx, ry = gx - p0[0], gy - p0[1]
            s = (rx * dv[1] - ry * dv[0]) / det
            t = (ry * du[0] - rx * du[1]) / det
            inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
            d0, dd_u, dd_v = tl @ forward, (tr - tl) @ forward, (bl - tl) @ forward
            d = d0 + s * dd_u + t * dd_v
            th, tw = tex.shape[:2]
            if uv is None: u, v = s * tw, t * th
            else: u, v = (uv[0] + s * (uv[2] - uv[0])) / 16 * tw, (uv[1] + t * (uv[3] - uv[1])) / 16 * th
            ui, vi = np.clip(u.astype(int), 0, tw - 1), np.clip(v.astype(int), 0, th - 1)
            sub_d = depth[y0:y1, x0:x1]
            win = inside & (d < sub_d)
            sub_d[win] = d[win]
            colour[y0:y1, x0:x1][win] = tex[vi[win], ui[win]] * shade
        return Image.fromarray(np.clip(colour, 0, 255).astype(np.uint8))


def main():
    assets, out, cols, rows = sys.argv[1], Path(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
    picture = None
    if len(sys.argv) > 5:
        picture = Image.open(sys.argv[5])
        if len(sys.argv) > 6:
            x, y, w, h = (int(v) for v in sys.argv[6].split(','))
            picture = picture.crop((x, y, x + w, y + h))
    out.mkdir(parents=True, exist_ok=True)
    name = f'wall-{cols}x{rows}'
    for tag, pic in (('on', picture), ('off', None)):
        if tag == 'on' and picture is None: continue
        scene = Scene(assets)
        scene.wall(cols, rows, pic)
        scene.render(25, 18, 150).save(out / f'{name}-{tag}-front.png')
        scene.render(-40, 12, 150).save(out / f'{name}-{tag}-front-graze.png')
    scene = Scene(assets)
    scene.wall(cols, rows)
    scene.render(205, 18, 150).save(out / f'{name}-rear.png')
    scene.render(140, 10, 150).save(out / f'{name}-rear-graze.png')
    one = Scene(assets)
    one.wall(1, 1)
    one.render(25, 18, 520).save(out / 'panel-front.png')
    one.render(205, 18, 520).save(out / 'panel-rear.png')
    print('written', out)


if __name__ == '__main__':
    main()
