# Trim S&P Private

Paper 1.21.11 plugin project. Requires Java 21 and Maven 3.9+.

## Build
Run `mvn clean package` from this folder. The plugin JAR will be in `target/trim-smp-private-1.0.2.jar`.

## Install
Copy the JAR into the server's `plugins/` directory and restart the Paper server.

## Commands
- `/trim` – opens the 18-trim GUI
- `/trim list` – lists supported trims
- `/trim active` – displays equipped matching pieces and tiers
- `/trim ultimate [trim]` – activates the selected Tier 4 ultimate; if exactly one Tier 4 trim is equipped, the trim argument is optional
- `/trim reload` – reloads configuration (admin)
- `/trimlock <trim>` – locks a trim globally (admin)
- `/trimunlock <trim>` – unlocks a trim globally (admin)
- `/trimunlockrandom <amount>` – unlocks random locked trims (admin)

## Progression
Each armor slot is inspected for its actual vanilla armor trim pattern. One, two, three or four matching pieces grant Tier 1, 2, 3 or 4 for that trim independently. Passive effects are cumulative and refreshed automatically. Tier 4 additionally unlocks that trim's unique command-only ultimate. No mana, click casting or key binding is used.

Admin permission: `trimsmp.admin`; player permission: `trimsmp.use`.

## GitHub Actions build
The included workflow builds with Java 21 and Maven on every push or manual workflow dispatch. Download the `TrimSMP-Private-Paper-1.21.11` artifact from the completed Actions run.

`src/main/resources/icon.png` is the project's custom brand icon. A Bukkit plugin JAR icon is not automatically shown in the Minecraft server list; that server-list icon is configured separately as `server-icon.png`.


## GUI icon correction (1.0.2)
The trim menu now uses each trim's actual vanilla Smithing Template item as its icon (for example `RIB_ARMOR_TRIM_SMITHING_TEMPLATE` and `FLOW_ARMOR_TRIM_SMITHING_TEMPLATE`) instead of generic Blaze Powder, Netherite Ingots, shards, or other placeholder items. Passive effects, tier calculations, and ultimate command behavior are otherwise left unchanged in this targeted GUI update.
