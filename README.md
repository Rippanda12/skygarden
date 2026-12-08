# SkyGarden

A greenhouse mutation planner for Hypixel SkyBlock's Garden (Fabric, Minecraft 26.2).

SkyGarden reads your greenhouses, works out a crop layout that grows the mutations you want, shows you where to plant in the world, and follows the plan through planting, growing and harvest.

## Features
- Finds your greenhouse plots from `/desk` → Configure Plots and reads what's planted.
- Solves layouts for one or more target mutations (OR-Tools CP-SAT), including unique-crop limits and shared greenhouses.
- Planner screen with crop picker, ingredient totals, saved plans and a step checklist.
- In-world overlay: slot labels and ghost blocks showing what to plant where.
- Checklist HUD and chat prompts for planting, growing and harvesting.
- Optional EMI integration; uses SkyEMI's item counts when installed.

## Usage
- `/skygarden` (or `/skygh`): open the planner. A keybind and an inventory button (in your Garden) do the same.
- `/skygarden plan <mutation> [count] [fresh]`, `/skygarden plan clear`
- `/skygarden overlay`, `/skygarden done`, `/skygarden status`, `/skygarden dump [plot]`
- `/skygarden settings` or Mod Menu: overlay, checklist HUD, inventory button, layout reminder, debug labels.

Data is stored in `config/skygarden/` and `config/skygarden.json`. Files from the old name (`skygreenhouse`) are moved there on first start.

## Building
Java 25. `./gradlew build` → `build/libs/skygarden-<version>+26.2.jar`. Tests use the natives for `ortools_dev_platform` in `gradle.properties`.

## Requirements
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [OR-Tools library mod](https://github.com/Rippanda12/ortools/releases) (`ortools` 9.15.6755 or newer; pick the jar for your platform): the solver's Java API and native libraries for macOS, Linux and Windows. SkyGarden itself bundles none of it.
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu), [PF-EMI](https://modrinth.com/mod/pf-emi), [SkyEMI](https://github.com/Rippanda12/skyemi).

## Credits
The greenhouse solver is ported from SkyShards-Solver (AGPL-3.0); its data files are in `assets/skygarden/solver`. Not affiliated with Hypixel.

## License
AGPL-3.0-only (see `LICENSE`).
