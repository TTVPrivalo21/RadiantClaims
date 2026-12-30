<p align="center">
  <img src="radiantclaims.png" width="320" alt="RadiantClaims logo">
</p>



# RadiantClaims


Land protection for **Paper 1.21.4 – 26.x** (Java 21), part of the Radiant suite.
Players protect their land by placing a **protection block** or by claiming **whole chunks**. Claims have a role
hierarchy, per-claim bans and flags, upgrades, teleports, holograms and border views. Everything is managed from
clean GUIs in emerald tones (`#10B981` / `#34D399` / `#A7F3D0`), built with MiniMessage. Data is saved
asynchronously to SQLite (the default) or YAML.

| Module | File | Summary |
|---|---|---|
| Protection blocks | `blocks.yml` | Configurable tiers (coal → iron → diamond → netherite): material, name, lore, X/Z radius, custom height or bedrock-to-sky, price, upgrade price, permission, per-player limit and placement cooldown |
| Upgrades | `blocks.yml` | Upgrade a claim to the next tier from its GUI. You pay the difference with Vault, and members, roles, name, home and flags are kept |
| Chunk mode | `config.yml → chunks` | `/claim chunk` and `/unclaim` claim adjacent or separate chunks, with a chat map (`/claim map`) and a GUI map |
| Protection | `flags.yml` | Blocks, containers, doors, redstone, entities (animals, frames, armor stands), explosions, fire, outside liquids, pistons, trampling, ender pearls / chorus fruit, mob spawning and mob griefing |
| Roles & bans | — | `VISITOR` / `MEMBER` / `OFFICER` / `CO_OWNER` / owner, plus `/claim ban` with a soft push back over the border |
| Shop | `config.yml → shop` | `/claim shop` GUI with size, price, permission and a preview. It can be switched on or off with `shop.enabled` |
| Admin tools | `config.yml → purge, admin` | Global claim browser, block catalog, maintenance panel, inactivity purge with a preview (manual by default), bypass and reload |
| Visuals | `config.yml → visual, holograms` | Particle borders and glowing `BlockDisplay` corners that only the viewer sees, plus an optional `TextDisplay` hologram above each protection block |

## Installation
1. Build it (see below) or take `target/RadiantClaims-1.0.1.jar`.
2. Drop it into `plugins/` and start the server. It creates `config.yml`, `blocks.yml`, `flags.yml`, `gui.yml` and
   `data/` (`claims.db`, or `claims.yml` + `players.yml` in YAML mode). On updates, new keys are added to your
   existing files automatically. Your values, comments and your own tiers are kept.
3. Optional plugins: **Vault** + an economy plugin (shop, upgrades, chunks), **PlaceholderAPI**, **WorldGuard**
   (claims cannot overlap its regions) and **RadiantPvP** (claim teleports are blocked while in combat, and the `pvp` flag
   is applied before its combat tag).

## Commands

| Command | Who | Description |
|---|---|---|
| `/claim` | everyone | Opens the menu of the claim you stand in (if you are a member) or your claims list |
| `/claim shop` | everyone | Protection shop (reports cleanly when `shop.enabled: false`) |
| `/claim list` | everyone | Your claims and the claims where you are a member (left-click: teleport, right-click: manage) |
| `/claim info [id]`, `/claim view` | everyone | Claim details / show the borders |
| `/claim chunk`, `/unclaim`, `/claim map` | `radiantclaims.chunk` | Chunk mode: claim or release the current chunk, chat map |
| `/claim add\|remove\|kick <player>` | OFFICER+ | Add members, remove members or send visitors out |
| `/claim promote\|demote <player>` | CO_OWNER+ | Change roles (a co-owner can promote up to OFFICER) |
| `/claim ban\|unban <player>` | CO_OWNER+ | Block a player from entering the claim |
| `/claim sethome`, `/claim tp [id\|name]` | CO_OWNER+ / MEMBER+ | Safe spawn point and teleport (warmup, cooldown, cancelled by movement, damage or combat) |
| `/claim rename <name>`, `/claim flags`, `/claim flag <flag>` | CO_OWNER+ (basic flags: OFFICER) | Name and flags |
| `/claim upgrade` | CO_OWNER+ | Upgrade to the next tier |
| `/claim transfer <member>` | owner | Hand over ownership (the old owner becomes CO_OWNER) |
| `/claim delete confirm` | owner | Delete the claim. The protection block is returned |
| `/claim admin [gui]` | `radiantclaims.admin` | Admin GUI |
| `/claim admin list [player]` | admin | Global browser (filtered by owner) |
| `/claim admin info\|tp\|delete <id>` | admin | Inspect, teleport or force-delete a claim |
| `/claim admin setowner <id> <player>` | admin | Change the owner |
| `/claim admin give <player> <tier> [amount]` | admin | Give protection blocks |
| `/claim admin purge [days] [confirm]` | admin | Without `confirm`: preview (how many claims, which players). With `confirm`: purge |
| `/claim admin bypass` | `radiantclaims.bypass` | Ignore every protection (toggle) |
| `/claim admin reload` | admin | Reload every YAML file |

### Permissions

