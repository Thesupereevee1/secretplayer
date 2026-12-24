
package eevee.secretplayer.mixin;

import eevee.secretplayer.SecretPlayer;
import eevee.secretplayer.SecretPlayerState;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.status.ClientboundStatusResponsePacket;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerStatusPacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Mixin(ServerStatusPacketListenerImpl.class)
public abstract class ServerStatusPingMixin {
    @Shadow @Final private Connection connection;
    @Shadow @Final private ServerStatus status;
    @Shadow private boolean hasRequestedStatus;

    @Inject(
            method = "handleStatusRequest",
            at = @At("HEAD"),
            cancellable = true
    )
    private void secretplayer$hidePlayersFromPing(
            ServerboundStatusRequestPacket packet,
            CallbackInfo ci
    ) {
        if (hasRequestedStatus) {
            return;
        }

        if (!SecretPlayer.hidePing(SecretPlayer.SERVER)) {
            return;
        }

        Optional<ServerStatus.Players> optional = status.players();
        if (optional.isEmpty()) {
            return;
        }

        MinecraftServer server = SecretPlayer.SERVER;
        if (server == null) {
            return;
        }

        ServerStatus.Players players = optional.get();

        Set<UUID> onlineHidden = server.getPlayerList()
                .getPlayers()
                .stream()
                .map(player -> player.getUUID())
                .filter(SecretPlayerState.HIDDEN::contains)
                .collect(Collectors.toSet());

        if (onlineHidden.isEmpty()) {
            return;
        }

        var filteredSample = players.sample().stream()
                .filter(profile -> !onlineHidden.contains(profile.id()))
                .toList();

        int hiddenCount = onlineHidden.size();
        int filteredOnline = Math.max(
                0,
                players.online() - hiddenCount
        );

        ServerStatus.Players filteredPlayers =
                new ServerStatus.Players(
                        players.max(),
                        filteredOnline,
                        filteredSample
                );

        ServerStatus filteredStatus = new ServerStatus(
                status.description(),
                Optional.of(filteredPlayers),
                status.version(),
                status.favicon(),
                status.enforcesSecureChat()
        );

        hasRequestedStatus = true;
        connection.send(
                new ClientboundStatusResponsePacket(filteredStatus)
        );
        ci.cancel();
    }
}
