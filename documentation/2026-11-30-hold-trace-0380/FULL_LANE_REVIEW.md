# Full lane on main 0.38.0 (30494c5ef), 2026-11-30

Owner, 2026-11-30: "run a full lane first before tracing". One run, read against the full lane of 2026-11-24
(`a8d8691b7`, `solute-t2-ab78eb/tmp/full-lane/head`). No fix, no trace. Labels: measured (M), read (R), computed (C).

## Expectations (written before the run)

- Tests: 0 failed in every class the 0.38.0 final lane ran (`408f9152b`, same code: 4,554 tests, 0 failed, R).
  About 5,300 tests in all with the 361 left-out methods (2026-11-24: 5,286, R). The three equipment failures of
  2026-11-24 are fixed since (R): expected to pass. A left-out method could fail: it has not run since 2026-11-24.
- chain-100 exact (max deviation 0). GameTests 141 of 141.
- Junction lines: 33; every integer counter identical to the 0.38.0 lane (`autocompact-700k-410f12/tmp/merge-lane/head/junction.txt`);
  `MIXED_GAS_COST` unchanged. Only the floating residual columns may differ.
- Campaign, 1000 seeds a line, factor 4, 3 s budget: refused 0 and harness exit 0 on every line. Clean counts near
  2026-11-24 (cold 995, bundled random 995, defaults 1000, coking 968), within a few seeds: three releases lie between.
  Cold 6 (E5, line search stalled) and coking 431 (E1-type) expected to hold again, as in the 0.38.0 lane; cold 431
  (class F, wall deadline) may hold or not: it is a budget hold and depends on the machine's load.

## Command

```bash
LANE_FULL=owner bash tools/merge-lane/lane.sh head --all > tmp/merge-lane/lane-console.log 2>&1
```

Output `tmp/merge-lane/head/` in the worktree `fouling-corrosion-wp6-materials-tab-439886` (branch
`claude/hold-trace-0380-ed35dd`). The worktree's earlier lane folder of 2026-11-16 moved to `tmp/merge-lane-1116/` first.

The lane ended (`== head lane done`) and ran every step. Nothing was skipped or started again. The one replay ran once afterwards, alone.

## Summary

1. **Four left-out tests failed** (M; all four are on `tools/merge-lane/left-out.txt`, so no lane has run them since 2026-11-24). Under the upkeep rule they leave the list; the list is not edited here:
   - `ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed` (GAS_TURBINE, "climbs from 0.0 to 16.08"), and
     `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe` (COMBUSTION_ENGINE, "min axis 0: 2"): the same messages as 2026-11-24. They were not fixed.
   - `CrossflowEquipmentTest.constructorCorpusKeepsBuiltAndDormantConfigurations`: it also failed on 2026-11-24, then on a missing
     `ExchangerBypass` constant. Now `designs-1.snbt` reads back with an extra `operatingPressure=0.0` that the expected record does not have.
   - `SharedSourceDepletionQualificationTest.excessivePumpRequestAllowsBoundedTransferOrAtomicRefusalAndControlTransfersMaterial`:
     new. "array contents differ at index [19], expected: <40.885900547935385> but was: <0.0>". It passed on 2026-11-24.
   No class that the 0.38.0 final lane ran failed. Every failure is in a method that lane left out (R, `left-out.txt` lines 26, 33, 162, 357).
2. Tests (M): 5,404 tests in 818 classes, 4 failed, 0 errors, 0 skipped. 2026-11-24: 5,286 tests in 797 classes, 3 failed (R).
   `test` 677 / 4,315 / 1 (C: `head/results` less the three gate folders); `holdGates` 15 / 140 / 0; `columnGates` 88 / 557 / 0;
   `equipmentGates` 38 / 392 / 3.
3. chain-100 (M): max deviation 0 for state/moles, temperature, phase fraction and flow. GameTests: 141 of 141 passed (M).
4. Junction lines (M): 33. Every integer counter and every float is identical to the 0.38.0 lane (`autocompact-700k-410f12`) and to
   2026-11-24. Only the time and allocation columns differ. `MIXED_GAS_COST newtonSolves=310` in all three (R).
   Printed lines: 83 of 304 shared classes differ (compare.mjs). The first ones read are log noise (locked `logs/*.log`, run ticks).
   Not read further.
