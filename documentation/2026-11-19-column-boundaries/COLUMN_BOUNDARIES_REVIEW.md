# Column boundary invalidation

A check used to index every pipe and nozzle the walker inspected while looking for the end of a line. The edit hook also treated adjacency alone as a new branch. Removing an off-gas pipe on the plant side of its valve could therefore clear a complete report and stop the column.

The structural watch now ends at each feed, steam or product boundary valve. The matcher keeps internal pipes and fittings, the walker saves the consulted nozzles of assembly members, and the edit and reload paths compare the inward connection and the valve body. A branch must connect on both faces. The fluid network continues to handle changes to external connectivity and supply. A manual Check parts still diagnoses open ends under its existing rules.

The focused tests cover feed and product direction, exterior tees beyond a parallel kettle merge, internal pipes and openings, saved indexes, and selective rebuilding of older column reports. The headless server regression validates an assembled column, removes and reconnects the pipe immediately beyond its off-gas valve, and removes the pipe immediately inside it. The expected statuses are COMPLETE, COMPLETE and NOT_VALIDATED.

All 44 focused tests passed across the five selected assembly classes. The final headless server run passed all 136 required tests in the fluid GameTest namespace, including the three-step off-gas regression.
