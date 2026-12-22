# Catalyst item and shop: review of package C1

Package C1 of [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 8.1, with the main thread's changes to its rows: the shop's look is a placeholder (the main thread builds it), the screen is the least that opens (C2 builds the real one), the protocol number is taken on the batch branch. Class: STRUCTURE, new code only; no existing result moves.

## What was built, by step

| Step | Built | Notes |
|---|---|---|
| C1.1 | `CatalystDesignCodec`, `CatalystStateCodec`; components `icheme:catalyst_design` and `icheme:catalyst_state` in `ModItems.COMPONENTS` | The design codec is a `RecordCodecBuilder` over plain values, then `CatalystDesign.checked`; a refusal is a `DataResult.error`, so the component is dropped. Keys are `CatalystJson`'s; the component leaves out a field at its default (no additives, a support texture). Phases bounded at 8. The wire form is the same codec through `ByteBufCodecs.fromCodec`. The state codec writes every field exact, a `-0.0` as `0.0` |
| C1.2 | `CatalystItem` (`icheme:catalyst`), creative tab, item model, tooltip, lang | Stack 64, 100 kg an item. Tooltip: name; form and size; surface and pore diameter (from `Pellet.of`, a dash where this world's records lack the support or a phase); the metals as their oxide formulas with mass shares; coke, nickel and vanadium held, sulfided or oxide, hours. A blank stack says it loads into no reactor. The tab holds the kinetics' reference catalyst (`nickel_molybdenum_1994`), fresh |
| C1.3 | `CatalystShopBlock`, `CatalystShopBlockEntity`, `CatalystShopTags`, `CatalystShopSlots`; blockstate, block and item models, loot table, pickaxe tag | The block faces the player and drops itself; its slots' items drop when it is broken. Designs: at most 32, each a name and a design through the codec with `NbtOps`; an entry not read is kept and written back. Slots: `ItemStackHandler`'s tag. No update tag |
| C1.4 | `CatalystShopMenu`, `CatalystShopGeometry`, `CatalystShopScreen`, `ModMenus.CATALYST_SHOP`, `IChemEClient.registerScreens` | Input slot (a catalyst with design and state), output slot (taken only), the player's 36 at the feeder's places; `quickMoveStack` in the feeder's three branches; `stillValid` on the block. The plain screen draws the door, the Input and Output groups, the wells and the inventory's label. A click's change in place marks the shop changed |
| C1.5 | `CatalystShopNetwork` (`icheme-43`) | Save design, Delete design, Make, Regenerate, Answer, as section 8.1 lists them. Each handler checks the open menu, `stillValid`, `mayBuild`, not a spectator; it checks the design again on the server (`checked`, `CatalystCatalog.check`, `Pellet.of`) and answers every path. Make refuses a count outside 1 to 64 and a taken output slot. Regenerate burns the whole input stack into the empty output slot; a spent catalyst stays in the input with its reason |
| C1.6 | Not built | Waits for K3's bed solver |

## Formats

- Item components `catalyst_design`, `catalyst_state`: facts on an item stack, no number, fields append-only with defaults (`FORMATS.md`, Saves).
- Shop block entity `Designs`, `Slots`: facts, no number; corpus image `src/test/resources/compat/catalyst-shop/designs-1.snbt`, read by `CatalystShopTagsTest`.
- Protocol `icheme-43`: the shop's menu and five payloads (`FORMATS.md`, Wire protocols). The pins in `EquipmentNetworkCodecTest` and `FluidPacketCodecTest` moved with it.

## Tests

| Test | What it proves |
|---|---|
| `CatalystComponentCodecTest` | Every bundled design and one with every optional field round trip through JSON, NBT and bytes; the records' reader reads the component's JSON and the component reads the records' JSON; absent fields read their defaults; a value out of range, an unknown form, 9 phases or a negative share fail; a state round trips bit for bit (a mouth share of 0.0234 and mouth metal of 0.004 among them) and the mouth's fill and `Regeneration.spent` read the same after it; equal states encode equal, one bit apart in the mouth's share does not, `-0.0` and `0.0` are one state; a state out of range fails |
| `CatalystShopNetworkCodecTest` | Every payload round trips; five distinct ids; a name over 64 characters is refused on the wire; a refusal's detail is clipped to 256 |
| `CatalystShopTagsTest` | Designs write and read back whole; a design out of range, a missing design and a second of one name are kept unread and written back; the corpus image reads as saved |
| GameTest batch `catalyst` (`CatalystShopGameTests`, `icheme_fluid_test`) | On a world: save and delete designs; Make ten presulfided items, the design and a fresh state on them; a second Make refused; equal items stack, also after a save; equal wear stacks and wear one bit apart does not; Regenerate gives `Regeneration.burn`'s output for the whole stack; a regenerated chelated item is standard and does not stack with a fresh chelated one; an empty Regenerate changes nothing; designs and slots survive a save, no update tag; another container or a player 40 m away changes nothing |

## Runs

Run by the K1 thread on branch `claude/catalyst-item-shop-run` (C1's `6e83a63d6` with the batch branch `0624b47cb` merged at `6feedd4b0`; lane 2, `--max-workers=4`). `testClasses` compiled with no error; no compile fix was needed. `LanguageFilesTest` and `UnitTextTest` were not run (a batch's rule).

| Run | Head | Picks | test | holdGates | equipmentGates | Result |
|---|---|---|---|---|---|---|
| 10 | `6feedd4b0` | `select --since 0624b47cb` (the main thread's choice; since `70b154f29` it picked 961 classes, the merge's), no FULL | 555 classes, 3612 tests, 2 failed | 4 suites of 5 picks, 51, 0 | 25, 292, 2 failed | C1: `FormatsTableTest`, `TutorialTextTest`; outside C1: two `ProcessUnitTest` |
| 11 | `b85e37899` | `select --since 6feedd4b0`, no FULL | 434, 2713, 0 | 4 of 5, 51, 0 | 19, 243, 2 failed | outside C1 only: the same two `ProcessUnitTest` |
| GameTest | `b85e37899` | `runFluidGameTestServer -PfluidGameTestBatches=catalyst -PfluidGameTestNamespaces=icheme_fluid_test -PfluidGameTestRunId=catalyst-item` | | | | 3 of 3 passed, a fresh world |

No OutOfMemoryError in either run (the 1 GB fork heap is in the merge).

Fixes, one cause one commit:

- `c647c427f`, `FormatsTableTest.everyRowStatesTheValueItsCodeDeclares`: the two rows for the item components and the shop's tags named only the codec files, no constant, inline string or digest tag the test can check. Now one row per component id (`catalyst_design`, `catalyst_state`, inline in `ModItems.java`) and per tag name (`Designs`, `Slots`, inline in `CatalystShopBlockEntity.java`), as the pipe tool's row; the descriptions are unchanged.
- `b85e37899`, `TutorialTextTest.theEquipmentAndItemLinesAreShortAndPlain`: `tutorial.icheme.item.catalyst.serves` was two sentences of 21 words; an item line is one sentence of at most 14. Now "100 kg of a hydroprocessing catalyst, with its design and wear, for reactor beds."

Outside C1, reported and not fixed: `ProcessUnitTest.statedZonesKeepTheirDecksTwoMetresApart` (expected 49392, was 65856) and `ProcessUnitTest.aStatedReactorsLeastSupportKeepsItsLowestValveDeckOverTheHeader` (expected [443583, 28296, 28296], was [582012, 28296, 56592]). C1 changes nothing under `science/`; both tests and the layout came with the batch branch (the pilot look, `128163c29`; W1, `5b5867dbd`).

## Memory per item and per block (owner, 2026-12-12: "try minimize the reactor ram footprint")

Read, not changed:

- `catalyst_state` is a record of eight doubles: primitives only.
- `catalyst_design` holds the whole `CatalystDesign` by value on each stack: the name and support id strings, a list of `Loading` records with phase id strings, an `Additives` record, an `Optional<Zeolite>`, enums. About 15 to 25 objects a stack. Every stack decoded from a save or a packet holds its own copy: nothing interns equal designs. Equal stacks merge, so this costs per stack, not per item. A reactor that keeps an `ItemStack` or a `CatalystDesign` per bed (C1.6 or K3) would hold one such copy per bed unless designs are shared by value.
- No support or phase record is copied into an item or the shop: the design carries their ids, and the shop and tooltip look them up in the catalog.
- The shop's block entity holds up to 32 named designs (each a full `CatalystDesign`), any entries it could not read as `CompoundTag`s, and two slots. That is per shop, not per reactor.
- The tooltip computes `Pellet.of` each time it is drawn (client CPU, nothing held).

## Values taken here, not stated by a plan row

Decided by the main thread on 2026-12-12:

- The shop's burn: one fixed condition for every item, 723.15 K for 12 h (`CatalystShopNetwork.BURN_KELVIN`, `BURN_HOURS`): 50 K under the three supports' limit, so no current support sinters; a record with a lower limit sinters by `Wear.sinter`.
- No rejuvenation in C1: the shop keeps `Regeneration.burn`'s result, so a chelated catalyst comes back standard. Open for the owner.
- The state written exact, plan T9's rounding withdrawn (after this package's finding: rounding the mouth's share moves `Regeneration.spent`, and an absolute step erases small deposits at an unload); only `-0.0` is normalised.

Taken here:

- The answer carries a key and a detail (`Answer(container, ok, key, detail)`) in place of one reason, as the process simulator's answer does: the screen tells Saved from Made, and a refusal shows the checker's words.
- The handlers also require `mayBuild` and not a spectator (the design route's `editable` checks).
- Make sets the delivery on the design it makes (the payload's delivery wins over the design's).
- Regenerate burns the whole input stack and needs an empty output slot; it puts the burn's design on the output (a chelated preparation comes back standard).
- The catalyst item's texture is the ash item's, and the shop is the process simulator's cabinet, both placeholders.
- A saved design's name is the player's (1 to 64 characters), apart from the design's own name; a save under an existing name replaces it in place.
- The GameTest runs in namespace `icheme_fluid_test`, not the simulator's `icheme_column_test`, so `-PfluidGameTestBatches=catalyst` picks it.

## What the plan says and the code does not

- Section 8.1's GameTest names `ProcessSimulatorGameTests` as its form; that class is in `icheme_column_test`, run by `columnGameTestServer`, which has no batch filter. The batch `catalyst` is in `icheme_fluid_test`.
- `COLLABORATION.md` reserves a number with a commit on `main`; plan section 1.4 sets that aside for this work (the owner's word), so `icheme-43` is taken on the branch.

## Open items

- Rejuvenation of a chelated catalyst (no law yet), for the owner.
- C1.6 after K3.
- The shop's and the item's look (main thread).
- The translation commit (all new keys are in `en_us.json` only).
