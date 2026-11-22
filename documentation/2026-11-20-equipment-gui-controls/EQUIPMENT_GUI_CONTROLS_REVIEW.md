# Equipment GUI controls review

| Control | Rotary positions | When a command is sent |
| --- | --- | --- |
| Column in Assembly or DCS | Off / On | On the turn |
| Live fluid equipment and heat controls | Off / On | Apply |
| Shaft machines | Off / On, or Trip / Run for a steam turbine | Apply |
| Batch still | Firing Off / On and reflux Closed / Open | Apply |
| Local and DCS control loops and alarm beacon | Off / On | Apply |
| Equipment datasheet motion preview | Still / Running | Local display change on the turn |

A rotary occupies one slot in the door column. It uses the existing two-position painter with the panel's ink and no mounting plate. Turning it updates the displayed position immediately. The amber pilot lights for a pending settings command and remains clear on local-only motion controls. Published measurements follow the normal engine schedule.

Equipment with a binary operating control uses the rotary. Multimode selectors, design choices and one-shot actions keep their existing controls.

`Aqueous phase` identifies the separated liquid phase in column ports, outlets, compositions and equipment readouts, including pure condensed water. Narrow composition tabs use `Aqueous` or `Aq` with the full phase name in the hover. Component names, utility services and water-vapor labels keep their process meanings. Changes use presentation keys and leave saved data, packets and process calculations intact.

The mod, test classes and GameTest sources compiled. All 206 focused cases passed across 25 classes. The gates cover editor and reader controls, pending and acknowledged positions, panel fit, the simulator connection table and tutorial copy. The software previews use the Minecraft font with both themes at standard and compact window sizes, including scrolled views. Verification did not open a live client.
