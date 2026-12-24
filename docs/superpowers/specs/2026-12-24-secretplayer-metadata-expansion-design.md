# SecretPlayer — Metadata-Hiding Expansion & Admin Toolkit (Design)

Date: 2026-12-24
Status: **proposed — pending owner approval**

## Intent & Why

SecretPlayer currently hides players from three metadata surfaces (TAB, server ping,
join/leave/advancement chat) with one fixed bundle. This expansion makes hiding
**complete and controllable**: four independently toggleable hiding surfaces plus a
full admin toolkit (`list` / `info` / `status` / `reload`), tab completion, and an
audit log. It also closes two audit-found leaks: `/list` exposing hidden names and
counts, and `/secretplayer` command feedback broadcasting who was hidden.

The mod remains strictly **metadata-only**: hidden players are always physically
visible and audible in-world, with fully normal gameplay.

## Goals

- Four hiding surfaces, each independently toggleable at runtime:
  1. **TAB hiding** (existing): hidden players absent from other clients' player lists.
  2. **Command hiding** (new): hidden players excluded from `/list` and `/list uuids`, including the online player count.
  3. **Server ping hiding** (existing): hidden players excluded from the server-list online count and sample names.
  4. **Announcement hiding** (existing, scope unchanged): suppress the supported join / leave / renamed-join / advancement announcements.
- Admin commands under `/secretplayer` (operator permission level 2, as today):
  - `list` — overview of all online players with VISIBLE/HIDDEN markers, counts, and mod-state summary; `list hidden` / `list visible` variants; click-to-hide / click-to-show on names.
  - `info <player>` — hidden / online / operator status + UUID.
  - `status` — current gamerule values, hidden count, online count, state-file name.
  - `reload` — re-read the state file, normalize it, resync TAB state to all online players.
- Tab completion for the player arguments of `hide`, `show`, `info`.
- Audit log of `HIDE` / `SHOW` / `RELOAD` actions in the world directory.
- Operator-only feedback for `hide` / `show` / `uuid hide` / `uuid show` (no more all-players broadcast).

## Non-Goals / Anti-Goals (explicit owner decisions)

- **No physical invisibility, no sound hiding.** Hidden players remain fully visible
  and audible in-world; all gameplay (damage, interaction, inventory, movement) is
  unchanged.
- No filtering of entity spawn / move / metadata / sound / gameplay packets. No
  commands or gamerules for physical or sound hiding.
- No per-player visibility permission system.
- No expansion of announcement suppression beyond the supported keys (join, leave,
  renamed-join, advancement task/goal/challenge). Death, kick, op/deop, tp, msg,
  and team announcements remain out of scope.
- No client-side component; server-only mod (unchanged).

## Constraints

- Minecraft 26.3, Fabric Loader 0.20.1, Fabric API 0.165.0+26.3.
- No new dependencies: standard SpongePowered Mixin + the Fabric API modules already
  in use (command-api-v2, lifecycle-events-v1, game-rule-api-v1).
- JDK 25 build via Loom 1.19 (Windows dev environment).
- Preserve every existing working behavior: UUID persistence on stop/start,
  `hide_from_operators` semantics, reconnect handling, viewer-keeps-own-entry in
  the TAB, tolerant UUID-line parsing on load.
- All mixins must keep applying cleanly on 26.3 (current state verified by clean boot).

## Approaches Considered

### Toggles: custom boolean gamerules (chosen)

| Gamerule | Default | Gates |
|---|---|---|
| `secretplayer.hide_tab` | true | TAB packet filter + hide/show/resync packets (**all** player viewers, unconditionally — see Final TAB Rule) |
| `secretplayer.hide_ping` | true | ping count/sample filter |
| `secretplayer.hide_list` | true | `/list` + `/list uuids` filter |
| `secretplayer.hide_messages` | true | announcement suppression |
| `secretplayer.hide_from_operators` | false (existing) | operator visibility on **`/list` and announcements only** — must never affect the TAB (see Final TAB Rule) |

- Live-switchable via `/gamerule`, consistent with the existing
  `hide_from_operators` gamerule, discoverable by vanilla operators.
