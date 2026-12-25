# Real-equipment cues by family

These are the three to five features that make each family read as the real machine. They come from the owner's
reviews and fixes: the vacuum pump redraw, the prime mover review G1-G5, T1, E1-E6, and the chimney. Check a model
against its family's cues before you show it. Reuse the named parts.

## Rotating machinery

- **Centrifugal pump (OH2, BB2):** a volute casing with its suction at the end or side and its discharge on top; a
  bearing frame; a coupling under a guard; a baseplate on a plinth.
- **Liquid ring vacuum pump:** a short, fat ring housing between thick port heads, with the suction flange on top; a
  vertical separator vessel with a 2:1 head beside it, the discharge on its top; a seal-water stub; an outboard bearing
  on its pedestal. It must not read as another pump-plus-motor.
- **Dry screw vacuum pump:** a long finned or ribbed rotor casing, a gear end, a silencer on the discharge.
- **Motor (LV, TEFC):** fins along the frame, a fan cowl, feet and a terminal box. **Large motor:** an octagonal stator, a
  top-hat cooler, a terminal box on the side.
- **Generator (owner's references and words, 2026-12-01: "keep it round shaped", "a smooth transition from small to
  larger ones"):** always round, its parts growing with size. A genset alternator: a smooth frame, a large top terminal
  box with lid, covers and meters, louvred drive-end adaptor, round louvred grille on the non-drive end, cast feet,
  lifting eyes. Growing: from 5 MW the top box is an air-to-water cooler with water headers (its fans are on the rotor, inside), one box, to 80 MW four-pole and 200 MW two-pole, then the coolers are in the frame with their headers on its flank; the ends become ribbed end
  shields with the exciter's round housing; a sleeve bearing's oil drain; three feet a side. A two-pole machine above
  20 MW: a long stator on pedestal bearings, a cooler hood on top, a separate exciter. Above 300 MW, hydrogen-cooled: a
  smooth barrel, end housings and ribbed end shields, a gas panel, nothing on top. No black windows; no ribbed sprite
  over a whole machine.
- **Steam turbine:** a horizontally split casing with its bolted flange row; a steam chest with the trip-and-throttle valve
  and governor housing; the exhaust nozzle. **Large (tandem):** HP, MP and LP casings in a row, a crossover pipe above,
  and a double-flow LP visibly wider than the MP.
- **Gas turbine, industrial or aeroderivative package:** exposed on an open skid at every rating (owner, batch
  2026-11-21-gas-turbine-model: no enclosure); a filter house on the compressor end with filter rows (not a black face);
  an exhaust plenum box, a rectangular-to-round transition and a tall stack with an open dark top and a rim.
- **Gas turbine, heavy-duty frame:** an open casing with its horizontal joint flange; a ring of 8 to 14 combustor cans
  angled out round the middle; a narrower compressor in front; an exhaust diffuser widening into the plenum; the filter
  house on its own steel with an inlet duct (and silencer band) down to the inlet plenum; a stack about 2 to 3 times the
  package height.
- **Gas turbine with a steam coil (HRSG):** a coil casing taller than the turbine package; an expanding inlet duct from
  the exhaust; headers (or a drum) on top carrying WATER and STEAM; the stack rising from its far end.
- **Combustion engine, high-speed set (1500 rpm, 0.5 to 2 MW):** a compact skid with two inclined banks of beveled
  cylinder-head covers, a central exhaust jacket and an upright radiator at the free end. The turbocharger sits above
  the shaft end and terminates in an upward pipe connection.
- **Combustion engine, medium-speed set (500 to 750 rpm, 5 to 20 MW):** a longer skid, large crankcase doors and an
  upright end radiator with two large guarded fans stacked vertically. Supporting castings back the two inclined cylinder rows, with
  beveled head covers and a shared jacket between the banks. The 5 MW set has four cylinders per bank. The largest
  sets have two turbochargers feeding a common outlet.
- **Gearbox:** a split casing with fins and a breather; the input and output shafts at different heights or sides.

## Combustion and stacks

- **Chimney, steel stack:** slender (height about 20 to 30 times the diameter), stiffening rings, a platform near the
  top, an open top with a rim. **Brick or concrete:** tapered, with a corbelled cap and a steel liner showing at the top.
- **Elevated flare:** a tall slender stack with a tip and pilots, a knockout drum at its foot.
- **Fired heater:** a radiant box with burners underneath, a convection section above, a stack with a damper.

## Vessels and units

- **Drum:** 2:1 heads, saddles (horizontal) or a skirt (vertical), nozzles with flanges, a manway.
- **Column:** a skirt, platforms at the manways, caged ladders, a davit at the top.
- **Air cooler:** tube bundles on a steel frame, fans under rings, a plenum.
- **Cooling tower:** fan cells with fan stacks on top, or a hollow natural-draught shell; a basin.

## Finish ownership

| Surface | Finish source |
| --- | --- |
| Casing joints, casing flanges and end-cover rings | Paint or material of the adjacent equipment body. |
| Nozzle necks and the flanges at the piping connection | The connected line's primary finish on the neck and secondary finish on the terminal flange. Keep the authored neck finish when disconnected. Bare and disconnected terminal flanges use steel. |
| Exposed equipment pipe with one defined source port | That port's connected-line finish through the shared nozzle finish and reflection paths. Internal tubing, insulation and fittings shared by multiple ports keep their authored materials. |
| External connector boxes, doors, instrument junction covers, separate bolts and gaskets | Their assigned materials and textures. |
| Built-in motor enclosure covers | Dedicated body-tinted textures for the large motor cooler lid and casing panels and for the small motor terminal-box lid. The external cable connector retains its own finish. |

For a finish change, compare painted and bare or disconnected cases where the render path differs. Check the packaged sprite
and native reflection material when both draw the part. For a seam, compare the mating rings, normals and texture coordinates.

## Finishes that read wrong

| Looks wrong | Use instead |
| --- | --- |
| A flat black rectangle (it reads as a hole) | Louvre bars, filter rows, fins, a spoked fan grille |
| A squat fat cylinder as a stack (it reads as a silo) | A tall stack, a transition piece, an open dark top with a rim |
| A part floating with nothing under it | A duct, legs or steel down to what it feeds or stands on |
| A smooth tapered body (it reads as a tank) | A casing flange with bolts, sections of different diameter, appendages (cans, valves) |
| Every size drawn the same | Proportions and parts that change with the size class (high-speed and medium-speed, industrial and heavy-duty) |
| A ball or a bare intersection at a pipe corner | A bend: `ProcessUnit.line`, `elbow` |
| A pointed branch of the run's own bore | A tee body with a reducer on the branch where the bore changes: `ProcessUnit.tee` |
| Speckle that changes per texel on a casting (it reads as concrete) | Broad, faint variation under a paint finish |
| Cladding bands squeezed towards a dome's crown (they read as stripes) | A jacket whose texture follows the dome, as `Mesh.head` draws it |
| A bare head on a clad shell | `CLADDING` on both |
| A cable that passes its support and comes back slantwise | Round the shell at the support's station, then straight down it |
