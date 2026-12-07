# Sub-block router prototype

Prototype of the line router inside and across blocks, for `documentation/2026-12-07-cable-routing/SUBBLOCK_ROUTER_PLAN.md`.
Not mod code: it compiles against the mod's classes and is never on the mod's class path.

- `SubBlockRouter.java`: `connect` (one block between two face points: legs along x, y or z, quarter bends, every chain
  of at most four legs tried), `cost` (kept per relative position), `solve` (the face points of a run of blocks by least
  cost, exact), `evaluate`. `-Dbend=<diameters>` sets the standard bend radius (1.5), `-Dbox=false` lets a point leave
  the range between the centre and the end points.
- `Measure.java`: every pair of points of one block at four sizes; every equipment gland with every way out and next
  turn, scored for joints at the centre, the branch's carry rule, and the solved points with the far end fixed and free;
  lookups; routes of equal block cost.
- The scene `cable-route` of `tools/pipe-laying-renders` draws a run (`-Dcable=current|carried|solved`, `-Dfaces=`,
  `-Dfree=true`, `-Dsupply=true`, `-Du=`, `-Dv=`).

Run from the worktree root, after `compileJava` has filled `build/classes/java/main`:

```
javac -d tmp/cable-routing/proto -cp build/classes/java/main tools/subblock-router/SubBlockRouter.java tools/subblock-router/Measure.java tools/pipe-laying-renders/PipeLayingRender.java
java -Xshare:off -cp "tmp/cable-routing/proto;build/classes/java/main;build/resources/main" com.wormzjl.icheme.science.equipment.Measure
java -Xshare:off -Dcable=solved -Dfaces=0,5,5 -Dsupply=true -cp "tmp/cable-routing/proto;build/classes/java/main;build/resources/main" com.wormzjl.icheme.science.equipment.PipeLayingRender cable-route tmp/cable-routing/plan/down-east iso3
```

`Measure` compares against `ConduitGeometry.carried`, which exists only on the cable routing branch; when stage 1 removes
it, drop that form. Single-use: remove this folder when stage 1 is built (the plan names the port).

History: 2026-12-07 first form with slanted legs and any bend angle; rebuilt the same day with every leg on an axis
(owner).