| Permission | Default | Description |
|---|---|---|
| `radiantclaims.use` | true | Use `/claim`, place protection blocks |
| `radiantclaims.chunk` | true | Chunk mode |
| `radiantclaims.limit.<n>` / `.unlimited` | — | Maximum number of claims (otherwise `limits.default-claims`) |
| `radiantclaims.chunks.<n>` / `.unlimited` | — | Maximum number of chunks (otherwise `chunks.max-per-player`) |
| `radiantclaims.tier.netherite` | op | Example tier permission (`blocks.yml → permission`) |
| `radiantclaims.bypass` | op | Can enable bypass mode |
| `radiantclaims.admin` | op | Everything above plus the admin tools and update notices |

## Roles

| Role | Can |
|---|---|
| `VISITOR` | Only what the flags allow (containers, doors, redstone, trampling, pearls) |
| `MEMBER` | Build, interact and teleport to the claim |
| `OFFICER` | + add members, remove members and visitors, edit basic flags (`min-role: OFFICER`) |
| `CO_OWNER` | + roles up to OFFICER, bans, home, rename, hologram, upgrade, every flag |
| Owner | + transfer and delete |

## Flags (`flags.yml`)
`pvp`, `explosions`, `mob-spawning`, `mob-griefing`, `fire-spread`, `container-access`, `door-use`, `redstone-use`,
`crop-trample`, `leaf-decay`, `ender-pearl`, `water-flow`, `lava-flow`, `entry-greeting`, `entry-farewell`.
Each flag has a `default`, a `min-role` (the role needed to change it), an icon, a name and a description. A claim that
never changed a flag follows the default, so changing a default later applies to all of those claims.

## Shop (`config.yml → shop`)
```yaml
shop:
  enabled: true            # false = /claim shop and the GUI button only say that the shop is disabled
  confirm-purchase: true   # confirmation screen before charging
  reopen-after-purchase: true
economy:
  free-without-vault: true # no Vault: free (true) or blocked (false)
```
Left-click buys the block (nothing is charged if your inventory is full or you lack the permission). Right-click shows
a preview in chat. The admin catalog can turn the shop on and off without editing the file.

## Inactivity purge (`config.yml → purge`)
```yaml
purge:
  auto-enabled: false        # staff decide when to purge (manual by default)
  check-interval-hours: 24   # used only if auto-enabled: true
  inactive-days: 30          # default threshold for the command and the GUI
  action: "RETURN"           # RETURN = block given back to the owner on their next join, DELETE = block removed
  exempt-players: []
```
`/claim admin purge [days]` and the **Maintenance** panel always show a preview first (number of claims, owners
and days inactive). The purge runs only after `confirm` or the confirmation screen. Every purged claim is logged to the console.

## GUIs
* **Claim menu** (`/claim` or right-click the protection block): info, members, banned players, flags, upgrade,
  view borders, hologram on/off, shop, my claims, rename, home (left-click: teleport, right-click: set it here),
  chunk map and collect/delete.
* **Members**: online players first. Left-click promotes, right-click demotes, shift-click removes. You can add
  members (by typing in chat) and open the banned list.
* **Flags**: paged toggles with an icon, description, state and the role needed to change each one.
* **Admin** (`/claim admin`): global browser (filter by owner, world or inactivity; left-click teleports,
  right-click manages the claim as admin including its owner, shift-click deletes after confirmation), catalog (get or
  give blocks, shop status), maintenance (preview, purge, RETURN/DELETE, automatic purge, bypass, reload, storage).

Every GUI uses its own `InventoryHolder`. Every click and drag is cancelled, and border and empty slots are filled.
Clicks play a sound and have a short anti-spam cooldown.

## PlaceholderAPI
`%radiantclaims_current_owner%`, `%radiantclaims_current_name%`, `%radiantclaims_current_id%`,
`%radiantclaims_current_tier%`, `%radiantclaims_current_role%`, `%radiantclaims_owned_count%`,
`%radiantclaims_max_claims%`, `%radiantclaims_in_claim%` ("current" is the claim the player stands in).

## Building
```bash
./build-local.sh      # Maven if available, otherwise javac --release 21 against ~/.m2 → target/RadiantClaims-1.0.1.jar
./validate-yaml.sh    # offline YAML validation (syntax, tiers, flags, GUI, MiniMessage, keys used in the code)
```

## Changes
- **1.0.1:** with the PvP flag off, end crystals and harmful splash or lingering potions no longer affect other players. Hoppers and hopper minecarts outside a claim can no longer empty its containers (unless the container access flag is on).
- **1.0.0:** first version.

## Updates
On startup, `plugins/RadiantClaims/.last-version` is compared with the jar version, and any upgrade or downgrade is
reported. The asynchronous update checker (5 s timeout, errors ignored silently) checks GitHub Releases of
`TTVPrivalo21/RadiantClaims` or SpigotMC through Spiget
(`https://www.spigotmc.org/resources/authors/thekillerv2.1619961/`). It warns in the console and sends a clickable
notice to admins when they join.

```yaml
update-checker:
  enabled: true
  source: "github"                    # github | spigot
  github-repo: "TTVPrivalo21/RadiantClaims"
  spigot-author-url: "https://www.spigotmc.org/resources/authors/thekillerv2.1619961/"
  spigot-resource-id: 0               # 0 = find the resource by name among the author's resources
  notify-admins-on-join: true
```
Any key missing from your `config.yml` falls back to the value shipped in the jar. Network errors, timeouts and 404s
are only logged at debug level and never interrupt the server.

## License
MIT. See `LICENSE`.
