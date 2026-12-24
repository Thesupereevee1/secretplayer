
package eevee.secretplayer.mixin;

import eevee.secretplayer.SecretPlayer;
import eevee.secretplayer.SecretPlayerState;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerPacketFilterMixin {

    @Shadow
    @Final
    protected Connection connection;

    @Shadow
    protected abstract com.mojang.authlib.GameProfile playerProfile();

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void secretplayer$filterPlayerInfo(
            Packet<?> packet,
            CallbackInfo ci
    ) {
        ClientboundPlayerInfoUpdatePacket replacement =
                secretplayer$filter(packet);

        if (replacement != null) {
            ci.cancel();
            connection.send(replacement);
        }
    }

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void secretplayer$filterPlayerInfoWithCallback(
            Packet<?> packet,
            ChannelFutureListener listener,
            CallbackInfo ci
    ) {
        ClientboundPlayerInfoUpdatePacket replacement =
                secretplayer$filter(packet);

        if (replacement != null) {
            ci.cancel();
            connection.send(replacement, listener);
        }
    }

    private ClientboundPlayerInfoUpdatePacket secretplayer$filter(
            Packet<?> packet
    ) {
        if (!(packet instanceof ClientboundPlayerInfoUpdatePacket update)) {
            return null;
        }

        MinecraftServer server = SecretPlayer.SERVER;
        if (server == null) {
            return null;
        }

        if (!SecretPlayer.hideTab(server)) {
            return null;
        }

        var viewerProfile = playerProfile();
        var viewerId = viewerProfile.id();

        ServerPlayer viewer = server.getPlayerList().getPlayer(viewerId);

        List<ClientboundPlayerInfoUpdatePacket.Entry> filtered =
                update.entries().stream()
                        .filter(entry ->
                                !SecretPlayerState.HIDDEN.contains(entry.profileId())
                                        || entry.profileId().equals(viewerId)
                        )
                        .toList();

        if (filtered.size() == update.entries().size()) {
            return null;
        }

        ClientboundPlayerInfoUpdatePacket replacement =
                new ClientboundPlayerInfoUpdatePacket(
                        update.actions(),
                        List.<ServerPlayer>of()
                );

        ((PlayerInfoUpdatePacketAccessor) (Object) replacement)
                .secretplayer$setEntries(filtered);

        return replacement;
    }
}
