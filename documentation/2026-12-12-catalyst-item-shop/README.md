# 2026-12-12 catalyst item and shop: package C1

Package C1 of the catalyst and trickle-bed work ([2026-12-11-catalyst-trickle-bed](../2026-12-11-catalyst-trickle-bed/README.md), [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 8.1): the item `icheme:catalyst` with its design and wear as data components, and the block `catalyst_shop` that keeps designs, makes catalysts at no cost and regenerates them. Steps C1.1 to C1.5; C1.6 (the Test page's run) waits for the bed solver (K3).

Status: in progress since 2026-12-12, branch `claude/catalyst-item-shop-74763e` from the batch branch `claude/happy-cori-ebbcfb` at `70b154f29`; not merged. No merge, push, CHANGELOG entry or version bump without the owner. Protocol `icheme-43`, taken on the batch branch.

## Documents

- [CATALYST_ITEM_REVIEW.md](CATALYST_ITEM_REVIEW.md): what was built by step, the saved and wire formats, the tests and runs, the values taken, the open items.
- [CATALYST_SHOP_SCREEN_REVIEW.md](CATALYST_SHOP_SCREEN_REVIEW.md): C1.6 (the shop's Test run, its three feeds and their numbers) and C2 (the shop's screen, option A), the values taken, the renders, the open items.

## Code areas

`world/item/` (`CatalystItem`, `CatalystDesignCodec`, `CatalystStateCodec`), `world/level/block/CatalystShopBlock`, `world/level/block/entity/` (`CatalystShopBlockEntity`, `CatalystShopTags`), `world/inventory/` (`CatalystShopMenu`, `CatalystShopSlots`, `CatalystShopGeometry`), `network/CatalystShopNetwork`, `NetworkProtocol`, the registries, `client/gui/screens/inventory/CatalystShopScreen`, `client/gui/common/` (`CatalystShopColumn`, `CatalystShopDraft`, `PelletGlass`, `CatalystTestRunner`), `science/reactor/CatalystTrial`, `IChemEClient`; `tools/heat-gui-renders/CatalystShopRender`; the shop's blockstate, placeholder models, loot table and pickaxe tag; `en_us.json`; `FORMATS.md`; the code guide's `catalyst.md`.

## History

- 2026-12-12, C1 part 1 (sub-thread, Opus): C1.1 to C1.5 written with their tests (`7b3ee753d`, `cd2ebbdea`), no Gradle run yet (both lanes taken). Three values sent to the main thread, answered the same day: the burn at 723.15 K for 12 h, no rejuvenation, the state written exact (T9's rounding withdrawn); built in the next commit.
- 2026-12-12, C1 part 1 run (the K1 thread, Opus, branch `claude/catalyst-item-shop-run` with the batch branch merged): compiled clean; two C1 fixes (`c647c427f` the FORMATS rows, `b85e37899` the item's tutorial line); runs 10 and 11 and the GameTest batch `catalyst` (3 of 3) pass but for two `ProcessUnitTest` failures outside C1; the memory per item and block read for the owner's rule (review).
- 2026-12-21, C1.6 and C2 (the K1 thread, Opus, branch `claude/catalyst-shop-screen` from `7065cd203`): the Test run on three standard feeds with the bed held at each feed's temperature, the four-page screen of option A with a compact pane under 375 px, renders at 464 by 254 and 304 by 224; the new test classes pass; open: the pore-mouth fill's asymptote (review). The same day, the saved-designs list (option A, the main thread): opening data and `Designs` within `icheme-43`.

## Open items

See the review's Open items.
