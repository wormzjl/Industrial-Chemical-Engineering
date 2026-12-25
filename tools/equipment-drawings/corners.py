"""Search exported equipment geometry for pipe corners and tees no pipe fitter would make.

python -I tools/equipment-drawings/corners.py <run>/geometry [SCENE ...]

Prints one line a finding and exits 1 when there is any:
  CORNER  two lines end at the point where their axes cross, bare or in a ball: draw a bend (ProcessUnit.line, pipe, elbow)
  POINT   a branch as wide as the line it enters, so the two meet in a pointed saddle: draw a tee (ProcessUnit.tee)

A line is a round prism of one of MATERIALS; a corner inside a wider round body (a tee, a vessel) or at a valve's
body is hidden and not reported. A point both lines pass through is a cross, reported as POINT too. Batch 2026-12-25-model-fixes.
"""
import collections
import json
import pathlib
import sys

import numpy as np

MATERIALS = {'PIPE', 'CLADDING', 'COPPER', 'MACHINE', 'SHELL'}
LEAST_RADIUS = .009  # m
EQUAL = .04  # radii within this share of each other meet in a point
TURN = .64  # cosine of the smallest corner looked at: a mitred elbow's own pieces turn 45 degrees at most
REACH = .4  # of the larger radius: an end this near the crossing point lies on it (a mitred elbow's legs stop short of it)
BRANCH = .4  # a line thinner than this share of the other one is a connection on it, no corner
AXES = .15  # of the smaller radius: how far apart two axes may pass and still cross


def cylinders(polygons):
    """The round prisms of a mesh, coaxial runs of one radius joined: (centre on the axis, axis, from, to, radius, material)."""
    groups = collections.defaultdict(list)
    for p in polygons:
        if p['m'] not in MATERIALS or len(p['v']) != 12:
            continue
        v = np.array(p['v'], float).reshape(4, 3)
        for turn in (0, 1):
            q = np.roll(v, -turn, 0)
            along, back, across = q[1] - q[0], q[2] - q[3], q[2] - q[1]
            length, width = np.linalg.norm(along), np.linalg.norm(across)
            if length < 1e-3 or width < 1e-3 or np.linalg.norm(along - back) > 2e-3 or abs(along @ across) > 2e-3 * length * width + 1e-6:
                continue
            axis = along / length
            axis = axis * np.sign(axis[np.argmax(np.abs(axis))])
            ends = sorted((q[0] @ axis, q[1] @ axis))
            groups[(p['m'], *np.round(axis, 2) + 0., *np.round(ends, 2) + 0.)].append((axis, ends, q[0], q[3]))
    found = []
    for key, sides in groups.items():
        axis, ends = sides[0][0], sides[0][1]
        flat = [(a - axis * (a @ axis), b - axis * (b @ axis)) for _, _, a, b in sides]
        near = collections.defaultdict(list)
        for i, pair in enumerate(flat):
            for c in pair:
                near[tuple(np.round(c, 2) + 0.)].append(i)
        parent = list(range(len(flat)))

        def root(i):
            while parent[i] != i:
                i = parent[i]
            return i
        for members in near.values():
            for m in members[1:]:
                parent[root(m)] = root(members[0])
        rings = collections.defaultdict(list)
        for i, pair in enumerate(flat):
            rings[root(i)].append(pair)
        for ring in rings.values():
            if len(ring) < 5:
                continue
            points = np.array([c for pair in ring for c in pair])
            centre = points.mean(0)
            radii = np.linalg.norm(points - centre, axis=1)
            if radii.std() < .03 * radii.mean() and radii.mean() >= LEAST_RADIUS:
                found.append([centre, axis, ends[0], ends[1], radii.mean(), key[0]])
    found.sort(key=lambda c: (c[5], *np.round(c[1], 2), *np.round(c[0], 2), c[2]))
    runs = []
    for c in found:
        last = runs[-1] if runs else None
        if last and last[5] == c[5] and np.linalg.norm(last[1] - c[1]) < .01 and np.linalg.norm(last[0] - c[0]) < .01 \
                and abs(last[4] - c[4]) < .02 * c[4] and c[2] <= last[3] + .01:
            last[3] = max(last[3], c[3])
        else:
            runs.append(c)
    return runs


