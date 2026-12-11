# Crude unit sample

Batch `2026-11-24-test-world-desalter`. Writes the process simulator's bundled example "Crude unit (CDU)",
`src/main/resources/assets/icheme/flowsheet_examples/crude_unit.json`, from the column test world's crude unit
(`testworld/CrudeUnitPlant.sized`): the crude from storage through P-101, the pumparound coolers' crude sides, the startup
heater H-102 and the desalter V-101 (its crude inlet; the wash water from P-102 into its own wash inlet), the last cooler, E-101 and H-101 into T-101;
the brine and the products to their rundowns. Both heaters have separate convection and radiant ports joined by a
drawn crossover. The example is written before Size all, and the simulator beside spawn holds the same wiring with
sizing facts. The placed plant uses its original sizing case. The numerical regression gates use a frozen baseline
fixture, and `FlowsheetExamplesTest` checks the bundled example.

## Run

One Gradle invocation; check the machine's lane count first.

```
./gradlew --offline --init-script tools/crude-unit-sample/record.init.gradle recordCrudeUnitSample -Pwrite
```

Without `-Pwrite` it sizes and prints only. The sizing logs one `review_operation sizing` line per unit and line, the
desalter's line (size, temperature, power, wash, settling number, chloride removed), the startup heater's and the wash
pump's. It refuses (and writes nothing) where the desalter holds gas or stands outside 110 to 150 °C.

Run it again after a change to the crude unit's sheet in `CrudeUnitPlant`, or when `FlowsheetExamplesTest` says the
example's data moved; then re-pin the sample gates.

## Entry points

- `CrudeUnitSample.java`: the main class.
- `record.init.gradle`: the source set `crudeUnitSampleTools` and the task `recordCrudeUnitSample`.

## History

- 2026-11-24: made, with the desalter, the wash water and the startup heater in the test world's crude unit.
- 2026-11-24: the example written before Size all (the unsized design sheet); the sample gates re-pinned on it.
- 2026-12-05: the exported example and the spawn simulator share the separate furnace connections.
- 2026-12-10: batch `2026-12-10-test-world-utilities` (WP2, `392befd79`): the example carries the plant's own boilers and tower loop; the run first prints the bundled example's column steam, bottoms, condenser and heater duty before it writes the new one, for the review's moved numbers.
