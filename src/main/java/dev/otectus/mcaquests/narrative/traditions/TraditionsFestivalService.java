package dev.otectus.mcaquests.narrative.traditions;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Regional traditions, council-voted customs, faith/secular parity, and scarcity-aware gatherings
 * ({@code mcaquests_traditions}, Runecraft §14 / T15).
 *
 * <p>Implements the four canonical traditions:
 * <ul>
 *   <li>{@code first_crossing} — seasonal bridge/road opening observance;</li>
 *   <li>{@code open_benches} — communal craft sharing across guilds &amp; non-members;</li>
 *   <li>{@code long_table} — {@link SupplyCheckedGathering} that preserves protected food reserves
 *       and pivots seamlessly from feast -&gt; modest stew -&gt; mutual-aid soup under scarcity;</li>
 *   <li>{@code night_of_names} — remembrance &amp; secular community parity alongside optional Runic Gods.</li>
 * </ul>
 */
public final class TraditionsFestivalService extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_traditions";
    public static final SavedData.Factory<TraditionsFestivalService> FACTORY =
            new SavedData.Factory<>(TraditionsFestivalService::new, TraditionsFestivalService::load, null);

    public enum CanonicalTradition {
        FIRST_CROSSING("first_crossing"),
        OPEN_BENCHES("open_benches"),
        LONG_TABLE("long_table"),
        NIGHT_OF_NAMES("night_of_names");

        private final String id;

        CanonicalTradition(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public enum LongTableMode {
        ABUNDANT_FEAST("abundant_feast", 6),
        MODEST_STEW("modest_stew", 2),
        MUTUAL_AID_SOUP("mutual_aid_soup", 1);

        private final String serializedName;
        private final int surplusDrawPerGuest;

        LongTableMode(String serializedName, int surplusDrawPerGuest) {
            this.serializedName = serializedName;
            this.surplusDrawPerGuest = surplusDrawPerGuest;
        }

        public String serializedName() {
            return serializedName;
        }

        public int surplusDrawPerGuest() {
            return surplusDrawPerGuest;
        }
    }

    public record SupplyCheckedGathering(
            String settlementId,
            LongTableMode mode,
            int attendees,
            int drawFromStorehouse,
            int protectedReserveRemaining,
            int standingDelta,
            boolean secularParityEligible) {
    }

    public record SecularServiceParity(
            String serviceId,
            boolean runicGodsPresent,
            int faithStandingDelta,
            int secularStandingDelta) {
    }

    private final Map<String, Set<String>> councilCustomsBySettlement = new LinkedHashMap<>();
    private final List<String> gatheringHistory = new ArrayList<>();

    public TraditionsFestivalService() {
    }

    public static TraditionsFestivalService get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Evaluates a {@code Long Table} gathering against physical food stock minus {@code protectedReserve}.
     * Protected food reserves are NEVER consumed for festival splendor.
     */
    public synchronized SupplyCheckedGathering holdLongTableGathering(
            String settlementId,
            int physicalFoodUnits,
            int protectedReserve,
            int attendees,
            boolean faithServicePresent) {
        int safeReserve = Math.max(0, protectedReserve);
        int safeStock = Math.max(0, physicalFoodUnits);
        int surplus = Math.max(0, safeStock - safeReserve);
        int guests = Math.max(1, attendees);

        LongTableMode mode;
        int requested;
        if (surplus >= guests * LongTableMode.ABUNDANT_FEAST.surplusDrawPerGuest()) {
            mode = LongTableMode.ABUNDANT_FEAST;
            requested = guests * mode.surplusDrawPerGuest();
        } else if (surplus >= guests * LongTableMode.MODEST_STEW.surplusDrawPerGuest()) {
            mode = LongTableMode.MODEST_STEW;
            requested = guests * mode.surplusDrawPerGuest();
        } else {
            mode = LongTableMode.MUTUAL_AID_SOUP;
            requested = Math.min(surplus, guests * mode.surplusDrawPerGuest());
        }
        int draw = Math.min(surplus, requested);
        int remainingStock = safeStock - draw;
        // Remaining reserve untouched whenever safeStock >= safeReserve; never drops below min(safeStock, safeReserve).
        int reserveAfter = Math.min(safeReserve, remainingStock);
        int standing = switch (mode) {
            case ABUNDANT_FEAST -> 6;
            case MODEST_STEW -> 5;
            case MUTUAL_AID_SOUP -> 6; // Mutual aid solidarity earns warm communal respect under scarcity.
        };
        gatheringHistory.add(settlementId + ":" + mode.serializedName() + ":" + draw);
        if (gatheringHistory.size() > 64) {
            gatheringHistory.remove(0);
        }
        setDirty();
        return new SupplyCheckedGathering(settlementId, mode, guests, draw, reserveAfter, standing, true);
    }

    /**
     * Faith &amp; secular parity: players participating via secular civic service receive identical
     * civic dignity and Night of Names / civic standing progression whether or not Runic Gods is active.
     */
    public static SecularServiceParity evaluateServiceParity(boolean runicGodsLoaded, String serviceId, int baseDelta) {
        int faith = runicGodsLoaded ? baseDelta : 0;
        return new SecularServiceParity(serviceId, runicGodsLoaded, faith, baseDelta);
    }

    public synchronized boolean adoptCouncilCustom(String settlementId, String customId) {
        if (settlementId == null || settlementId.isBlank() || customId == null || customId.isBlank()) {
            return false;
        }
        boolean added = councilCustomsBySettlement
                .computeIfAbsent(settlementId, k -> new LinkedHashSet<>())
                .add(customId);
        if (added) {
            setDirty();
        }
        return added;
    }

    public synchronized Set<String> customsForSettlement(String settlementId) {
        return Set.copyOf(councilCustomsBySettlement.getOrDefault(settlementId, Set.of()));
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        CompoundTag mapTag = new CompoundTag();
        councilCustomsBySettlement.forEach((s, set) -> {
            ListTag l = new ListTag();
            set.forEach(c -> l.add(StringTag.valueOf(c)));
            mapTag.put(s, l);
        });
        tag.put("customs", mapTag);
        ListTag hist = new ListTag();
        gatheringHistory.forEach(h -> hist.add(StringTag.valueOf(h)));
        tag.put("history", hist);
        return tag;
    }

    public static TraditionsFestivalService load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static TraditionsFestivalService load(CompoundTag tag) {
        TraditionsFestivalService svc = new TraditionsFestivalService();
        CompoundTag mapTag = tag.getCompound("customs");
        for (String s : mapTag.getAllKeys()) {
            ListTag l = mapTag.getList(s, Tag.TAG_STRING);
            Set<String> set = new LinkedHashSet<>();
            for (int i = 0; i < l.size(); i++) set.add(l.getString(i));
            svc.councilCustomsBySettlement.put(s, set);
        }
        ListTag hist = tag.getList("history", Tag.TAG_STRING);
        for (int i = 0; i < hist.size(); i++) svc.gatheringHistory.add(hist.getString(i));
        return svc;
    }
}
