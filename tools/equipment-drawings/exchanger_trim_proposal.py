"""Render two-valve exchanger layouts and their four pipe-tool attachment faces."""
import argparse
import json
import os
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from rendering import camera_basis, render


NAVY = "#17303f"
MUTED = "#536876"
RULE = "#d9e3e7"
TUBE = "#267781"
SHELL = "#955321"
PIPE = "ARGB_9baeb9"
STEEL = "ARGB_6e818b"
PLATE = "ARGB_7b8b97"
UP = np.array([0., 1., 0.])


@dataclass(frozen=True)
class Port:
    role: str
    face: tuple
    outward: tuple
    flange: bool

    @property
    def tag(self):
        return {"TUBE_INLET": "T1", "TUBE_OUTLET": "T2", "SHELL_INLET": "S1", "SHELL_OUTLET": "S2"}[self.role]

    @property
    def colour(self):
        return TUBE if self.role.startswith("TUBE") else SHELL

    @property
    def adjacent(self):
        return tuple(int(value) for value in np.floor(np.array(self.face) + .5 * np.array(self.outward)))

    @property
    def direction(self):
        return {(0, -1, 0): "Down", (0, 1, 0): "Up", (0, 0, -1): "North", (0, 0, 1): "South",
                (-1, 0, 0): "West", (1, 0, 0): "East"}[self.outward]

    @property
    def inlet(self):
        return self.role.endswith("_INLET")

    @property
    def flow_direction(self):
        return tuple(-axis for axis in self.outward) if self.inlet else self.outward


