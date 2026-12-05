# Equipment audio

Running equipment loops should be audible farther across the plant. The owner chose twice the distance. Minecraft sets a loop's attenuation distance from its sound asset and starting volume. The equipment loops start silent for their fade-in, which made the default 16-block sample range the actual cutoff.

The running equipment sound definitions now specify a 32-block attenuation distance. The mixer selects those loops within that same radius and continues to rank them by level at the listener. The existing watches already cover 32 blocks, and the 12-loop budget still applies. Alarms, wall leaks and one-shot sounds keep their existing audio settings.

The owner chose Minecraft's metal footstep for constructed ladders. The shell and rolling roof can already be climbed through NeoForge's position-aware ladder hook. Minecraft's footstep cadence uses a different check for climbable block tags. The climb sound follows the local player's upward movement on the constructed ladder geometry.

## Verification

Compilation and both focused sound test classes passed. The asset and mixer test checks the new playback radius and verifies selection just inside the radius and at the silent boundary. The ladder hook was checked against the pinned Minecraft and NeoForge sources. Audio playback in a game client remains unverified.