def crossing(a, b):
    """Where the axes of a and b pass closest: the point, its station on each, and the distance; None where parallel."""
    n = np.cross(a[1], b[1])
    size = n @ n
    if size < .03:
        return None
    gap = b[0] - a[0]
    s, t = np.cross(gap, b[1]) @ n / size, np.cross(gap, a[1]) @ n / size
    p, q = a[0] + s * a[1], b[0] + t * b[1]
    return (p + q) / 2, s, t, np.linalg.norm(p - q)


def place(c, station, reach):
    """Where a station lies on c: 'end', 'through', or None where c does not come that far."""
    if not c[2] - reach <= station <= c[3] + reach:
        return None
    return 'through' if c[2] + reach < station < c[3] - reach else 'end'


def between(c, a, b, point):
    """Whether c is a piece of a mitred elbow from a to b, whose axes cross at the point."""
    return c is not a and c is not b and abs(c[4] - a[4]) < EQUAL * a[4] and min(abs(c[1] @ a[1]), abs(c[1] @ b[1])) > .7 \
        and np.linalg.norm(c[0] + np.clip(point @ c[1], c[2], c[3]) * c[1] - point) < a[4]


def carried(lines, a, b, point):
    """Whether the wider of a and b goes on from the point in another direction (a ring header's next chord): b then stands on it."""
    wide = a if a[4] >= b[4] else b
    return any(c is not a and c is not b and abs(c[4] - wide[4]) < EQUAL * wide[4]
               and min(np.linalg.norm(c[0] + s * c[1] - point) for s in c[2:4]) < wide[4] for c in lines)


def findings(polygons):
    lines = cylinders(polygons)
    valves = np.array([v for p in polygons if p['m'] == 'VALVE_BODY' for v in np.array(p['v'], float).reshape(-1, 3)]).reshape(-1, 3)
    out = []
    for i, a in enumerate(lines):
        for b in lines[i + 1:]:
            met = crossing(a, b)
            small, large = min(a[4], b[4]), max(a[4], b[4])
            if met is None or met[3] > AXES * small:
                continue
            point, s, t, _ = met
            at = place(a, s, REACH * large), place(b, t, REACH * large)
            if None in at:
                continue
            equal = large - small < EQUAL * large
            if abs(a[1] @ b[1]) > TURN:
                continue
            kind = 'POINT' if at != ('end', 'end') and equal else 'CORNER' if at == ('end', 'end') and small > BRANCH * large else None
            if kind is None or equal and any(between(c, a, b, point) for c in lines) or any(c[4] > 1.03 * large and np.linalg.norm(np.cross(point - c[0], c[1])) < c[4] - .5 * large
                                   and c[2] - .01 <= point @ c[1] <= c[3] + .01 for c in lines):
                continue
            if kind == 'CORNER' and not equal and carried(lines, a, b, point):
                continue
            if len(valves) and np.linalg.norm(valves - point, axis=1).min() < 1.3 * large:
                continue
            if any(k == kind and np.linalg.norm(point - p) < large for k, p, *_ in out):
                continue
            out.append((kind, point, a, b))
    return out


def main():
    folder, scenes = pathlib.Path(sys.argv[1]), sys.argv[2:]
    count = 0
    for path in sorted(folder.glob('*.json')):
        if scenes and path.stem not in scenes or path.stem in ('manifest', 'instrument-assets'):
            continue
        for kind, p, a, b in findings(json.loads(path.read_text(encoding='utf-8')).get('polygons', [])):
            count += 1
            print(f'{path.stem} {kind} at ({p[0]:.2f}, {p[1]:.2f}, {p[2]:.2f}): {a[5]} {2 * a[4]:.3f} m and {b[5]} {2 * b[4]:.3f} m across')
    print(f'{count} findings')
    return count > 0


if __name__ == '__main__':
    sys.exit(main())
