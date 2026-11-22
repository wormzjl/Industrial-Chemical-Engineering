# Air cooler nozzle and pipe review

The inlet neck used to start 30 mm below the crown of the round supply manifold. Its flat end could stand clear of the curved sides. A connected pipe could also make that end wider than the manifold or the single bay's header box. The rear outlet had the same joint under its collector.

Both connections now use a reducer with a fixed equipment-side diameter. Its base ring sits on the axis of the round manifold or stub, or 30 mm inside the single bay's flat header. The flange still takes the connected pipe's size. The manifolds, header branches, series crossovers and their fittings use the existing pipe-run exclusion from the equipment reflection pass.

## Verification

- Compared the five previous drawing scenes. All ten process flange centres, port cells, outward directions and default diameters matched. The change added eight pipe polygons per single-bundle scene and sixteen per multi-bundle scene. The counts for every other material matched.
- The two new regressions exercise the actual chunk nozzle mesh at default, 0.125 m and maximum connected diameter on single and two-by-two banks, and both render profiles' reflection inputs. Low detail draws the small fasteners as bolt faces.
- Seven selected classes passed, totalling 108 tests across the air cooler, reflection mesh, layout golden table, shape compatibility, rasterizer, process unit and port markings.
- Inspected seven native model scenes in isometric, side and front views, with a close-up of the manifold joint. The maximum-pipe scene uses the game's quantized 0.796875 m outside diameter. The images are software renders.

## Data and power connections

Both cable entries are 0.50 m above grade on the front corner legs. The FE socket faces out from the leg that owns the energy capability. The data socket faces outward on the opposite leg. Each box sits behind its post, keeping the connector and cable approach clear. Existing wired endpoints use the saved mounting face under the cable system's remount rule.

- All 109 tests in the six selected equipment classes passed. The paired-connector regression checks both cable approach cells across six widths, single and two-by-two banks, and all four headings.
- Compared the old and new cabinet footprints on 120 configurations spanning ten widths, one through six parallel bays, and single short or four long bays in series. Every cell occupied by one cabinet layout alone was already occupied by the equipment body.
- Inspected seven isometric, front and side drawing sets and both example cables in close-up. All fourteen process port records matched the previous drawings. Each scene gained six cover polygons and lost eighteen case polygons including the old brackets. The two 3 m wide single-bay scenes also lost 32 polygons in the cell-split connector drawings.