5. Campaign (M; 1000 seeds a line, factor 4, 3 s budget). On every line the harness exited 0, `refused=0`, and no `CLOSURE` breach
   was reported (bound 1e-9; coking worst closure 3.415e-15):
   | line | clean 2026-11-24 | clean now | new holds | fixed | class moved |
   |---|---|---|---|---|---|
   | cold random | 995 | 992 | 6: 6 E5, 72 E5, 226 E6, 431 F, 473 E6, 514 E8 | 3: 65, 629, 919 | 0 |
   | bundled random | 995 | 997 | 2: 59 F, 678 F | 4: 47, 116, 579, 941 | 0 |
   | bundled defaults | 1000 | 1000 | 0 | 0 | 0 |
   | coking random | 968 | 990 | 3: 26 F, 397 E5, 707 E6 | 25 | 4: 246 E1->F, 279 E1->E5, 431 E1->E5, 908 E9->F |
   Coking was compared by hand: `compare.mjs` prints no coking line (a tool gap, reported here, not fixed).
   Counters, newtonSolves 2026-11-24 -> now (M): cold 347,577 -> 328,383; bundled random 119,039 -> 123,147;
   defaults 26,713 -> 26,775; coking 339,381 -> 397,548. Coking now runs more seeds to the end (990 clean against 968).
   Three releases lie between the two lanes (0.37.2 to 0.38.0), so a difference is between releases. No cause is stated.
