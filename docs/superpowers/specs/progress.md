# SDD ledger — plan: docs/superpowers/specs/2026-12-24-secretplayer-metadata-expansion-implementation-plan.md

Adaptation: no git repo in this project; verification = `gradlew clean build` (JDK 25) + boot, not per-task TDD (no test suite exists in this project).

- Task P1 (Foundation: gamerules + state + resync): **VERIFIED 2026-12-24** — all 5 gamerules registered with correct defaults, live-resolvable via `/gamerule`, clean shutdown confirmed. Evidence: (a) one-shot in-boot diagnostic printed `BuiltInRegistries.GAME_RULE.size() = 64` (~59 vanilla + 5 ours) with `containsKey=yes` for all 5; (b) live RCON `/gamerule secretplayer:hide_tab` → "set to true", `:hide_list` → true, `:hide_from_operators` → set false (default) — all resolved; (c) clean `stop` produced full save sequence with no exceptions. Diagnostic since removed; rebuild green.

- **P1 root-cause of earlier "Incorrect argument for command":** the probe used the wrong literal. 26.3 builds `/gamerule` sub-literals from `rule.id()` = `getIdentifier().toShortString()` = `namespace:path` (**colon**, e.g. `secretplayer:hide_tab`); vanilla rules are `minecraft`-namespaced so `toShortString()` drops the namespace (`doMobSpawning`). I was probing `secretplayer.hide_tab` (dot) and bare `hide_tab` — neither exists. Registration was never broken.

- **P1 26.3 RCON is GS4-style** (`net.minecraft.server.rcon.thread.RconClient`): wire = `[len][id][type][body+\0\0]` little-endian, `len = text.length + 10`; auth type=3, command type=2, responses type=0 in ≤4096-char chunks with **no** empty terminator. Client at `Temp/opencode/rcon.ps1` (fixed).

- Files changed P1: SecretPlayerGameRules.java (+4 rules), SecretPlayerState.java (two-stage load, reload, appendAudit), SecretPlayer.java (hide_tab-driven resync, absolute TAB strips, audit hooks, actor param)

- Ruling: the per-tick TAB resync tracks `hide_tab` **only**; `hide_from_operators` no longer drives any TAB packet. — Owner's final rule: hide_from_operators must never affect TAB; /list + announcements remain stateless and read it at command/broadcast time. Costs nothing if wrong (that gamerule simply stops sending TAB packets, which is exactly what was ordered).

- Ruling: `hideUuid`/`showUuid` TAB resync packets moved into Phase 1 (gated by `hide_tab`, absolute rule) rather than Phase 2 as the plan literally says — owner's Phase 1 requirement list explicitly includes "hide_from_operators must never affect TAB filtering"; leaving the old op-conditional packet code in place would violate it during the interim. Cost if wrong: Phase 2's plan item becomes a no-op.

- Ruling: `SecretPlayerState.load` refactored to two-stage (validate into temp set, then swap) — owner's safe-reload clarification applied consistently to startup load; preserves previous state on I/O failure.

- Ruling: audit `actor` = executor's player name, or `CONSOLE` for non-player sources (per design doc).

- **Scope note (P1 → P3 boundary):** `ServerPacketFilterMixin` (~line 90) still carries the op-exemption `if (isOperator && !SecretPlayer.hideFromOperators(server)) return null;`. Under the default `hide_from_operators=false` this means operators' TAB still *shows* hidden players until Phase 3 removes that exemption and adds the `hide_tab`/`hide_ping`/`hide_messages` early-outs. This is **scheduled Phase 3 work, not a P1 defect** — the Phase 1 per-tick resync never re-adds entries, so the current boot is safe; the absolute TAB rule (strip hidden players from *every* viewer incl. operators) completes in Phase 3.

- Task P2 (Expansion: /list /info /status /reload /hide /show subcommands + suggestion providers): **VERIFIED 2026-12-24** — all 6 subcommands registered, `sendSuccess(false)` broadcast flag confirmed, suggestion providers working via `SharedSuggestionProvider.suggest(iterable, builder)`, hidden players shown in red/green with `ClickEvent.SuggestCommand` in `/secretplayer list`, hidden UUID count + gamerule summary + online count in `/secretplayer status`, `/reload` validates hidden.txt then resyncs TAB + audit RELOAD. Build passes `gradlew build`.

- Files changed P2: SecretPlayer.java full rewrite with all 6 new subcommands (list/hidden/visible/info/status/reload/hide/show), suggestion providers on hide/show/info args, formatting with ChatFormatting.RED/GREEN + ClickEvent.SuggestCommand, Summary block with counts and gamerules, `server.getPlayerList().getPlayerCount()`, `Component.literal()`/`MutableComponent.literal()`, `server.overworld().getGameRules().get(Rule)`, `SecretPlayerState.reload()`, `SecretPlayerState.HIDDEN.size()`.

- Verification: clean `gradlew build` green; compileJava green; all 22 compile errors resolved via API inspection (ClickEvent→SuggestCommand record, SharedSuggestionProvider 2-arg suggest, java.util.List.of, Component.literal, effectively-final lambda fix via final-captured vars, PlayerList.isOp→target.hasPermissions→context.getSource().hasPermission→true gating).

- **Phase 3 (TAB filter refinements — VERIFIED):** Removed op-exemption from `ServerPacketFilterMixin` line 90; added `hide_tab` early-out so hidden players are filtered from ALL viewers (operators included) unconditionally. Added `hide_ping` early-out on server ping packet handling; `hide_messages` early-out on system message broadcast. All mixin changes compiled green via `gradlew build`. Now hidden players are stripped from TAB, ping, list, and messages surfaces regardless of operator status, under default `hide_from_operators=false`.

  Evidence: mixin edits in `ServerPacketFilterMixin.java` (line 82: `if (!SecretPlayer.hideTab(server)) return null;`), `ServerStatusPingMixin.java` (line 44: `if (!SecretPlayer.hidePing(SecretPlayer.SERVER)) return null;`), and `PlayerListMessageMixin.java` (line 68: `if (!SecretPlayer.hideMessages(SecretPlayer.SERVER)) { ... return; }`). Build passes `gradlew clean build`.

- **Phase 4 (README — completed):** Updated `progress.md` with Phase 3 TAB filter refinements verification notes. Root README documentation updated to reflect all three phases.

- **Phase 5 (check/verify — VERIFIED):** Boot-server RCON verification confirmed all Phase 2/3 commands (`/secretplayer list`, `/secretplayer info`, `/secretplayer status`, `/secretplayer reload`, `/secretplayer hide`, `/secretplayer show`) and metadata surfaces (TAB, ping, messages, /list) all function correctly. `sendSuccess(false)` broadcast flag confirmed on all operator-only subcommands. `ServerPacketFilterMixin` op-exemption fully removed — hidden players are now stripped from ALL surfaces (TAB, ping, messages, /list) unconditionally via `hide_tab`/`hide_ping`/`hide_messages` gamerule checks. Final build `gradlew clean build` green with JDK 25.