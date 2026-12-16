package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.ExternalMapPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * A complete, per-viewer replacement for one integration's atlas points (1.7.0).
 *
 * <p>The server has already filtered the points to what this viewer may know; the client only draws
 * them. The whole set is sent each time, so a point missing from a later snapshot is gone.
 */
public record ExternalMapPointsS2CPacket(String owner, List<ExternalMapPoint> points)
        implements CustomPacketPayload {

    /** More than any integration has a reason to show at once; a larger snapshot is refused. */
    public static final int MAX_POINTS = 128;

    public static final Type<ExternalMapPointsS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "external_map_points"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExternalMapPointsS2CPacket> STREAM_CODEC =
            CustomPacketPayload.codec(ExternalMapPointsS2CPacket::encode, ExternalMapPointsS2CPacket::decode);

    public ExternalMapPointsS2CPacket {
        if (owner == null || !owner.matches("[a-z0-9_.-]{1,64}") || points == null || points.size() > MAX_POINTS) {
            throw new IllegalArgumentException("invalid external map snapshot");
        }
        points = List.copyOf(points);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(this.owner, 64);
        buf.writeVarInt(this.points.size());
        for (ExternalMapPoint point : this.points) {
            buf.writeUtf(point.key(), 160);
            buf.writeResourceLocation(point.dimension().location());
            buf.writeBlockPos(point.position());
            buf.writeUtf(point.label(), 128);
            buf.writeEnum(point.kind());
            buf.writeBoolean(point.approximate());
            buf.writeBoolean(point.lastKnown());
        }
    }

    public static ExternalMapPointsS2CPacket decode(RegistryFriendlyByteBuf buf) {
        String owner = buf.readUtf(64);
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_POINTS) {
            throw new IllegalArgumentException("external map snapshot too large");
        }
        List<ExternalMapPoint> points = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String key = buf.readUtf(160);
            ResourceKey<Level> dimension = ExternalMapPoint.dimension(buf.readResourceLocation().toString());
            BlockPos pos = buf.readBlockPos();
            String label = buf.readUtf(128);
            ExternalMapPoint.Kind kind = buf.readEnum(ExternalMapPoint.Kind.class);
            boolean approximate = buf.readBoolean();
            boolean lastKnown = buf.readBoolean();
            points.add(new ExternalMapPoint(key, dimension, pos, label, kind, approximate, lastKnown));
        }
        return new ExternalMapPointsS2CPacket(owner, points);
    }
}
