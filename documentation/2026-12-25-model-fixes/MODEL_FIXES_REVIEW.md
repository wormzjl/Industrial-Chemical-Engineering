# Model fixes: review

2026-12-25, against `c4ed27224` (0.44.12).

## Summary

All nine reports are fixed, and every kind was searched for the same faults. No nozzle, port or saved fact moved.

| Report | What was wrong | Now |
| --- | --- | --- |
| "PSA model need fixing" | Pointed branches, a ball at a corner, crude valves | Tee bodies, an elbow, bodied valves with flanges and bolts |
| "compressor texture looks like concrete" | Noise from texel to texel, and a bare-metal reflection | Soft enamel tone, reflected as paint. The same grain is gone from turbine, gearbox, valve and burner castings |
| "reactor top texture not in line with body" | A painted head on a clad shell | The jacket runs on over the head |
| "this is dumb, also lacks collision box" | A ball at the inlet's turn; lines under a size had no solid | A swept elbow with a tee for the hydrogen; every thin line collides |
| "don't need collision box they are blocking the way" | Handwheels and actuators were solid | Only the valve's body is solid |
| "psa has weird top texture" | Cladding bands squeezed towards the crown | The jacket's texture follows the dome |
| "Dumb corner on the reactor quench H2 inlet" | A bare corner | A long-radius bend |
| "this kind of dumb corners ... fix all you can find" | See the sweep | See the sweep |
| "glitching wires" | The exchanger's cable ran past its saddle to the shell's end and came back slantwise | Round the shell at the saddle, then straight down it to the case |

## The corner sweep

`tools/equipment-drawings/corners.py` finds a ball or bare corner and a pointed equal-bore branch in exported geometry. It
gave 554 lines at the start commit and gives 30 now. Those are the placed pipe tees of the exchanger bypass, and tight smooth
bends it cannot tell from corners (gas turbine fuel line, steam turbine trip line, the smallest vertical heater's ring).

- `LineGeometry.tube` gives each corner its own bend, 1.5 diameters or what the legs leave. It never draws a ball.
- `ProcessUnit.tee` is the kit's tee body. Header ends run past the last tee and are capped.
- Redrawn with them: purifier, air cooler, cabin heater, compressor, delayed coker, desalter, trickle and ebullated bed
  reactors, FCC converter, fluidized bed and grate boilers, pump flush lines, substation, turbo generator, relief and
  blanketing valves, outfall.

## The cable

The service case stands a bracket's depth off its saddle, so the plane through the case met no steel and the route fell back
to a search over the whole surface. The cable now takes the saddle's own station. The same fault was on small lying drums and
on shell boilers, and is fixed there. `InstrumentWiringTest.aLyingVesselsCableNeverCrossesItSlantwise` holds it.

## Results that moved

- Layout revisions, for changed collision cells: ADSORBER 3 to 4, SUBSTATION 1 to 2, FIXED_BED_GASIFIER 2 to 3. The recorded
  pipe places are the same in all nine rows. A placed one refreshes as after any layout revision.
- `pipe-reflections.csv`: the pipework facet counts of the twelve redrawn kinds.
- `ReflectionClassTest`: the compressor's two materials are paint. `ShapeRasterizerTest.aThinNeckIsSolid` is new.
- Polygons: mostly 4 % fewer to 10 % more. The purifier has 51 % more (7,054 to 10,654), nearly all valve flanges and bolts.

## Checks

- Every test `select` picked passes (`test` 727 classes, `holdGates` 18, `equipmentGates` 50, none of `columnGates`). After
  the compressor's header elbows were tightened, the 640 classes that change affects passed again. No final lane.
- `faults.py` over 62 changed scenes: no new slit or loose part. Its two new lines (an outfall's apron, the smallest
  compressor's base) are on faces that did not change.
- Renders of each report before and after, and of each redrawn joint. No client check.
