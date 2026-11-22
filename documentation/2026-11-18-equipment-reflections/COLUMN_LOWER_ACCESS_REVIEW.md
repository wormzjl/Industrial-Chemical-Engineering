# Column lower access

C-101 had two manway landings at 6 and 9 m above grade. Both were within the existing 9 m limit for one ladder flight. The column now shares the 9 m landing and manway between the sump and the low feed. The caged ladder runs to grade on the retained landing's existing diagonal. The upper landings remain at 16, 24 and 31 m.

The model combines two bottom manway landings when they are within half a normal climb of one another and the retained ladder reaches grade within the normal limit while clearing the process nozzles. The existing access plan still supplies all reservations for process nozzle placement. Separate landings remain when the longer climb would exceed either the climb limit or nozzle clearances.

The reference C-101 geometry is 7.5 m in diameter, with 40 trays, a tray-37 feed, a 4 m skirt and a 37 m layout height. In the replay its controller, data socket, 15 process nozzles and 1,134 interior cells matched before and after. Shell occupancy fell from 1,506 to 1,480 cells. Normal detail used 62,016 and then 59,588 solid triangles. Low detail used 33,298 and then 30,964.

The column layout revision rose from 1 to 2. A synthetic refresh with all nozzle pipe blocks present kept the column at its origin, removed 36 obsolete shell cells and added 10 ladder cells. The planner preserved foreign blocks placed at those new positions. On load the existing refresh invalidates checked assemblies. A previously running column stops and requires another assembly check and start.

The shaded previews are in `tmp/column-access/`. The dimensioned drawings in `tmp/equipment-drawings/column-access/` include the standard column, both diameter limits and C-101. They were reviewed from the isometric, +X and −Z views. The previews and refresh probe ran offline.

All 429 selected tests passed across 46 classes. The checks include the low-feed column regression, climb and deck collision, nozzle clearances, the layout table and saved-shape compatibility.
