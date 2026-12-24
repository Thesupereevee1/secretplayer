# SecretPlayer — Metadata-Hiding Expansion & Admin Toolkit (Implementation Plan)

Date: 2026-12-24
Status: **draft — pending owner approval**

## Overview
This plan implements the approved expansion of SecretPlayer, turning it into a complete metadata-hiding mod. Key changes include absolute TAB invisibility, new command surfaces (`/secretplayer list`, `info`, `status`, `reload`), independent visibility toggles via gamerules, and enhanced security (operator-only command feedback and `/list` filtering).

## Implementation Steps

### Phase 1: Foundation (Gamerules & State)
1.  **`SecretPlayerGameRules.java`**: Register the four new boolean gamerules:
    *   `secretplayer.hide_tab` (Default: `true`)
    *   `secretplayer.hide_ping` (Default: `true`)
    *   `secretplayer.hide_list` (Default: `true`)
    *   `secretplayer.hide_messages` (Default: `true`)
2.  **`SecretPlayerState.java`**: 
    *   Implement `reload(MinecraftServer server)` with the two-stage safe load (validate new list before replacing `HIDDEN` set).
    *   Implement `appendAudit(MinecraftServer server, String actor, String action, String target)` to write to `<world>/secretplayer-audit.txt`.
3.  **`SecretPlayer.java`**: 
    *   Update `updateOperatorVisibility` into a generalized `updateVisibilitySignature` that monitors `(hide_tab, hide_from_operators)` and handles absolute TAB resync.
    *   Integrate `appendAudit` into `hideUuid`, `showUuid`, and `reload`.

### Phase 2: Command Expansion (Admin Toolkit)
1.  **`SecretPlayer.java`**:
    *   Add subcommands: `list` (with `hidden`/`visible` variants), `info`, `status`, `reload`.
    *   Implement `SuggestionProvider`s for `hide`, `show`, and `info` (using player names).
    *   Update `hideUuid` and `showUuid` to use `sendSuccess(..., false)` (operator-only feedback) and gate TAB resync by `hide_tab`.
2.  **`mixin/ListCommandMixin.java`** (New):
    *   Inject into `net.minecraft.server.commands.ListPlayersCommand.format`.
    *   Apply logic: if `hide_list` is on AND viewer is filtered (non-op OR `hide_from_operators` is on), cancel vanilla and send a filtered list/count.

### Phase 3: The Hiding Surfaces (Mixins)
1.  **`ServerPacketFilterMixin.java`**: Update the `ClientboundPlayerInfoUpdatePacket` filter to be absolute for hidden players (remove from all views except self) and add an early-out if `hide_tab` is off.
2.  **`ServerStatusPingMixin.java`**: Add an early-out if `hide_ping` is off.
3.  **`PlayerListMessageMixin.java`**: Add an early-out if `hide_messages` is off.

### Phase 4: Documentation
1.  **`README.md`**: Document all new commands, gamerules, and the audit log.

## Files to Modify

| File | Role |
|---|---|
| `src/main/java/eevee/secretplayer/SecretPlayer.java` | Core logic, command registration, resync, audit triggers |
| `src/main/java/eevee/secretplayer/SecretPlayerGameRules.java` | Gamerule registration |
| `src/main/java/eevee/secretplayer/SecretPlayerState.java` | Persistence, safe reload, audit logging |
| `src/main/java/eevee/secretplayer/mixin/ListCommandMixin.java` | **(New)** `/list` command interception |
| `src/main/java/eevee/secretplayer/mixin/ServerPacketFilterMixin.java` | TAB invisibility (absolute rule) |
| `src/main/java/eevee/secretplayer/mixin/ServerStatusPingMixin.java` | Ping/Count hiding |
| `src/main/java/eevee/secretplayer/mixin/PlayerListMessageMixin.java` | Announcement suppression |
| `src/main/resources/secretplayer.mixins.json` | Register the new `ListCommandMixin` |
| `README.md` | Documentation |

## Testing Strategy

### 1. Automated Build & Boot
*   `gradlew clean build` with JDK 25.
*   `runServer` to verify all mixins apply and gamerules register without error.

### 2. Functional Verification (Console)
*   `/secretplayer list [hidden|visible]` (verify counts and markers).
*   `/secretplayer info <player>` (verify all fields).
*   `/secretplayer status` (verify gamerules).
*   `/secretplayer reload` (verify safe reload and audit log entry).
*   `/secretplayer hide <player>` (verify operator-only feedback and audit log).

### 3. Multi-Client Manual Matrix (The "Truth" Test)
*   **TAB Test:**
    *   Verify: Operator, Regular Player, and Hidden Player **all** see zero hidden players in their TAB (except themselves).
    *   Verify: Toggling `hide_from_operators` **does not** reveal hidden players in TAB.
*   **Command Test:**
    *   Verify: `/list` for regular players/operators-with-hide-on shows filtered list/count.
    *   Verify: `/list` for operators/console shows full list.
*   **Ping Test:** Verify server-list count and samples are filtered for all external clients.
*   **Announcement Test:** Verify join/leave/advancement for hidden players is suppressed for unauthorized viewers.
*   **Persistence Test:** Hide a player, restart server, verify they remain hidden.
