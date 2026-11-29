# Equipment tweaks

Four small fixes the owner listed on 2026-11-28 with the prime mover law ([PRIME_MOVER_EFFICIENCY_REVIEW.md](PRIME_MOVER_EFFICIENCY_REVIEW.md)). Each section gives the owner's words, the reading taken, what the code did, and the change.

## 1. The creative motor draws its machine's shaft

The owner: "Creative Motor should show same shaft diameter as user". Reading taken: "user" is the machine the motor drives.

**Expected.** A shaft is drawn by the torque it carries: `shaftPixels(T) = round(48 · cbrt(16 T / (π · 40 MPa)))`, 2 to 8 px.

- A creative motor has no rating of its own. The torque its train carries is whatever its machines take.
- Its shafts and its own stub should therefore be drawn as large as that torque needs.
- That torque is each machine's drawn shaft size (its own end) carried back through the train's gear ratios.

**The code did.** The creative motor block had no size state, so its stub was always drawn at 4 px. Its train's shafts were drawn from the torque of the motor's power limit at its set speed. That limit is a test setting, so the size did not follow the machine the motor drives.

**The change.**

- `ProcessUnit.drawnTorque(px)` is the inverse of `shaftPixels`: `π · 40 MPa · (px / 48)³ / 16`.
- `ShaftTrains.resize`, for a train whose driver is a creative motor:
  - Sums the users' torque at the motor: Σ `drawnTorque(px_m) · ratio_m`, over the machines with a drawn end.
  - Gives each shaft `shaftPixels(users / share)`, and the motor's stub `shaftPixels(users)`.
  - With no machine of a drawn size, every shaft and the stub keep the default size.
  - A creative motor that drives no train goes back to the default size.
- `ShapeRasterizer.Shaft` carries the drawn end's pixels. `EquipmentShape.ShaftEnd` carries its radius. The layout stamp does not hold shafts, so no layout moves.
- `CreativeMotorBlock.SIZE` (2 to 8, default 4) is a block state that `FluidWorldAuthority.ShaftHost.resize` sets. `MachineAnimation` draws the stub at that size.

**Tests.** `ShaftCouplingTest.aCreativeMotorDrawsTheShaftOfTheMachineItDrives` checks three trains:

- Direct to a pump: 3 px on the shaft and on the stub.
- Through a 3:1 gearbox: 3 px on the pump side, 4 px on the motor side and on the stub.
- No pump: the default 4 px.

## 2. Installing on a vessel by clicking it

The owner: "Right clicking to install instrument/accessory on the vessel do not need to have the overlay within reach".

Reading taken:

- The player's click on the vessel within block reach is enough. The mount's own overlay may be beyond reach.
- This covers installing on vessels: gauges, sensors, blanketing valves and relief valves.
- Removal with the wrench and anything on a pipe keep the old reach rule.

**The code did.** An install was accepted only when the chosen mount was within reach of the player's eye (`InstrumentHosts.reachable`). On a large drum or tank, the mount the overlay showed could be out of reach while the player stood at the shell and clicked it.

**The change.** New helpers in `InstrumentHosts`:

- `clicked(player)` is the vessel host of the block the player's pick hits within `blockInteractionRange`. It is null for a pipe.
- `installable(player, host, mount)` is true when the mount is `reachable`, or when the clicked block belongs to that vessel.
- `clickedMount(player, kind)` is the free, clear mount of that kind nearest the hit point. It is used when nothing is selected.
- `clickedFitting(player, type)` is the relief valve place toward the look, or the vessel's blanketing valve place.

Where they are used:

- `InstrumentService.request`, `commit` and `requestSensor` use `installable` for installs.
- Removal keeps `reachable`. Pipes keep `pipeReachable`.
- `InstrumentRenderer` draws the ghost of a vessel mount when the player looks at that vessel, even beyond the 8 m ghost range, and shows it as aimed.

**Not verified.** How the install feels in game. No unit test drives a player's pick.

## 3. Item models for the blanketing valve and the PSV

The owner: "Blanketing valve and PSV looks like CV in inventory, they should have their own inventory model".

**The code did.** Both items' models had the pressure control valve's item model as their parent, so they looked like a control valve.

**The change.**

- `BlanketValveGeometry.item(detail)` and `ReliefValveGeometry.item(detail)` build each valve's in-world geometry in one cell: the valve standing on its seat, its nozzle at the cell's foot.
- `FluidDeviceModel` maps the bodies `blanket_valve` and `safety_valve` to them.
- The two item JSONs use the `icheme:fluid_device` loader with those bodies. Their GUI transforms are rotation 30, 225, 0; scale 1.25 for the blanketing valve and 1.2 for the PSV; lowered by 1 and 1.5 px.

**Not verified.** How the icons look in the inventory. No software render covers item models.

## 4. No data socket on a built column's valves and drums

The owner: "Built distillation column multistructure do not need data socket on valves and drums".

Reading taken:

- Only a drum or valve that a complete column report holds loses its socket.
- A socket that is already wired is kept, so no player's cable is cut.
- A drum or valve with a sensor keeps its socket.

**Expected.** A complete column runs its own control: the report's set points drive its valves, and its drums are its accumulators. A data socket on these parts is a second input path that the column does not read.

**The code did.** Every drum and every pressure or actuated valve got a data port when its control host was bound, whether or not a column held it.

**The change.**

- `AssemblyService.columnHolds(level, pos)` is true when a complete column entry, other than the master itself, holds the block:
  - as a member (a drum), or
  - in a valve slot (`part` ending in `_valve`).
- `ControlHosts.bind` drops only the port of a column part (`removePort`, `dataPort(null)`, `syncPort`) when the part has no sensor and its port is absent or unwired. The part's equipment binding and aliases stay: the column's member inputs read the drum through them (`refreshColumnMembers` binds them again at every control cadence in any case). The first build used `removeHost`, which also dropped the binding; corrected before the merge.
- `AssemblyService.rebindParts` binds the parts of the entry again whenever it changes:
  - when a column completes (`validate`), so its parts lose their sockets at once;
  - when it is removed (`removed`) or reverted (`revert`), so its parts get their sockets back.
- An unloaded drum is found through its saved equipment.

**Checked by reading.**

- The assembly store is a level's saved data and loads on its first read (`AssemblyStore.of`), so a part binding on world load sees its column's entry.
- Fitting or removing a sensor binds the host again (`InstrumentService.sync`), so a column part gets its socket back with its first sensor and loses it with its last.
- The GameTests cable column sockets, consoles and the column review world's surge drum and supply valve. Those two stand upstream of the column and are not column parts. No GameTest cables a drum or a valve that a complete column holds.

**Not verified.**

- No unit test builds a complete column with the control world; the GameTests run in the final lane.
- The removal and the restore of a socket on a column's completion and removal were not seen in game.
