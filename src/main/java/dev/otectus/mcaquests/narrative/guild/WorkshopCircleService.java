package dev.otectus.mcaquests.narrative.guild;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * In-mod Workshop Circle prototype ({@code mcaquests_workshop_circles}, Runecraft §10 — Guilds).
 *
 * <p>Provides five organic guild standing tiers ({@code GUEST -> APPRENTICE -> MEMBER -> EXAMINER -> STEWARD})
 * advanced via diverse portfolio commissions rather than repetitive flat counts, supports shared
 * bench borrowing for non-members (zero craft-learning lock), and tracks live NPC rival competition.
 */
public final class WorkshopCircleService extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_workshop_circles";
    public static final SavedData.Factory<WorkshopCircleService> FACTORY =
            new SavedData.Factory<>(WorkshopCircleService::new, WorkshopCircleService::load, null);

    public enum CircleRank {
        GUEST(0, 0),
        APPRENTICE(1, 3),
        MEMBER(3, 8),
        EXAMINER(5, 16),
        STEWARD(8, 28);

        private final int minDistinctWorks;
        private final int minPortfolioScore;

        CircleRank(int minDistinctWorks, int minPortfolioScore) {
            this.minDistinctWorks = minDistinctWorks;
            this.minPortfolioScore = minPortfolioScore;
        }

        public int minDistinctWorks() { return minDistinctWorks; }
        public int minPortfolioScore() { return minPortfolioScore; }
    }

    public static final class MemberRecord {
        private final UUID memberId;
        private final String circleId;
        private final boolean npcRival;
        private final Set<String> portfolioCategories = new LinkedHashSet<>();
        private int portfolioPoints;
        private int benchBorrows;
        private CircleRank rank = CircleRank.GUEST;

        public MemberRecord(UUID memberId, String circleId, boolean npcRival) {
            this.memberId = memberId;
            this.circleId = circleId;
            this.npcRival = npcRival;
        }

        public UUID memberId() { return memberId; }
        public String circleId() { return circleId; }
        public boolean isNpcRival() { return npcRival; }
        public Set<String> portfolioCategories() { return Collections.unmodifiableSet(portfolioCategories); }
        public int portfolioPoints() { return portfolioPoints; }
        public int benchBorrows() { return benchBorrows; }
        public CircleRank rank() { return rank; }

        public CircleRank recomputeRank() {
            int distinct = portfolioCategories.size();
            CircleRank next = CircleRank.GUEST;
            for (CircleRank candidate : CircleRank.values()) {
                if (distinct >= candidate.minDistinctWorks && portfolioPoints >= candidate.minPortfolioScore) {
                    next = candidate;
                }
            }
            this.rank = next;
            return next;
        }

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putUUID("member_id", memberId);
            nbt.putString("circle_id", circleId);
            nbt.putBoolean("npc_rival", npcRival);
            nbt.putInt("points", portfolioPoints);
            nbt.putInt("borrows", benchBorrows);
            nbt.putString("rank", rank.name());
            ListTag cats = new ListTag();
            for (String c : portfolioCategories) cats.add(StringTag.valueOf(c));
            nbt.put("categories", cats);
            return nbt;
        }

        public static MemberRecord load(CompoundTag nbt) {
            MemberRecord rec = new MemberRecord(
                    nbt.getUUID("member_id"),
                    nbt.getString("circle_id"),
                    nbt.getBoolean("npc_rival"));
            rec.portfolioPoints = nbt.getInt("points");
            rec.benchBorrows = nbt.getInt("borrows");
            ListTag cats = nbt.getList("categories", Tag.TAG_STRING);
            for (int i = 0; i < cats.size(); i++) rec.portfolioCategories.add(cats.getString(i));
            try {
                rec.rank = CircleRank.valueOf(nbt.getString("rank"));
            } catch (IllegalArgumentException ignored) {
                rec.recomputeRank();
            }
            return rec;
        }
    }

    public record BenchBorrowReceipt(boolean allowed, long feePaid, String reason) {
    }

    private final Map<String, MemberRecord> members = new LinkedHashMap<>();

    public WorkshopCircleService() {
    }

    public static WorkshopCircleService get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static String key(UUID memberId, String circleId) {
        return memberId + "|" + (circleId == null ? "general" : circleId);
    }

    /** Free craft practice is ALWAYS permitted regardless of membership rank. */
    public static boolean canPracticeCraft(@Nullable CircleRank currentRank, String craftDiscipline) {
        return true;
    }

    public synchronized CircleRank recordPortfolioCommission(UUID memberId, String circleId,
                                                           boolean npcRival, String workCategory,
                                                           int qualityPoints) {
        String k = key(memberId, circleId);
        MemberRecord rec = members.computeIfAbsent(k, ignored -> new MemberRecord(memberId, circleId, npcRival));
        if (workCategory != null && !workCategory.isBlank()) {
            rec.portfolioCategories.add(workCategory);
        }
        rec.portfolioPoints += Math.max(1, qualityPoints);
        CircleRank r = rec.recomputeRank();
        setDirty();
        return r;
    }

    public synchronized BenchBorrowReceipt borrowSharedBench(UUID requesterId, String circleId,
                                                             boolean isPractice, long baseBenchFee) {
        MemberRecord rec = members.get(key(requesterId, circleId));
        CircleRank rank = rec == null ? CircleRank.GUEST : rec.rank();
        long fee = isPractice ? 0L : switch (rank) {
            case GUEST -> Math.max(1L, baseBenchFee);
            case APPRENTICE -> Math.max(0L, baseBenchFee / 2L);
            case MEMBER, EXAMINER, STEWARD -> 0L;
        };
        if (rec != null) {
            rec.benchBorrows++;
            setDirty();
        }
        return new BenchBorrowReceipt(true, fee, isPractice ? "free_practice" : "bench_borrow");
    }

    public synchronized Optional<MemberRecord> getMember(UUID memberId, String circleId) {
        return Optional.ofNullable(members.get(key(memberId, circleId)));
    }

    public synchronized List<MemberRecord> competitorsInCircle(String circleId) {
        List<MemberRecord> out = new ArrayList<>();
        for (MemberRecord r : members.values()) {
            if (r.circleId().equals(circleId)) {
                out.add(r);
            }
        }
        out.sort((a, b) -> Integer.compare(b.portfolioPoints(), a.portfolioPoints()));
        return out;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (MemberRecord r : members.values()) list.add(r.save());
        tag.put("members", list);
        return tag;
    }

    public static WorkshopCircleService load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static WorkshopCircleService load(CompoundTag tag) {
        WorkshopCircleService svc = new WorkshopCircleService();
        ListTag list = tag.getList("members", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            MemberRecord r = MemberRecord.load(list.getCompound(i));
            svc.members.put(key(r.memberId(), r.circleId()), r);
        }
        return svc;
    }
}
