# Display wall status and DCS source

## Font fault

The reported 7 × 4 wall showed the centered status strip while most of its letters were hidden. The unpaired status path asked Minecraft's font renderer for an opaque background at local Z +0.01. The wall transform points positive Z toward the viewer, so the background could cover the glyphs at Z 0. The wall now draws the backing on the face and places the original Minecraft glyphs 0.5 logical pixels in front. Normal depth testing still lets the world occlude the notice. The separate Tags and Trends layers are unchanged.

## Block and rear service panel

Each display panel fills its block cell and shows its image on the front face. The active picture sits one logical pixel ahead of the glass so their depth tests stay distinct. One rear service panel marks the wall's origin block and the real data socket. It is at the lower right when viewed from behind. Other rear faces use the plain cabinet finish. The panel facing, wall record and cable socket positions keep their original meaning.

## Selecting a DCS

Right-clicking a wall without a reachable source opens the wall's DCS source picker. A connected wall opens its DCS with a plain right-click. Sneak-right-click opens the wall picker to change or clear the source. The picker lists reachable DCS terminals and lets the player clear an existing source when its cable is disconnected. The regular DCS has its Flowsheet, Tags and Trends views. Its display wall mirrors the current view.

The test-world generator now sets the matching DCS as the default on the main wall and each of the eight examples after the cables are in place. It preserves a previously selected source. A read-only inspection of the prior fresh save confirmed each of its nine walls could reach its designated DCS. Existing generated worlds can choose a source directly from the wall.

## Verification

Compilation and 84 focused display, control, layout and guide checks passed. The existing generated-yard GameTest fixture compiled with assertions for all nine default pairings. The software depth preview uses the same wall glass sprite and native Minecraft bitmap glyphs. The backing covers the notice at the old depths and leaves it legible at the new depths. The picker was reviewed at regular and compact sizes in both themes. The full-block model was rendered from the front and rear. All sixteen facing and join conditions select one model per panel. At 1 × 1, 2 × 1, 7 × 4 and 16 × 10, each wall selects one rear assembly in every facing. Live Minecraft rendering and a fresh generated yard with the new defaults remain unverified.

## Pairing during test-world generation

The latest development save has eight example screens with no source UUID. Its registered data cables connect each screen to its own terminal. This is consistent with the generator attempting the initial pairing before the data network could resolve every route.

During generation, the designated source is paired as soon as the cable is reachable. If the first attempt finds the cable network still settling, the initial choice is retried at the ordinary control publication cadence. A player edit takes precedence. The English interface, Field Guide, and new yard sign call the assembly a display screen.

Read-only inspection of the latest saved cable graph confirmed the intended path for all nine screens. The generated-yard fixture has assertions for all nine sources. It was compiled for this change.
