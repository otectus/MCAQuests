package dev.otectus.mcaquests.narrative.fieldwork;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World-unique fieldwork discovery locks and publication outcomes ({@code mcaquests_fieldwork_discoveries},
 * Runecraft §12 / Missing Half of the Sky).
 *
 * <p>Unique landmark discoveries may only be claimed once per world; publication choice then determines
 * whether public carrier routes in {@link RegionalSimulationEngine} shorten their travel time
 * ({@link PublicationChoice#PUBLIC} / {@link PublicationChoice#CARRIER_LICENSE}) or remain unchanged
 * ({@link PublicationChoice#PATRON_RESTRICTED} / {@link PublicationChoice#HELD_PRIVATE}).
 */
public final class FieldworkDiscoverySavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_fieldwork_discoveries";
    public static final SavedData.Factory<FieldworkDiscoverySavedData> FACTORY =
            new SavedData.Factory<>(FieldworkDiscoverySavedData::new, FieldworkDiscoverySavedData::load, null);

    public record DiscoveryRecord(
            String discoveryId,
            UUID discovererUuid,
            String studyMethod,
            PublicationChoice publicationChoice,
            String routeFromSettlement,
            String routeToSettlement,
            long revisedTravelTicks,
            long discoveredAtTick) {

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putString("id", discoveryId);
            nbt.putUUID("discoverer", discovererUuid);
            nbt.putString("method", studyMethod);
            nbt.putString("publication", publicationChoice.serializedName());
            nbt.putString("from", routeFromSettlement);
            nbt.putString("to", routeToSettlement);
            nbt.putLong("travel_ticks", revisedTravelTicks);
            nbt.putLong("time", discoveredAtTick);
            return nbt;
        }

        public static DiscoveryRecord load(CompoundTag nbt) {
            return new DiscoveryRecord(
                    nbt.getString("id"),
                    nbt.getUUID("discoverer"),
                    nbt.getString("method"),
                    PublicationChoice.byName(nbt.getString("publication")),
                    nbt.getString("from"),
                    nbt.getString("to"),
                    nbt.getLong("travel_ticks"),
                    nbt.getLong("time"));
        }
    }

    private final Map<String, DiscoveryRecord> discoveries = new LinkedHashMap<>();

    public FieldworkDiscoverySavedData() {
    }

    public static FieldworkDiscoverySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized boolean isAlreadyDiscovered(String discoveryId) {
        return discoveryId != null && discoveries.containsKey(discoveryId);
    }

    public synchronized Optional<DiscoveryRecord> discovery(String discoveryId) {
        return Optional.ofNullable(discoveries.get(discoveryId));
    }

    /**
     * Atomically locks a world-unique discovery and applies public route speed improvements ONLY when
     * {@code publicationChoice.updatesPublicRoute()} is true.
     */
    public synchronized Optional<DiscoveryRecord> claimUniqueDiscovery(
            @Nullable MinecraftServer server,
            String discoveryId,
            UUID discovererUuid,
            String studyMethod,
            PublicationChoice choice,
            String routeFromSettlement,
            String routeToSettlement,
            long revisedTravelTicks,
            long gameTime) {
        if (discoveryId == null || discoveryId.isBlank() || discovererUuid == null) {
            return Optional.empty();
        }
        if (discoveries.containsKey(discoveryId)) {
            return Optional.empty();
        }
        DiscoveryRecord rec = new DiscoveryRecord(
                discoveryId,
                discovererUuid,
                studyMethod == null ? "trained_reading" : studyMethod,
                choice == null ? PublicationChoice.HELD_PRIVATE : choice,
                routeFromSettlement == null ? "" : routeFromSettlement,
                routeToSettlement == null ? "" : routeToSettlement,
                Math.max(1L, revisedTravelTicks),
                gameTime);
        discoveries.put(discoveryId, rec);
        setDirty();

        if (server != null && rec.publicationChoice().updatesPublicRoute()
                && !rec.routeFromSettlement().isBlank() && !rec.routeToSettlement().isBlank()) {
            RegionalSimulationEngine.get(server).registerRoute(
                    rec.routeFromSettlement(),
                    rec.routeToSettlement(),
                    rec.revisedTravelTicks(),
                    true);
        }
        return Optional.of(rec);
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (DiscoveryRecord rec : discoveries.values()) {
            list.add(rec.save());
        }
        tag.put("discoveries", list);
        return tag;
    }

    public static FieldworkDiscoverySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static FieldworkDiscoverySavedData load(CompoundTag tag) {
        FieldworkDiscoverySavedData data = new FieldworkDiscoverySavedData();
        ListTag list = tag.getList("discoveries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            DiscoveryRecord rec = DiscoveryRecord.load(list.getCompound(i));
            data.discoveries.put(rec.discoveryId(), rec);
        }
        return data;
    }
}
