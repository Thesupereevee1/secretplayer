package eevee.secretplayer;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

public final class SecretPlayerGameRules {
    public static final GameRule<Boolean> HIDE_FROM_OPERATORS =
            GameRuleBuilder.forBoolean(false)
                    .category(GameRuleCategory.MISC)
                    .buildAndRegister(
                            Identifier.fromNamespaceAndPath(
                                    "secretplayer",
                                    "hide_from_operators"
                            )
                    );

    // TAB hiding is absolute for all viewers (owner rule): when on, every
    // hidden player is removed from every other player's TAB.
    public static final GameRule<Boolean> HIDE_TAB =
            GameRuleBuilder.forBoolean(true)
                    .category(GameRuleCategory.MISC)
                    .buildAndRegister(
                            Identifier.fromNamespaceAndPath(
                                    "secretplayer",
                                    "hide_tab"
                            )
                    );

    public static final GameRule<Boolean> HIDE_PING =
            GameRuleBuilder.forBoolean(true)
                    .category(GameRuleCategory.MISC)
                    .buildAndRegister(
                            Identifier.fromNamespaceAndPath(
                                    "secretplayer",
                                    "hide_ping"
                            )
                    );

    public static final GameRule<Boolean> HIDE_LIST =
            GameRuleBuilder.forBoolean(true)
                    .category(GameRuleCategory.MISC)
                    .buildAndRegister(
                            Identifier.fromNamespaceAndPath(
                                    "secretplayer",
                                    "hide_list"
                            )
                    );

    public static final GameRule<Boolean> HIDE_MESSAGES =
            GameRuleBuilder.forBoolean(false)
                    .category(GameRuleCategory.MISC)
                    .buildAndRegister(
                            Identifier.fromNamespaceAndPath(
                                    "secretplayer",
                                    "hide_messages"
                            )
                    );

    private SecretPlayerGameRules() {
    }

    public static void initialize() {
        // Calling this method ensures the gamerule is registered.
    }
}