# Pump, desalter and motor model joints

## OH2 pump

The bearing face should close around the rotating shaft inside the windowed bracket. The old mesh drew only a narrow ring facing away from the bracket, which exposed the inside of the housing. The face now meets the bracket on its angular grid and reaches under the shaft flats. At the other end, the bracket and seal chamber seat against the actual recessed cover face. The seal-pot and flush tubes extend into the gland.

The mesh inspection covered 50, 125 and 400 mm OH2 pumps at Normal, Low and Fine detail. On each model, all sampled points around the shaft found the bearing face and both casing-side parts reached the cover. The 125 mm Normal preview added 12 casting facets for the closed shoulder.

## Desalter and motor conduit

The built-in steel conduit used a separate prism for each straight leg. Every end extended by its radius to try to fill the corner, leaving a protruding tube edge. The desalter transformer feed and the motor service-case feed share the fitted conduit mesher for their sharp bends. The desalter retains its shell-wrap sections and carries the main straight through the first transformer's tee.

The occupied-cell comparison matched the previous layouts for all 189 buildable desalter diameter and length pairs, and for 540 motor variants across 60 ratings with speed, support and heading variations. The offline comparisons use production geometry at the pump, desalter and motor joints.

The desalter and motor service conduits use the selected warm bronze finish. The color is fixed on the conduit and the texture generator supplies both the standard sprite and its shader maps.

The 2 × 6 m, 4.5 × 11 m and 5 × 32 m desalter feeds have 180, 180 and 186 conduit facets, compared with 108, 108 and 120 before. The 22 kW and 500 kW motor feeds have 132 and 168 facets, compared with 24 and 30 before. The focused model gates and the final service and texture checks passed. The reference export covered seven models at isometric, +X and −Z views.

## Large motor terminal entry

The large motor kept the conduit endpoint after the removal of its original terminal box. The point sat about 101 mm outside the 500 kW casing. A compact 120 mm square entry now touches the casing and encloses the existing conduit endpoint. The entry uses a muted bare-steel finish with the warm bronze conduit. Comparison against 540 motor builds matched the previous layout and cell counts. Offline views show the connection on the 500 kW and 5.6 MW frames.

## Motor enclosure textures

The large motor's cooler has a dedicated ribbed lid and folded casing panels. Each face uses a single fitted sprite. The small motor's terminal-box lid has a gasket seam and recessed corner screws. These finishes take the motor's body paint and have baked and LabPBR variants.

The texture, paint and layout checks passed all 15 cases. We inspected the isometric, +X and −Z reference views and painted renders at 0.75 kW, 250 kW, 450 kW, 5.6 MW and 20 MW. The existing layout baselines still match.