def native(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    return data, [(np.array(p["v"]).reshape(-1, 3), p["m"]) for p in data["polygons"]]


def across(direction):
    ref = UP if abs(direction[1]) < .8 else np.array([1., 0., 0.])
    normal = np.cross(direction, ref)
    return normal / np.linalg.norm(normal)


def sweep(points, radius, material=PIPE):
    points = np.array(points, dtype=float)
    angles = np.arange(20) * (2 * np.pi / 20)
    rings = []
    u = None
    for index, point in enumerate(points):
        direction = points[min(index + 1, len(points) - 1)] - points[max(index - 1, 0)]
        direction /= np.linalg.norm(direction)
        u = across(direction) if u is None else u - (u @ direction) * direction
        u /= np.linalg.norm(u)
        v = np.cross(direction, u)
        rings.append(point + radius * (np.cos(angles[:, None]) * u + np.sin(angles[:, None]) * v))
    quads = []
    for near, far in zip(rings, rings[1:]):
        for index in range(len(angles)):
            next_index = (index + 1) % len(angles)
            quads.append((np.array([near[index], near[next_index], far[next_index], far[index]]), material))
    return quads


def run(points, radius):
    points = np.array(points, dtype=float)
    rounded = [points[0]]
    for before, corner, after in zip(points, points[1:], points[2:]):
        incoming, outgoing = corner - before, after - corner
        approach, departure = np.linalg.norm(incoming), np.linalg.norm(outgoing)
        incoming, outgoing = incoming / approach, outgoing / departure
        if incoming @ outgoing > .999:
            continue
        assert abs(incoming @ outgoing) < 1e-8, (before, corner, after)
        curve = min(.39, .47 * approach, .47 * departure)
        a = corner - curve * incoming
        centre = a + curve * outgoing
        for angle in np.linspace(0, np.pi / 2, 9):
            rounded.append(centre - curve * outgoing * np.cos(angle) + curve * incoming * np.sin(angle))
    rounded.append(points[-1])
    return sweep(rounded, radius)


def ring(point, axis, inner, outer):
    point, axis = np.array(point), np.array(axis)
    u = across(axis)
    v = np.cross(axis, u)
    angles = np.arange(20) * (2 * np.pi / 20)
    circle = np.cos(angles[:, None]) * u + np.sin(angles[:, None]) * v
    inside, outside = point + inner * circle, point + outer * circle
    return [(np.array([inside[i - 1], outside[i - 1], outside[i], inside[i]]), PLATE) for i in range(len(angles))]


def flange(point, axis, radius):
    face, axis = np.array(point), np.array(axis)
    back = face - .095 * axis
    outer = radius * 1.55
    polygons = sweep([back, face], outer, PLATE)
    polygons += sweep([back, face], radius * .8, "OPENING")
    return polygons + ring(face, axis, radius * .8, outer) + ring(back, axis, radius * .8, outer)


def box(low, high, material):
    x, y, z = low
    x1, y1, z1 = high
    p = np.array([(x, y, z), (x1, y, z), (x1, y1, z), (x, y1, z),
                  (x, y, z1), (x1, y, z1), (x1, y1, z1), (x, y1, z1)])
    return [(p[list(face)], material) for face in
            [(0, 1, 2, 3), (4, 5, 6, 7), (0, 4, 7, 3), (1, 5, 6, 2), (0, 1, 5, 4), (3, 2, 6, 7)]]


def stand(point, radius):
    x, y, z = point
    return (box((x-.1, 0, z-.1), (x+.1, y-radius+.035, z+.1), STEEL)
            + box((x-.23, 0, z-.23), (x+.23, .09, z+.23), STEEL))


def valve(model, place, direction, radius):
    axis = np.array(direction)
    transform = np.array([axis, UP, np.cross(axis, UP)])
    diameter_scale = radius / .0825
    return [(((vertices - .5) * [1, diameter_scale, diameter_scale]) @ transform + place, material)
            for vertices, material in model]


def layout(data, fitted):
    ports = {p["role"]: Port(p["role"], tuple(p["face"]), tuple(p["normal"]), False)
             for p in data["processPorts"]}
    inlet, outlet = (ports[f"{fitted}_{end}"].face for end in ("INLET", "OUTLET"))
    ex, _, in_z = inlet
    _, _, out_z = outlet
    crossflow = abs(in_z - out_z) < 1
    if fitted == "TUBE":
        split, mix = (4.5, .5, in_z), (4.5, .5, in_z + 5)
        feed, product = (4.5, .5, 0), (4.5, .5, mix[2] + 1.5)
        feed_run = [split, (ex, .5, in_z), inlet]
        product_run = [outlet, (ex, outlet[1]+.5, out_z), (3.5, outlet[1]+.5, out_z),
                       (3.5, outlet[1]+.5, mix[2]), (3.5, .5, mix[2]), mix]
        through_valve = ((3.5, .5, in_z), (-1, 0, 0))
        bypass_valve = ((4.5, .5, in_z + 3), (0, 0, 1))
        feed_face, product_face = (0, 0, -1), (0, 0, 1)
        stands = [(4.5, .5, .5), (3.5, .5, in_z), (4.5, .5, in_z + 3), (4.5, .5, mix[2] + .9),
                  (3.5, outlet[1]+.5, mix[2] - .85)]
        eye = [1, .67, -.58]
    else:
        split = (-2.5, .5, in_z)
        mix = (-2.5, .5, in_z - 5 if crossflow else out_z)
        feed, product = (-2.5, .5, in_z + 1.5), (-2.5, .5, mix[2] - 1.5)
        feed_run = [split, (-.5, .5, in_z), (-.5, inlet[1]+.6, in_z),
                    (ex, inlet[1]+.6, in_z), inlet]
        product_run = ([outlet, (ex, .5, out_z), (.5, .5, out_z), (.5, .5, mix[2]), mix]
                       if crossflow else [outlet, (ex, .5, out_z), mix])
        through_valve = ((-1.5, .5, in_z), (1, 0, 0))
        bypass_valve = ((-2.5, .5, in_z - 3), (0, 0, -1))
        feed_face, product_face = (0, 0, 1), (0, 0, -1)
        stands = [(-2.5, .5, in_z + .9), (-1.5, .5, in_z),
                  (-2.5, .5, in_z - 3), (-2.5, .5, mix[2] - .9)]
        eye = [-1, .70, .77]
    ports[f"{fitted}_INLET"] = Port(f"{fitted}_INLET", feed, feed_face, True)
    ports[f"{fitted}_OUTLET"] = Port(f"{fitted}_OUTLET", product, product_face, True)
    return ports, [[feed, split, mix, product], feed_run, product_run], (through_valve, bypass_valve), stands, eye


def designed_pipes(paths, valves, stands, ports, model):
    # Each valve replaces its local straight metre so the casting and flanges remain exposed.
    radius = .162
    polygons = []
    for path, (centre, facing) in zip(paths[:2], (valves[1], valves[0])):
        centre, facing = np.array(centre), np.array(facing)
        before, after = centre - .5 * facing, centre + .5 * facing
        axis = np.argmax(np.abs(facing))
        for index, (a, b) in enumerate(zip(path, path[1:])):
            a, b = np.array(a), np.array(b)
            if np.allclose(np.delete(a, axis), np.delete(centre, axis)) and np.allclose(
                    np.delete(b, axis), np.delete(centre, axis)) and ((centre-a) @ facing) > .51 and ((b-centre) @ facing) > .51:
                polygons += run([*path[:index+1], before], radius)
                polygons += run([after, *path[index+1:]], radius)
                polygons += valve(model, centre, facing, radius)
                break
        else:
            raise ValueError(f"Valve has no straight span at {centre}")
    polygons += run(paths[2], radius)
    for port in ports.values():
        if port.flange:
            polygons += flange(port.face, port.outward, radius)
    for point in stands:
        polygons += stand(point, radius)
    return polygons


def font(size, bold=False):
    filename = "segoeuib.ttf" if bold else "segoeui.ttf"
    path = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts" / filename
    return ImageFont.truetype(str(path), size) if path.is_file() else ImageFont.load_default(size=size)


def tag(draw, centre, text, fill, size=18):
    at = np.array(centre)
    width = 2 * size + 7 if len(text) > 2 else 2 * size
    draw.rounded_rectangle([tuple(at - [width/2, 15]), tuple(at + [width/2, 15])], 5, fill=fill)
    draw.text(tuple(at), text, font=font(size, True), fill="white", anchor="mm")


def arrow(draw, start, end, colour, width=3, head=9, outline=None):
    start, end = np.array(start, dtype=float), np.array(end, dtype=float)
    direction = end - start
    direction /= np.linalg.norm(direction)
    normal = np.array([-direction[1], direction[0]])
    neck = end - direction*head
    tail, wing = normal*(width/2), normal*(head/2)
    points = (start+tail, neck+tail, neck+wing, end, neck-wing, neck-tail, start-tail)
    draw.polygon([tuple(point) for point in points], fill=colour, outline=outline, width=2 if outline else 1)


def flow_diagram(draw, fitted):
    x, y = 1098, 642
    side = TUBE if fitted == "TUBE" else SHELL
    tag(draw, (x+15, y+39), "T1" if fitted == "TUBE" else "S1", side)
    tag(draw, (x+413, y+39), "T2" if fitted == "TUBE" else "S2", side)
    draw.line([(x+34, y+39), (x+73, y+39), (x+73, y+6), (x+358, y+6),
               (x+358, y+39), (x+73, y+39), (x+73, y+74), (x+358, y+74), (x+358, y+39)],
              fill=side, width=3)
    # Erase the centre run: the two branches alone connect the tees.
    draw.rectangle((x+79, y+34, x+353, y+44), fill="white")
    arrow(draw, (x+35, y+39), (x+70, y+39), side)
    arrow(draw, (x+360, y+39), (x+394, y+39), side)
    for valve_x, valve_y in ((x+146, y+6), (x+146, y+74)):
        draw.polygon([(valve_x-10, valve_y-7), (valve_x+10, valve_y+7),
                      (valve_x+10, valve_y-7), (valve_x-10, valve_y+7)], fill=side)
    draw.rounded_rectangle((x+219, y-9, x+315, y+21), 5, fill="#e6edf0", outline=RULE)
    draw.text((x+267, y+6), "Exchanger", font=font(15, True), fill=NAVY, anchor="mm")
    draw.text((x+237, y+58), "Bypass", font=font(15), fill=MUTED, anchor="mm")
    draw.text((x+358, y+103), "Mixed outlet T", font=font(14), fill=MUTED, anchor="mm")


def draw_sheet(data, native_mesh, valve_mesh, fitted, out):
    installed = "plantConnections" in data
    if installed:
        ports = {p["role"]: Port(p["role"], tuple(p["face"]), tuple(p["outward"]), p["role"].startswith(fitted))
                 for p in data["plantConnections"]}
        valve_centres = {v["id"]: np.array([v["cell"][axis] + .5 for axis in ("x", "y", "z")])
                         for v in data["trimValves"]}
        eye = [1, .67, -.58] if fitted == "TUBE" else [-1, .70, .77]
        polys = native_mesh
    else:
        ports, paths, valves, stands, eye = layout(data, fitted)
        polys = native_mesh + designed_pipes(paths, valves, stands, ports, valve_mesh)
        valve_centres = dict(zip(("CV1", "CV2"), (centre for centre, _ in valves)))
    basis = camera_basis(eye)
    projected = np.concatenate([p @ basis.T for p, _ in polys])[:, :2]
    low, high = projected.min(axis=0), projected.max(axis=0)
    bounds = (low - .34, high + .34)
    asset = out / f".{out.name}-{data['id'].lower()}-{fitted.lower()}.png"
    span = bounds[1] - bounds[0]
    pixels = int(max(span) * min(910/span[0], 582/span[1]))
    render(polys, basis, bounds, asset, pixels)
    with Image.open(asset) as source:
        view = source.copy()
    asset.unlink()
    sheet = Image.new("RGB", (1580, 852), "white")
    draw = ImageDraw.Draw(sheet)
    draw.rectangle((0, 0, 1580, 117), fill=NAVY)
    crossflow = "CROSSFLOW" in data["id"]
    title = f"{fitted.title()}-side bypass" + (" · Crossflow" if crossflow else "")
    profile = "NATIVE GEOMETRY" if installed else "DESIGN PROPOSAL"
    draw.text((40, 23), f"SHELL-AND-TUBE EXCHANGER  /  {profile}", font=font(16, True), fill="#a2c8d5")
    draw.text((40, 46), title, font=font(40, True), fill="white")
    draw.text((41, 134), "Two control valves on one circuit", font=font(21, True), fill=NAVY)
    draw.text((41, 162), "Rings mark the connection. Arrows show flow.", font=font(17), fill=MUTED)

    left, top = int(547 - view.width/2), int(492 - view.height/2)
    sheet.paste(view, (left, top))
    scale = pixels / max(span)

    def point(where):
        u, v = (np.array(where) @ basis.T)[:2] - bounds[0]
        return np.array([left + u*scale, top + view.height - v*scale])

    label_shifts = {
        "TUBE": {"T1": (48, -17), "T2": (-32, 39), "S1": (69, -15), "S2": (-72, 22)},
        "SHELL": {"T1": (69, 29), "T2": (59, -19), "S1": (53, -17), "S2": (-29, 35)},
    }
    for port in ports.values():
        at = point(port.face)
        normal = (np.array(port.outward) @ basis.T)[:2] * [1, -1]
        normal /= np.linalg.norm(normal)
        anchor = at + label_shifts[fitted][port.tag]
        draw.line([tuple(at), tuple(anchor)], fill=port.colour, width=2)
        inner, outer = at + normal*9, at + normal*(42 if port.outward[1] else 54)
        start, end = (outer, inner) if port.inlet else (inner, outer)
        arrow(draw, start, end, port.colour, width=10, head=18, outline="white")
        draw.ellipse([tuple(at-9), tuple(at+9)], fill="white", outline=port.colour, width=4)
        tag(draw, anchor, port.tag, port.colour)

    for identifier, centre in valve_centres.items():
        at = point(np.array(centre) + UP * 1.02)
        shift = np.array([35, -40]) if identifier == "CV1" else np.array([-13, -50])
        draw.line([tuple(at), tuple(at + shift)], fill=NAVY, width=2)
        tag(draw, at + shift, identifier, NAVY, 16)

    draw.line((1058, 147, 1058, 801), fill=RULE, width=2)
    draw.text((1093, 151), "Plant connections", font=font(27, True), fill=NAVY)
    draw.text((1093, 188), "Face and first pipe cell (local X, Y, Z)", font=font(16), fill=MUTED)
    for index, port in enumerate(ports.values()):
        y = 227 + index*67
        tag(draw, (1113, y+13), port.tag, port.colour)
        draw.text((1150, y-3), port.role.replace("_", " ").capitalize(), font=font(19, True), fill=NAVY)
        location = "Station flange" if port.flange else "Equipment nozzle"
        coordinate = ", ".join(map(str, port.adjacent))
        draw.text((1150, y+22), f"{location} · {port.direction.lower()} · ({coordinate})", font=font(16), fill=MUTED)
        draw.line((1094, y+50, 1535, y+50), fill=RULE)
    draw.text((1093, 503), "CV1  Exchanger leg", font=font(18, True), fill=NAVY)
    draw.text((1093, 533), "CV2  Bypass leg", font=font(18, True), fill=NAVY)
    draw.text((1093, 587), "Fitted circuit", font=font(20, True), fill=NAVY)
    flow_diagram(draw, fitted)
    draw.line((40, 800, 1536, 800), fill=RULE)
    reference = data["parameters"]
    dimensions = f"{reference['size']:g} m shell × {reference['length']:g} m length · {reference['support']:g} m saddle setting"
    draw.text((40, 817), dimensions, font=font(15), fill=MUTED)
    draw.text((1536, 817), "North-facing example   ·   Horizontal faces rotate with equipment heading",
              font=font(15), fill=MUTED, anchor="ra")
    name = f"{fitted.lower()}-side" + ("-crossflow" if crossflow else "")
    sheet.save(out / f"hx-bypass-{name}.png")
    return {port.tag: dict(role=port.role, face=port.face, outward=port.outward,
                           flowDirection=port.flow_direction, firstPipeCell=port.adjacent)
            for port in ports.values()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--geometry", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--installed", action="store_true", help="Use the paired station model and contact data from the native export.")
    args = parser.parse_args()
    args.output_dir.mkdir(parents=True, exist_ok=True)
    if args.installed:
        scenes = (("EXCHANGER_TUBE_PAIRED", "TUBE"), ("EXCHANGER_SHELL_PAIRED", "SHELL"),
                  ("EXCHANGER_CROSSFLOW_PAIRED", "SHELL"))
        valve_mesh = None
    else:
        scenes = (("EXCHANGER_STANDARD", "TUBE"), ("EXCHANGER_STANDARD", "SHELL"), ("EXCHANGER_CROSSFLOW", "SHELL"))
        _, valve_mesh = native(args.geometry / "CONTROL_VALVE.json")
    schedule = {}
    for scene, side in scenes:
        data, mesh = native(args.geometry / f"{scene}.json")
        schedule[f"{scene.removeprefix('EXCHANGER_')}_{side}"] = draw_sheet(data, mesh, valve_mesh, side, args.output_dir)
    (args.output_dir / "plant-connections.json").write_text(json.dumps(schedule, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
