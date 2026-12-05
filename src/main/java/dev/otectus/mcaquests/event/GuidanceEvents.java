package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.quest.guidance.Portals;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers the portals a player actually walks through, as edges of the guidance route graph (1.9.0).
 *
 * <p>An edge is recorded only when the player left from a block of the {@code mcaquests:route_portals}
 * tag: a portal, not a command, a death or another mod's teleport. Both ends are what was observed --
 * where the player stepped in, and where they came out -- and nothing is computed from either. The
 * edge is kept in that player's own quest data ({@code KnownPlaces}), so it belongs to one world and
 * one player and is revalidated against the blocks whenever {@code Portals} offers it.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class GuidanceEvents {

    /** Where a player stood when they started through a portal, until they arrive. */
    private record Departure(ResourceKey<Level> from, BlockPos pos) {
    }

    private static final Map<UUID, Departure> DEPARTURES = new ConcurrentHashMap<>();

    private GuidanceEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)
                || !remember()) {
            return;
        }
        BlockPos at = player.blockPosition();
        if (level.getBlockState(at).is(Portals.ROUTE_PORTALS)
                || level.getBlockState(at.above()).is(Portals.ROUTE_PORTALS)
                || level.getBlockState(at.below()).is(Portals.ROUTE_PORTALS)) {
            DEPARTURES.put(player.getUUID(), new Departure(level.dimension(), at.immutable()));
        } else {
            DEPARTURES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onArrived(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Departure departure = DEPARTURES.remove(player.getUUID());
        if (departure == null || !departure.from().equals(event.getFrom()) || !remember()) {
            return;
        }
        QuestCapabilities.get(player).ifPresent(data -> data.knownPlaces().recordPortal(
                departure.from().location(), departure.pos(), event.getTo().location(),
                player.blockPosition(), player.level().getGameTime()));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        DEPARTURES.remove(event.getEntity().getUUID());
    }

    private static boolean remember() {
        try {
            return McaQuestsConfig.COMMON.guidanceRememberWhereabouts.get();
        } catch (RuntimeException noConfig) {
            return false;
        }
    }
}