- Alternatives rejected: a properties/config-file toggle surface (needs an extra
  io/config module, not live-switchable, inconsistent with the existing pattern);
  a single bundled toggle (owner explicitly wants separate controls).

### `/list` hiding: inject into `ListPlayersCommand.format` (chosen)

Verified against the 26.3 sources: `net.minecraft.server.commands.ListPlayersCommand`
registers `list` and `list uuids`; **both** execute paths funnel through one
private static method:

```java
private static int format(final CommandSourceStack source,
                          final Function<ServerPlayer, Component> formatter)
```

which builds the list component from `playerList.getPlayers()` and sends
`Component.translatable("commands.list.players", players.size(),
playerList.getMaxPlayers(), listComponent)` with `broadcast=false`.

A cancellable HEAD-inject on `format` covers both `/list` and `/list uuids` in one
target, and both `source` and `formatter` are in scope — the filtered list can be
built with the same formatter vanilla uses.

Alternatives rejected:
- Mixin on `PlayerList.getPlayers()` — changes every vanilla caller (tick,
  commands, internal bookkeeping). Too broad and risky.
- Re-registering or wrapping the `/list` dispatcher — fights a static vanilla
  command registration; conflict-prone with other mods.

### Runtime resync: generalized per-tick visibility check (chosen)

Today `SecretPlayer.updateOperatorVisibility` runs at `END_SERVER_TICK` and
re-applies TAB state when `hide_from_operators` flips. Under the final TAB rule,
TAB is governed **only** by `hide_tab`, so the per-tick check becomes:

- Each tick, compare the current `hide_tab` value with the last-applied value.
- On change, for every **online** hidden player, re-apply to **all** player
  viewers (no operator exception):
  - `hide_tab` turned **on** → send `ClientboundPlayerInfoRemovePacket(List.of(uuid))`
    to every viewer except the target's own client;
  - `hide_tab` turned **off** → send `ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target))`
    to every viewer.
- This makes toggling `hide_tab` on/off resync TABs correctly.
- `hide_from_operators` changes send **no TAB packets at all** — they only affect
  `/list` delivery and announcement delivery, both of which are stateless (read at
  command/broadcast time). No resync needed.
- Ping and message surfaces are stateless (gamerule read at
  packet/broadcast time) — no resync needed for them.
- Alternatives rejected: a dedicated "gamerule changed" event (none exists in
  vanilla/Fabric API; the per-tick check is the established pattern in this codebase
  and costs one gamerule read per tick).

## Behavior Spec

### Viewer authorization (shared rule — same as today's TAB semantics)

A player viewer is **filtered** when `!isOperator` **OR** `hide_from_operators` is
on. Console / non-player command sources are never filtered (admins see
everything).

### Exception — TAB is absolute for hidden players (final owner rule, supersedes above)

The shared filtered-viewer rule above applies to `/list`, `/list uuids`, and
announcements. It does **NOT** apply to the TAB player list:

- **Every hidden player is removed from the TAB of every player viewer**,
  regardless of whether the viewer is an operator or another hidden player.
- The **only** exception: the hidden player's own client always keeps its own
  entry (existing self-entry behavior).
- `secretplayer.hide_from_operators` **must never** make a hidden player appear in
  anyone's TAB. It only controls operator visibility on the metadata surfaces
  where operators are a distinct viewer class: `/list` and announcements.
  The TAB is governed solely by `secretplayer.hide_tab` + the hidden set.
- Changing any gamerule (including `hide_from_operators`) can never reveal
  hidden players in the TAB — operator-visibility changes re-sync only `/list`
  delivery (which is stateless) and announcement delivery (stateless); they send
  **no** TAB packets.

### Exception — TAB is absolute for hidden players (final owner rule, supersedes above)

The shared filtered-viewer rule above applies to `/list`, `/list uuids`, and
announcements. It does **NOT** apply to the TAB player list:

- **Every hidden player is removed from the TAB of every player viewer**,
  regardless of whether the viewer is an operator or another hidden player.
- The **only** exception: the hidden player's own client always keeps its own
  entry (existing self-entry behavior).