6. The known holds of the 0.38.0 lane (M): cold 6 holds as before (E5, island 39, committed 2,021, "line search stalled at
   residual 1.00001e-9"). Cold 431 holds F on island 42 again, but at committed 4,985 (2,685 in the 0.38.0 lane and alone).
   Coking 431 holds E5 on island 40, committed 2,010, as in the 0.38.0 lane.
7. Watch seeds, 0.38.0 lane -> now, same code (M): 56 of 62 are the same. The 6 that differ changed only with the machine's load,
   and each is a class F hold on at least one side:
   cold 431 (F, committed 2,685 -> 4,985); bundled 59 (clean -> F); bundled 431 (F -> E6, same island 32 and tick 1,374);
   coking 118 (F -> clean); coking 157 (F -> clean); coking 246 (F island 37 committed 1,290 -> F island 59 committed 5,791).
   Held among the 62: 13 in the 0.37.3 lane, 15 in the 0.38.0 lane, 14 now (C).
8. The one replay (M; `tmp/merge-lane/replay.sh`: the lane's lines 49-50 with `--rerun` on the one filtered task, alone):
   the new F holds that are not cold 431, that is bundled 59 and 678 and coking 26.
   Bundled 59: clean alone. Bundled 678: holds again, F, island 32, committed 1,876, the same as in the 0.37.3 and 0.38.0 lanes.
   Coking 26: clean alone. The other F holds here (cold 431, coking 246 and 908) held on 2026-11-24 or were already replayed, so
   they were not replayed.
9. Watch list (`ab587ef43`): cold + 72, 226, 473, 514 and coking + 397, 707 join their lines. Coking 26 stays off because it was
   clean alone. Bundled 59 and 678 are already listed. The lines now hold 18 + 14 + 36 = 68 seeds, under 200.
   `left-out.txt` is not edited (point 1).
10. Not run: nothing. Test counts come from `tmp/merge-lane/head/results`. The `test` folder of `build/test-results` now holds the
    campaign's `HoldFuzzTest`, not the lane's `test` task.

## Held seeds per line

Status per lane: class, island (i) and committed tick (c), or clean. "not run" means the seed was not on that lane's watch list.
Lanes: 2026-11-24 full lane (`solute-t2-ab78eb/tmp/full-lane/head`), main's 0.37.3 lane (`engine-equipment-tweaks-1a734d`),
the 0.38.0 lane (`autocompact-700k-410f12`). Replay results are in point 8.

| line | seed | class | island | committed | watched | 2026-11-24 full | 0.37.3 lane | 0.38.0 lane | HELD line |
|---|---|---|---|---|---|---|---|---|---|
| cold-random | 6 | E5 | 39 | 2021 | yes | clean | clean | E5 i39 c2021 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 1.0000103106699854E-9; active-set pass=0; reasons={Newton  |
| cold-random | 72 | E5 | 33 | 1317 | no | clean | not run | not run | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 0.06762187750652629; active-set pass=2; reasons={Newton li |
| cold-random | 101 | E5 | 28 | 1265 | yes | E5 i28 c1265 | E5 i28 c1265 | E5 i28 c1265 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 1.5978426487044453E-9; active-set pass=0; reasons={Newton  |
| cold-random | 226 | E6 | 41 | 2704 | no | clean | not run | not run | status=HELD: Substep refinement exhausted: Newton iteration limit at residual 0.26397897132357223; active-set pass=0; reasons={Backward-Eule |
| cold-random | 431 | F | 42 | 4985 | yes | clean | clean | F i42 c2685 | status=HELD: wall deadline |
| cold-random | 473 | E6 | 33 | 2366 | no | clean | not run | not run | status=HELD: Substep refinement exhausted: Newton iteration limit at residual 2.5781004188430607; active-set pass=1; reasons={Backward-Euler |
| cold-random | 514 | E8 | 35 | 2416 | no | clean | not run | not run | status=HELD: Interval substep limit; no partial interval may commit: advanced=0.05998794185920475 of 0.8 s, accepted=928, rejected=96, reaso |
| cold-random | 803 | E5 | 40 | 2444 | yes | E5 i40 c2444 | E5 i40 c2444 | E5 i40 c2444 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 1.5297767775331588E-9; active-set pass=0; reasons={Newton  |
| bundled-random | 59 | F | 27 | 1509 | yes | clean | clean | clean | status=HELD: wall deadline |
| bundled-random | 431 | E6 | 32 | 1374 | yes | E6 i32 c1374 | F i32 c1374 | F i32 c1374 | status=HELD: Substep refinement exhausted: Newton iteration limit at residual 1.375340602924741E-7; active-set pass=0; reasons={Phase/device |
| bundled-random | 678 | F | 32 | 1876 | yes | clean | F i32 c1876 | F i32 c1876 | status=HELD: wall deadline |
| coking-random | 6 | E1 | 40 | 1701 | yes | E1 i40 c1701 | E1 i40 c1701 | E1 i40 c1701 | status=HELD: Newton iteration limit at residual 0.04657705248704162 |
| coking-random | 26 | F | 30 | 1012 | no | clean | not run | not run | status=HELD: wall deadline |
| coking-random | 246 | F | 59 | 5791 | yes | E1 i43 c1393 | F i37 c1290 | F i37 c1290 | status=HELD: wall deadline |
| coking-random | 279 | E5 | 42 | 2412 | yes | E1 i28 c2001 | E5 i42 c2412 | E5 i42 c2412 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 114.01496384244304; active-set pass=0; reasons={Newton ite |
| coking-random | 397 | E5 | 28 | 13257 | no | clean | not run | not run | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 1.6113131355793844; active-set pass=2; reasons={Singular N |
| coking-random | 431 | E5 | 40 | 2010 | yes | E1 i33 c1501 | F i40 c2010 | E5 i40 c2010 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 155.61712024457307; active-set pass=1; reasons={Newton ite |
| coking-random | 441 | E9 | 31 | 4828 | yes | E9 i31 c1601 | E9 i31 c4828 | E9 i31 c4828 | status=HELD: Substep refinement exhausted: Negative transport reconstruction; reasons={Negative transport reconstruction=20} |
| coking-random | 621 | E5 | 29 | 2079 | yes | E5 i29 c2079 | E5 i29 c2079 | E5 i29 c2079 | status=HELD: Substep refinement exhausted: Newton line search stalled at residual 83.79032795817015; active-set pass=0; reasons={Newton line |
| coking-random | 707 | E6 | 30 | 1060 | no | clean | not run | not run | status=HELD: Substep refinement exhausted: Newton iteration limit at residual 8.84010720533096E-6; active-set pass=0; reasons={Backward-Eule |
| coking-random | 908 | F | 39 | 3279 | yes | E9 i39 c3079 | F i39 c3279 | F i39 c3279 | status=HELD: wall deadline |


## Hold classes (the campaign's classifier, this lane)

| line | seeds | clean | refused | class | holds | smallest | HELD line of the smallest |
|---|---|---|---|---|---|---|---|
| cold-random | 1000 | 992 | 0 | E5 | 4 | 6 | tick=2023 island=39 committed=2021 class=e:new status=HELD: Substep refinement exhausted: Newton line search stalled at residual 1.0000103106699854E-9; active-set pass=0; |
| cold-random | 1000 | 992 | 0 | E6 | 2 | 226 | tick=2705 island=41 committed=2704 class=e:new status=HELD: Substep refinement exhausted: Newton iteration limit at residual 0.26397897132357223; active-set pass=0; reaso |
| cold-random | 1000 | 992 | 0 | E8 | 1 | 514 | tick=2421 island=35 committed=2416 class=e:new status=HELD: Interval substep limit; no partial interval may commit: advanced=0.05998794185920475 of 0.8 s, accepted=928, r |
| cold-random | 1000 | 992 | 0 | F | 1 | 431 | tick=5085 island=42 committed=4985 class=e:new status=HELD: wall deadline |
| bundled-random | 1000 | 997 | 0 | E6 | 1 | 431 | tick=1377 island=32 committed=1374 class=e:new status=HELD: Substep refinement exhausted: Newton iteration limit at residual 1.375340602924741E-7; active-set pass=0; reas |
| bundled-random | 1000 | 997 | 0 | F | 2 | 59 | tick=1573 island=27 committed=1509 class=e:new status=HELD: wall deadline |
| bundled-defaults | 1000 | 1000 | 0 | - | 0 | - | - |
| coking-random | 1000 | 990 | 0 | E1 | 1 | 6 | tick=1702 island=40 committed=1701 class=e:new status=HELD: Newton iteration limit at residual 0.04657705248704162 |
| coking-random | 1000 | 990 | 0 | E5 | 4 | 279 | tick=2512 island=42 committed=2412 class=e:new status=HELD: Substep refinement exhausted: Newton line search stalled at residual 114.01496384244304; active-set pass=0; re |
| coking-random | 1000 | 990 | 0 | E6 | 1 | 707 | tick=1069 island=30 committed=1060 class=e:new status=HELD: Substep refinement exhausted: Newton iteration limit at residual 8.84010720533096E-6; active-set pass=0; reaso |
| coking-random | 1000 | 990 | 0 | E9 | 1 | 441 | tick=4928 island=31 committed=4828 class=e:new status=HELD: Substep refinement exhausted: Negative transport reconstruction; reasons={Negative transport reconstruction=20 |
| coking-random | 1000 | 990 | 0 | F | 3 | 26 | tick=1035 island=30 committed=1012 class=e:new status=HELD: wall deadline |

## Failed tests

| task | class | method | on left-out.txt | 2026-11-24 | first message line |
|---|---|---|---|---|---|
| equipmentGates | `science.equipment.ProcessUnitTest` | `everyUnitsDecksAreWalkedAndLaddersClimbed` | yes (line 26) | failed, same message | `EquipmentShape[kind=GAS_TURBINE, diameter=7.0, ...] climbs from 0.0 to 16.080906994351242 ==> expected: <true> but was: <false>` |
| equipmentGates | `science.equipment.ProcessUnitTest` | `everyNozzleLeavesAFreeBlockForItsPipe` | yes (line 33) | failed, same message | `EquipmentShape[kind=COMBUSTION_ENGINE, diameter=4.0, ...] min axis 0: 2 ==> expected: <true> but was: <false>` |
| equipmentGates | `science.equipment.CrossflowEquipmentTest` | `constructorCorpusKeepsBuiltAndDormantConfigurations` | yes (line 357) | failed: `No enum constant ...EquipmentShape.ExchangerBypass...` | `src\test\resources\compat\constructor\designs-1.snbt ==> expected: <Design[...exchangerBypass=NONE]> but was: <Design[...exchangerBypass=NONE, operatingPressure=0.0]>` |
| test | `science.fluid.network.SharedSourceDepletionQualificationTest` | `excessivePumpRequestAllowsBoundedTransferOrAtomicRefusalAndControlTransfersMaterial` | yes (line 162) | passed | `array contents differ at index [19], expected: <40.885900547935385> but was: <0.0>` |

## Watch seeds in four runs

| line | seed | 2026-11-24 full | 0.37.3 lane | 0.38.0 lane | now |
|---|---|---|---|---|---|
| cold-random | 6 | clean | clean | E5 i39 c2021 | E5 i39 c2021 |
| cold-random | 65 | E5 i44 c2496 | E5 i44 c2496 | clean | clean |
| cold-random | 85 | clean | clean | clean | clean |
| cold-random | 101 | E5 i28 c1265 | E5 i28 c1265 | E5 i28 c1265 | E5 i28 c1265 |
| cold-random | 118 | clean | clean | clean | clean |
| cold-random | 181 | clean | clean | clean | clean |
| cold-random | 431 | clean | clean | F i42 c2685 | F i42 c4985 |
| cold-random | 589 | clean | clean | clean | clean |
| cold-random | 629 | E5 i42 c1861 | clean | clean | clean |
| cold-random | 743 | clean | clean | clean | clean |
| cold-random | 752 | clean | clean | clean | clean |
| cold-random | 803 | E5 i40 c2444 | E5 i40 c2444 | E5 i40 c2444 | E5 i40 c2444 |
| cold-random | 826 | clean | clean | clean | clean |
| cold-random | 919 | E5 i26 c3848 | clean | clean | clean |
| bundled-random | 12 | clean | clean | clean | clean |
| bundled-random | 47 | F i42 c1500 | clean | clean | clean |
| bundled-random | 59 | clean | clean | clean | F i27 c1509 |
| bundled-random | 116 | E7 i17 c963 | clean | clean | clean |
| bundled-random | 118 | clean | clean | clean | clean |
| bundled-random | 145 | clean | clean | clean | clean |
| bundled-random | 241 | clean | clean | clean | clean |
| bundled-random | 301 | clean | clean | clean | clean |
| bundled-random | 431 | E6 i32 c1374 | F i32 c1374 | F i32 c1374 | E6 i32 c1374 |
| bundled-random | 579 | F i37 c2931 | clean | clean | clean |
| bundled-random | 678 | clean | F i32 c1876 | F i32 c1876 | F i32 c1876 |
| bundled-random | 707 | clean | clean | clean | clean |
| bundled-random | 896 | clean | clean | clean | clean |
| bundled-random | 941 | E8 i26 c2358 | clean | clean | clean |
| coking-random | 4 | E1 i35 c2001 | clean | clean | clean |
| coking-random | 6 | E1 i40 c1701 | E1 i40 c1701 | E1 i40 c1701 | E1 i40 c1701 |
| coking-random | 15 | clean | clean | clean | clean |
| coking-random | 23 | E1 i21 c1301 | clean | clean | clean |
| coking-random | 48 | E1 i27 c1801 | clean | clean | clean |
| coking-random | 59 | E1 i29 c1601 | clean | clean | clean |
| coking-random | 77 | clean | clean | clean | clean |
| coking-random | 116 | E7 i17 c963 | clean | clean | clean |
| coking-random | 118 | E5 i45 c2380 | F i45 c2380 | F i45 c2380 | clean |
| coking-random | 157 | E1 i31 c601 | F i30 c493 | F i30 c493 | clean |
| coking-random | 246 | E1 i43 c1393 | F i37 c1290 | F i37 c1290 | F i59 c5791 |
| coking-random | 274 | E9 i30 c2228 | clean | clean | clean |
| coking-random | 279 | E1 i28 c2001 | E5 i42 c2412 | E5 i42 c2412 | E5 i42 c2412 |
| coking-random | 285 | E1 i30 c1901 | clean | clean | clean |
| coking-random | 400 | E1 i13 c1101 | clean | clean | clean |
| coking-random | 407 | E1 i27 c1335 | clean | clean | clean |
| coking-random | 431 | E1 i33 c1501 | F i40 c2010 | E5 i40 c2010 | E5 i40 c2010 |
| coking-random | 441 | E9 i31 c1601 | E9 i31 c4828 | E9 i31 c4828 | E9 i31 c4828 |
| coking-random | 504 | E1 i25 c1401 | clean | clean | clean |
| coking-random | 505 | F i47 c7947 | clean | clean | clean |
| coking-random | 509 | E1 i32 c1901 | clean | clean | clean |
| coking-random | 598 | E1 i22 c1101 | clean | clean | clean |
| coking-random | 621 | E5 i29 c2079 | E5 i29 c2079 | E5 i29 c2079 | E5 i29 c2079 |
| coking-random | 651 | E1 i36 c1101 | clean | clean | clean |
| coking-random | 678 | F i38 c2087 | clean | clean | clean |
| coking-random | 698 | F i45 c2529 | clean | clean | clean |
| coking-random | 711 | E1 i18 c1301 | clean | clean | clean |
| coking-random | 737 | E1 i47 c1901 | clean | clean | clean |
| coking-random | 738 | E1 i22 c1401 | clean | clean | clean |
| coking-random | 779 | E1 i31 c1101 | clean | clean | clean |
| coking-random | 818 | E1 i15 c1201 | clean | clean | clean |
| coking-random | 824 | E5 i40 c4657 | clean | clean | clean |
| coking-random | 844 | E1 i16 c1201 | clean | clean | clean |
| coking-random | 908 | E9 i39 c3079 | F i39 c3279 | F i39 c3279 | F i39 c3279 |

