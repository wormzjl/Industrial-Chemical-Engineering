# Furnace GUI review

The vertical cylindrical and cabin furnaces use the same fired-heater screen. Put burner control at the top of Overview and let the next group answer whether the radiant outlet has reached its target. Keep nozzle samples on the shared composition cards and static specifications on Datasheet.

## Findings before implementation

| Current behaviour | Cause and change |
| --- | --- |
| Overview and Control both show the complete convection and radiant coil groups. The Control schematic also annotates coil duty and nozzle readings. | `HeatControlColumn.furnaceCoils` supplies 18 rows to both tabs. In the 320 × 240 software render, 738 px of content scrolls through a 114 px control viewport. Put the operating summary in one place. Use the schematic to select a coil or nozzle and leave exact stream values on the card. |
| The radiant setpoint appears in the Control editor, Overview readings and the Control status text. Datasheet also inherits generic live rows from the selected menu side. | `DeviceMeters` emits the configured target and `FluidDeviceScreen` places the same generic door on Datasheet. Use one setpoint field and a separate measured radiant outlet temperature. Remove the live sidebar from Datasheet. |
| The convection view can omit a radiant outlet shortfall. An On command can produce a firing headline while fuel or power alarms are present. | The shortfall clause comes from the radiant coil. `FluidDeviceScreen.controlStatus` uses the opened side's outlet temperature, which would be the wrong measurement if the radiant clause were copied to convection. Resolve the radiant outlet by role regardless of where the player opens the menu. Give accepted trips and firing limitations priority in the status strip. Keep the rotary selector and queued pilot for the requested state. |
| Turning the switch Off hides the target field, although Apply still parses that field. | `HeatControlColumn.settings` hides the field from the Off state. `FluidDeviceScreen.apply` still parses the temperature, so an invalid draft can block Off. Keep the target visible in both positions and make a valid stop independent of an invalid, unsubmitted target. |
| The first controls share the screen with Clean both coils. | Leave fouling as two condition readings until the cleaning interaction is defined. |
| There is no buffer inventory reading in this view. | `FluidView.Fuel` publishes fuel mass flow, heating value, actual and requested firing, fan power and alarms. Fuel reserve needs its own accepted snapshot, so the current data can support a combustion group and the existing alarms. |

The source paths are [the coil and setpoint builder](../../src/main/java/com/wormzjl/icheme/client/gui/common/HeatControlColumn.java), [the screen and status routing](../../src/main/java/com/wormzjl/icheme/client/gui/screens/inventory/FluidDeviceScreen.java), and [the view publication](../../src/main/java/com/wormzjl/icheme/runtime/fluid/ViewBuilder.java).

## Approved layout

Use **Overview** and **Datasheet** for both furnace shapes. Open Overview from either coil, independent of the last tab chosen on an exchanger.

| Overview order | Content |
| --- | --- |
| **Burners** | Rotary Off/On, then the radiant outlet temperature setpoint. Use the existing queued Apply path. |
| **Key data** | Actual radiant outlet temperature first, then radiant inlet and convection inlet/outlet temperatures. Label the sections so readings are meaningful even when the player pipes the coils separately. |
| **Coil duty** | Radiant and convection absorbed duties. Keep available radiant duty and burner demand clearly labeled where shown. |
| **Combustion** | Actual firing, requested firing, fuel mass flow and combustion fan power. Firing is fuel energy released, while coil duty is absorbed heat. Use the status strip for active limits and trips and use hover for fuel heating value. |
| **Hydraulics** | Pressure drop per coil. Each process card already carries its own pressure and flow. |
| **Fouling** and **Corrosion** | Fouling resistance and wall condition by coil. Keep these groups distinct. |

Put a small furnace schematic in the middle and the four process-port cards on the right. The schematic selects a card. Show fuel and exhaust as physical connections when available from the placed geometry. Their composition cards require published samples. Use the shared Overview layout, phase tabs, JSON copy and player units. The alternative is a separate **Coils** page holding hydraulics and condition if the Overview scroll is too long at minimum size. In either arrangement, keep each group in one place.

## Implemented

Overview holds the approved groups and Datasheet shows the static sheet at full width. The live status reads the accepted radiant outlet by role, with the active published burner alarm first. The stop path keeps the last valid projected target when the draft is invalid. Compact composition headers stack as whole words where the first column would split them.

**Fuel buffer** is in Combustion. It reads 100% at the design charge pressure of 400 kPa absolute and 0% at or below 201.325 kPa absolute, the firebox delivery pressure. The reading can exceed 100% at higher pressure. The hover gives the actual receiver pressure and both references. It denotes pressure charge. Actual usable fuel depends on the fuel composition and temperature.

The published coil ports use each coil's own accepted interval. Missing coil results leave their rows and stream samples unavailable. Fuel and exhaust composition cards require a real published transport sample. The new live receiver pressure comes from the same presentation bucket's cached island graph. The wire reservation is on this worktree and should be reconciled against main before merge.
