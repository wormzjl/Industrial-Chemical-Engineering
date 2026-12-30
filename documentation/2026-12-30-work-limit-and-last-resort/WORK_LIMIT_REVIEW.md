# Package A: a job is cut off by counted work

2026-12-30, from `eca849f8a`.

## A0: what a job's work is counted in

The 29 cases of the replay set, each solved alone on an idle machine (AMD Ryzen 7 9700X) after all had run once; three runs, the median taken (`cases.sh time`, `work-fit.mjs`). Largest against least of the three runs: at most 18 %, mostly under 10 %.

**The counters `SolverDiagnostics` had do not do it.** The best sums of them, weights not negative, by their worst case:

| Counters | Best sum | Worst case off by |
|---|---|---|
| 1 | columns factored | 80 % |
| 1 | state calls alone | 90 % |
| 2 | factorizations, declared Jacobian entries | 58 % |
| 3 | flash calls, factor storages, Jacobian non-zeros | 48 % |

A state call takes 2.8 µs in one case and 53 µs in another. A profile of five cases names the two costs nothing counted: the laws the pressure and flow model evaluates (two thirds of bottoms-pump-starts) and the equation of state inside flashes (half of diesel-loop-stands).

**With both counted, three counters do it, to 25 %:**

    work = laws of the model + compounds in the equation of state + 40 x tangent phases

- **Laws of the model:** one connection's flow residual at one flow and one pair of pressures (`PressureFlowModel`).
- **Compounds in the equation of state:** for each evaluation of the cubic kernel, the compounds it runs over. Work whose result is kept for later is left out (below).
- **Tangent phases:** the phases of perturbed Jacobian columns taken from a tangent, a measure of the Jacobian and the factorization behind it (`jacobianTangentPhases`).

One unit is 98 ns on this machine, so **45 s is 458 million units; the limit is 450 million**. The free fit gives 99, 98 and 3,900 ns; the round weights cost nothing. Six of the seven hard cases, the long ones, take up to 25 % more time than the sum says, so a large plant's job runs for 45 to 57 s here before it is cut.

**The same on every run.** The kernel's count first differed by up to 5 % between two runs of one case. The cause is results kept from one use to the next: the exponent of a pump's suction is kept in 16 places chosen by the state's address in memory, and a junction's density table, a stream's heat curve and a suction's release pressure are kept for as long as their state lives, across jobs and islands. Whether a job finds them depends on what ran before it. The work inside them is therefore not counted. The three counts are then equal in two runs of all 29 cases, in opposite order and with different heaps, and in a process's first and second solve of each.

| Case | Time, ms (least to most) | Laws of the model | Compounds in the kernel | Tangent phases | Predicted, ms | Off |
|---|---|---|---|---|---|---|
| bottoms-pump-outruns | 499.8 (499.2 to 509.1) | 3803538 | 537784 | 9777 | 465.1 | -7 % |
| bottoms-pump-starts | 4861.2 (4841.5 to 5076.1) | 45150174 | 6982211 | 71628 | 5405.6 | 11 % |
| cracker-loop-oils-come | 463.1 (448.1 to 512.8) | 0 | 1790750 | 43141 | 345.6 | -25 % |
| cracker-loop-start | 664.1 (650.0 to 756.0) | 0 | 2832816 | 80932 | 596.6 | -10 % |
| diesel-loop-stands | 264.4 (252.2 to 280.2) | 0 | 1764922 | 18320 | 245.5 | -7 % |
| exchanger-valve-first-oil | 576.5 (568.9 to 593.5) | 0 | 2323860 | 74787 | 522.4 | -9 % |
| first-fill-of-nothing | 162.5 (156.7 to 167.7) | 0 | 738712 | 16653 | 138.1 | -15 % |
| header-in-balance | 672.7 (661.4 to 703.4) | 0 | 688013 | 132336 | 587.9 | -13 % |
| header-outlet-asks-less | 21.0 (20.5 to 21.7) | 0 | 102247 | 1666 | 16.6 | -21 % |
| header-spillback-opens | 268.1 (265.4 to 273.9) | 2217825 | 194744 | 5253 | 257.8 | -4 % |
| hydrogen-network-late | 1207.8 (1171.2 to 1244.6) | 0 | 3608290 | 195359 | 1122.7 | -7 % |
| makeup-ring-old-gas | 125.2 (123.5 to 132.7) | 0 | 505278 | 15696 | 111.4 | -11 % |
| residue-loop-fills | 162.7 (162.4 to 176.8) | 0 | 598923 | 25760 | 160.1 | -2 % |
| residue-loop-gas | 1463.0 (1421.3 to 1525.3) | 0 | 7932209 | 150476 | 1371.3 | -6 % |
| residue-loop-oils-come | 319.2 (313.5 to 332.7) | 0 | 2178089 | 23398 | 306.1 | -4 % |
| rich-solvent-drum | 67.0 (66.4 to 71.1) | 0 | 505203 | 2830 | 60.8 | -9 % |
| siphon-breaks | 382.4 (374.3 to 394.4) | 0 | 2153541 | 27523 | 319.9 | -16 % |
| sour-water-line | 451.3 (440.4 to 480.3) | 0 | 1650090 | 94305 | 533.0 | 18 % |
| tee-at-a-tank | 6.8 (6.7 to 7.3) | 0 | 60654 | 640 | 8.5 | 25 % |
| wash-header-without-water | 178.0 (176.5 to 193.3) | 0 | 271926 | 49955 | 223.1 | 25 % |
| wash-pump-line-fills | 77.5 (76.8 to 79.4) | 0 | 259878 | 8412 | 58.6 | -24 % |
| wash-water-arrives | 1132.2 (1082.6 to 1159.2) | 0 | 4423634 | 185230 | 1163.0 | 3 % |
| first-oils-spillback | 5271.5 (5019.4 to 5355.6) | 0 | 12994793 | 860108 | 4658.8 | -12 % |
| gas-valve-opens | 7621.4 (7249.5 to 7795.6) | 0 | 15672296 | 1313786 | 6705.6 | -12 % |
| hydrogen-network-3701 | 16293.3 (15744.1 to 16689.5) | 15915702 | 48538735 | 2042089 | 14363.7 | -12 % |
| long-hydrogen-outage | 8843.0 (8271.6 to 8869.9) | 0 | 12161213 | 1490228 | 7054.2 | -20 % |
| residue-loop-oil-film | 2603.3 (2525.0 to 2613.0) | 0 | 11214031 | 444128 | 2848.3 | 9 % |
| starved-quench | 9919.8 (9604.6 to 9977.7) | 5733372 | 33764774 | 1288000 | 8946.1 | -10 % |
| valves-in-turn | 7207.4 (6994.6 to 8101.4) | 6706509 | 17332133 | 1042986 | 6463.3 | -10 % |

