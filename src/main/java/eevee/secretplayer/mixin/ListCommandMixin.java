package eevee.secretplayer.mixin;

import eevee.secretplayer.SecretPlayer;
import eevee.secretplayer.SecretPlayerState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Function;

@Mixin(ListPlayersCommand.class)
public abstract class ListCommandMixin {

    @Inject(
            method = "format",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void secretplayer$filterList(
            CommandSourceStack source,
            Function<ServerPlayer, Component> formatter,
            CallbackInfoReturnable<Integer> cir
    ) {
        MinecraftServer server = source.getServer();

        if (!SecretPlayer.hideList(server)) {
            return;
        }

        boolean hideFromOps = SecretPlayer.hideFromOperators(server);
        boolean isOperator = Commands.LEVEL_GAMEMASTERS.check(source.permissions());

        if (isOperator && !hideFromOps) {
            return; // operators see everyone
        }

        // Filtered count + names
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        List<ServerPlayer> visible = players.stream()
                .filter(p -> !SecretPlayerState.HIDDEN.contains(p.getUUID()))
                .toList();

        Component names = ComponentUtils.formatList(
                visible, p -> formatter.apply(p));
        int count = visible.size();

        source.sendSuccess(() -> Component.translatable(
                "commands.list.players", count, names), false);
        cir.setReturnValue(1);
    }
}