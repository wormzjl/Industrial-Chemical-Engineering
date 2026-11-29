# 2026-11-29-process-cleaning

Status: the Clean keys removed, merged into `main` 2026-11-29 as 0.37.3 (WP1's removal only); the procedures on hold by the owner, choices open (plan section 6).

Lane: runtime (`runtime/fluid/Integrity`, `ColumnOperation`), with the client's heat page and column Operation page. `ColumnOperation` is a hot file of the plant lane.

The manual Clean keys removed. Each deposit leaves by a procedure modelled on real practice: steam with air for coke (built), water for salt (built), and new: a column's water and solvent washes, and an acid wash for a heat side's scale.

## Documents

- [PROCESS_CLEANING_PLAN.md](PROCESS_CLEANING_PLAN.md): today's deposits and keys, real practice with sources, the column deposit as masses, the options for columns (C1) and scale (C2), the simplifications, the work packages and the owner's questions.

## History

- 2026-11-29: the owner: "remove these kind of manual cleaning button, and implement a decoking procedure with IRL practice as reference, design first". Read the three Clean keys and the deposits from the code; searched column, exchanger and salt cleaning practice; wrote the plan on `claude/engine-equipment-tweaks-1a734d`.
- 2026-11-29: the owner: "hold this for later, remove the cleaning buttons only, and prepare for merge". Removed the heat page's Clean, the fired heater's Clean both coils and the column's Clean trays, with the paths only they used: `Integrity.queueClean` and `clean`, `Outcome.CLEANED`, `ColumnOperation.queueClean`, `ColumnOperatorQueue.Action.CLEAN`, `FluidWorldAuthority.queueClean`, `queueColumnClean` and `queueUnitClean`, `AssemblyService.clean`, `FluidNetwork.CleanPayload`, `AssemblyNetwork.Action.CLEAN`, the keys' slots and 13 `en_us.json` lines. Protocol `icheme-29` (`icheme-28` is the port-lines batch's, on its branch). A deposit, salt or coke now stays until a procedure removes it: the coil decoke and a water wash, or `/icheme integrity`. `IntegrityGameTests`' fouled cooler now sets its deposit back by the command. Ran and passed: `IntegrityTest` 26, `ColumnOperatorQueueTest` 6, `ColumnRunTest` 66, `OperationColumnTest` 31, `HeatControlColumnTest` 10, `EquipmentRepairTest` 2, `DeterministicMathSourceTest` 2, `DeviceTourTest` 8, `HelpCoverageTest` 6, `EquipmentNetworkCodecTest` 19, `FluidPacketCodecTest` 36; `compileFluidGameTestJava`. The rest is the final lane's.
