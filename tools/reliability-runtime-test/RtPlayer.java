package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A stand-in for a connected player (1.8.1). Since 1.8.1 a {@code FakePlayer} — automation — earns no
 * placement, break or tending credit, so rows about a player's own work cannot use one. This is a plain
 * {@link ServerPlayer} with a connection that sends nothing, never added to the player list, and it keeps
 * the action-bar lines it is shown so a row can check the explanation a player would read.
 */
final class RtPlayer extends ServerPlayer {

    final List<String> actionBar = new ArrayList<>();

    RtPlayer(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        this.connection = new Handler(level.getServer(), this);
    }

    @Override
    public void displayClientMessage(Component message, boolean overlay) {
        if (overlay) {
            actionBar.add(message.getString());
        }
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    private static final class Handler extends ServerGamePacketListenerImpl {
        private static final Connection DUMMY = new Connection(PacketFlow.SERVERBOUND) {
            @Override
            public void setListenerForServerboundHandshake(PacketListener listener) {
            }
        };

        Handler(MinecraftServer server, ServerPlayer player) {
            super(server, DUMMY, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void tick() {
        }

        @Override
        public void send(Packet<?> packet) {
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
        }

        @Override
        public void disconnect(Component reason) {
        }
    }
}
