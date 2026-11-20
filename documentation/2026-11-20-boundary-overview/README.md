# Boundary equipment Overview

Status — In progress since 2026-11-20. The boundary screens and their scheduled presentation are implemented on the batch branch.

The [review](BOUNDARY_OVERVIEW_REVIEW.md) covers the devices, setpoint display, stream sampling and verification. The [GUI skill](../../.claude/skills/gui-creation/SKILL.md) records the shared Overview and composition conventions.

History

- 2026-11-20. Updated the GUI skill (`84979841d`), published accepted boundary contacts in `icheme-19` (`dfb397ed5`), and ported nine boundary devices to the equipment Overview (`4f8c317d7`). Removed the duplicated setpoint rows for editors. Rendered both themes (`9ee0312fd`) and matched all fourteen existing vessel sheets. The targeted tests and all 141 required headless GameTests passed.
- 2026-11-20. Renamed the flare limit meter to Max flow rate and clarified the heat and exit-velocity limits in its tooltip (`e85fd55fd`). The 20 device layout and text checks passed. Verified the label in both software-rendered themes.