- `secretplayer.hide_from_operators` **must never** make a hidden player appear in
  anyone's TAB. It only controls operator visibility on the metadata surfaces
  where operators are a distinct viewer class: `/list` and announcements.
  The TAB is governed solely by `secretplayer.hide_tab` + the hidden set.
- Changing any gamerule (including `hide_from_operators`) can never reveal
  hidden players in the TAB — operator-visibility changes re-sync only `/list`
  delivery (which is stateless) and announcement delivery (stateless); they send
  **no** TAB packets.

### `/list` & `/list uuids`

- Filtered player + at least one hidden player online: the inject cancels vanilla
  and sends the filtered list — hidden players removed from the names **and** the
  online count (`filtered.size()`). The viewer's own entry is kept (a player always
  sees themselves; matches TAB self-entry behavior).
- Non-filtered source (console, ops by default): vanilla full list, untouched.
- Gated by `hide_list`; when off, behavior is fully vanilla.

### `/secretplayer list [hidden|visible]`

- Default: all online players, one line each:
  `- <name> — ONLINE — <VISIBLE|HIDDEN>` (HIDDEN red, VISIBLE green), built with
  vanilla `Component` formatting and sent via `sendSuccess(broadcast=false)`
  (operator-only, never broadcast to players).
- `list hidden` → only hidden; `list visible` → only visible.
- Summary block: total online, visible count, hidden count, value of
  `hide_from_operators`, and which hiding surfaces are currently active
  (`hide_tab` / `hide_ping` / `hide_list` / `hide_messages` on/off).
- Click events (client-side `ClickEvent.SuggestCommand` only — the suggested
  command still fails the permission check for non-operators, so this is safe by
  construction):
  - visible player's name → suggests `/secretplayer hide <name>`;
  - hidden player's name → suggests `/secretplayer show <name>`.

### `/secretplayer info <player>`

- Operator-only feedback line: name, UUID, online (always, since the argument
  resolves to an online player), hidden (yes/no), operator (yes/no).
- Unknown/offline name → clear failure message (consistent with `hide`/`show`).

### `/secretplayer status`

- Operator-only feedback block: all five gamerule values, hidden-UUID count,
  online player count, state-file name (`secretplayer-hidden.txt`).

### `/secretplayer reload`

- Re-read `secretplayer-hidden.txt` into `HIDDEN` with a safe, two-stage load: validate the entire new set before replacing the current in-memory state; if reading/parsing fails, preserve the previous state and file. Normalize and save only after successful load; trigger a TAB resync to all online players; append an audit entry; operator-only feedback `Reloaded N hidden UUID(s)`.

### Existing commands (kept, with two changes)

- `hide` / `show` / `uuid hide` / `uuid show` — resolution, persistence, and
  error messages unchanged. Changes:
  1. Success feedback uses `broadcast=false` (operator-only) — stops leaking who
     was hidden to every player.
  2. The `ClientboundPlayerInfoRemovePacket` / `createPlayerInitializing` sends
     inside `hideUuid` / `showUuid` happen only when `hide_tab` is on; the state
     update + save + audit entry always happen.
- Tab completion (suggestion providers, op-gated with the parent command):
  - `hide` → suggests online **visible** players;
  - `show` → suggests online **hidden** players;
  - `info` → suggests all online players.
- No duplicate commands are created; everything hangs off the existing
  `secretplayer` root with its `Commands.hasPermission(LEVEL_GAMEMASTERS)` guard.

### Preserved behaviors (unchanged on purpose)

- Hidden players never appear in **anyone else's** TAB, for any viewer (regular,
  operator, or another hidden player) — see the Final TAB Rule below.
- Each viewer always keeps **their own** player-list entry.
- Operators see hidden players in `/list` and announcements by default;
  `hide_from_operators` inverts that for those surfaces only (never for TAB).
- Hiding is UUID-based → immune to name changes; persistence on stop/start with
  atomic write.

## Final TAB Visibility Rule (owner-mandated, 2026-12-24)

Hidden players **never** appear in anyone else's TAB player list. This is absolute
and cannot be overridden by `secretplayer.hide_from_operators`:

| Viewer | Hidden player appears in their TAB? |
|---|---|
| Regular player | No |
| Operator | No |
| Another hidden player | No |
| The hidden player's own account | Only their **own** entry remains visible |

Consequences:

- `hide_from_operators` now affects only the **other** metadata surfaces where
  operator distinction is meaningful: `/list` / `/list uuids` and join/leave/
  advancement announcements. It must **never** cause a hidden player to appear in
  a TAB.
- No sequence of gamerule changes may reveal hidden players in TAB: TAB resync
  packets are driven only by `hide_tab` and by hide/show/reload state changes,
  never by `hide_from_operators`.
- Works for players already online and for players joining later: the login-time
  info-update is filtered per-viewer by the same rule.

## Audit Log

- File: `<world>/secretplayer-audit.txt`, appended, one line per admin action:
  `<ISO-8601 UTC> | actor=<player name or CONSOLE> | action=HIDE|SHOW|RELOAD | target=<name (UUID)>`
- Written on the server thread (all commands run there; `hideUuid`/`showUuid` are
  called from command handlers) — no extra synchronization beyond what
  `SecretPlayerState.save` already has.
- Always on (no toggle). Best-effort: I/O failure logs to stderr like the state
  save, never crashes the command.

## Files to Modify

| File | Change |
|---|---|
| `SecretPlayerGameRules.java` | Register 4 new boolean gamerules (defaults true) via the existing `GameRuleBuilder.forBoolean(...).category(MISC).buildAndRegister(Identifier)` pattern |
| `SecretPlayer.java` | New subcommands `list` (incl. `hidden`/`visible`), `info`, `status`, `reload` + suggestion providers; `hideUuid`/`showUuid` gated by `hide_tab` + operator-only feedback; replace `updateOperatorVisibility` with the generalized visibility-signature resync; audit hooks at every HIDE/SHOW/RELOAD |
| `SecretPlayerState.java` | `reload(server)` (re-read + normalize) and `appendAudit(server, actor, action, target)` helpers |
| new `mixin/ListCommandMixin.java` | `@Mixin(net.minecraft.server.commands.ListPlayersCommand)` — cancellable HEAD-inject on `format(CommandSourceStack, Function)` implementing the filtered list/count per the shared viewer rule, gated by `hide_list` |
| `ServerPacketFilterMixin.java` | Early-out when `hide_tab` is off |
| `ServerStatusPingMixin.java` | Early-out when `hide_ping` is off |
| `PlayerListMessageMixin.java` | Early-out when `hide_messages` is off |
| `secretplayer.mixins.json` | Register `ListCommandMixin` |
| `README.md` | Document new commands, the five gamerules, and the audit log |

No changes to `build.gradle` / `gradle.properties` / loader version / dependencies.

## Verification Plan

1. `gradlew clean build` (JAVA_HOME = JDK 25) — green.
2. `runServer` boot — no mixin errors, state loads, all five gamerules registered
   (visible in `/gamerule` and in `status` output).
3. Console-driven (0 or 1 online player): `/secretplayer list`, `list hidden`,
   `list visible`, `info` (expect clean "not online" path when empty), `status`,
   `reload`; `hide`/`show` with an offline UUID (state-only path); verify audit
   file contents and that success feedback is **not** broadcast.
4. Two-client manual matrix (owner-run, or scripted where noted): non-op viewer's
   TAB, `/list`, `/list uuids`, server-list ping, join/leave/advancement chat, op
   viewer, `hide_from_operators` toggle, each hiding-surface toggle flipped on/off
   and the resulting TAB resync, restart persistence.
5. Ping check can be scripted (raw status request against the dev server) or done
   in a real client's server list.

## Builder Notes / Calls I Made (correctable by owner)

- `hide_list` toggle added even though the owner named only three toggles
  (symmetry with the four surfaces; drop it and the list filter becomes
  unconditional).
- Operator `/list` semantics: operators see the **full** list by default,
  filtered only when `hide_from_operators` is on — consistent with TAB.
- Click actions implemented as `SuggestCommand` only (safe by construction;
  non-ops get a permission failure on execution).
- Audit log is always on, plain-text append in the world dir.
- `reload` = re-read file + normalize + resync + audit.
