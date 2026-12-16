package dev.otectus.mcaquests.quest.reputation;

import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.compat.KingdomIntegration;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicFact;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Unified read/write facade across all six Runecraft §08 standing audiences.
 *
 * <p>Enforces institutional independence:
 * <ul>
 *   <li>{@code ROYAL_AUTHORITY} distrusted standing requires a named guarantor for public contracts rather
 *       than imposing criminal punishment without evidence;</li>
 *   <li>{@code FOREIGN_KINGDOM} defaults to {@code "unknown"} / ordinary newcomer terms until attributed
 *       news crosses borders.</li>
 * </ul>
 */
public final class AudienceStandingService {

    public record ContractEligibility(boolean allowed, boolean requiresGuarantor, String tierId, int score, String reasonKey) {
    }

    private AudienceStandingService() {
    }

    public static int getScore(MinecraftServer server, ServerPlayer player, StandingAudience audience,
                               @Nullable QuestReputation.Community community, @Nullable String scopeId) {
        if (player == null || audience == null) {
            return 0;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        int localStored = data == null ? 0 : data.audienceStanding(keyFor(audience, scopeId));
        return switch (audience) {
            case LOCAL_COMMUNITY -> {
                if (server != null && community != null) {
                    yield QuestReputation.score(server, player.getUUID(), community);
                }
                yield localStored;
            }
            case ROYAL_AUTHORITY -> {
                if (KingdomIntegration.available() && scopeId != null && !scopeId.isBlank()) {
                    try {
                        ResourceLocation fid = ResourceLocation.tryParse(scopeId);
                        if (fid != null) {
                            yield localStored;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                yield localStored;
            }
            case FOREIGN_KINGDOM -> {
                if (server != null && scopeId != null && !scopeId.isBlank()) {
                    long now = server.overworld().getGameTime();
                    List<EpistemicFact> known = EpistemicLedgerSavedData.get(server)
                            .queryKnownBySpeaker(null, scopeId, now);
                    boolean newsArrived = known.stream().anyMatch(f -> player.getUUID().equals(f.subjectPlayerId()));
                    if (!newsArrived) {
                        yield 0; // Foreign realms default to unknown/newcomer until attributed news crosses borders.
                    }
                }
                yield localStored;
            }
            case CRIMINAL_UNDERWORLD -> {
                if (CrimeBridge.isAvailable()) {
                    // Criminal underworld score tracks independent broker trust rather than lawful bounty standing.
                    yield localStored;
                }
                yield localStored;
            }
            case ARTISAN_GUILD, RELIGIOUS_INSTITUTION -> localStored;
        };
    }

    public static int addScore(MinecraftServer server, ServerPlayer player, StandingAudience audience,
                               @Nullable QuestReputation.Community community, @Nullable String scopeId, int delta) {
        if (player == null || audience == null || delta == 0) {
            return getScore(server, player, audience, community, scopeId);
        }
        if (audience == StandingAudience.LOCAL_COMMUNITY && server != null && community != null) {
            return QuestReputation.award(dev.otectus.mcaquests.compat.ReputationAward
                    .builder(server, player.getUUID(), community.dimension(), community.villageId(), QuestReputation.SOURCE)
                    .delta(delta)
                    .build());
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return 0;
        }
        return data.addAudienceStanding(keyFor(audience, scopeId), delta);
    }

    public static String tierIdFor(int score) {
        ReputationTierSet ladder = ReputationTiers.getDefault();
        return ladder.tierFor(score).id();
    }

    /** Foreign kingdom inspects whether attributed news has arrived; otherwise reports "unknown". */
    public static String foreignKingdomStatus(MinecraftServer server, UUID playerUuid, String foreignKingdomId, long nowTick) {
        if (server == null || foreignKingdomId == null || foreignKingdomId.isBlank()) {
            return "unknown";
        }
        List<EpistemicFact> facts = EpistemicLedgerSavedData.get(server)
                .queryKnownBySpeaker(null, foreignKingdomId, nowTick);
        boolean newsCrossedBorder = facts.stream().anyMatch(f -> playerUuid != null && playerUuid.equals(f.subjectPlayerId()));
        if (!newsCrossedBorder) {
            return "unknown";
        }
        ServerPlayer player = playerUuid == null ? null : server.getPlayerList().getPlayer(playerUuid);
        if (player == null) {
            return "known";
        }
        return tierIdFor(getScore(server, player, StandingAudience.FOREIGN_KINGDOM, null, foreignKingdomId));
    }

    /**
     * Evaluates Royal Authority contract eligibility: a "distrusted" player must name a guarantor rather
     * than facing criminal detention without evidence (Runecraft §08).
     */
    public static ContractEligibility checkRoyalContractEligibility(int royalScore, String minTierWithoutGuarantor,
                                                                    @Nullable String guarantorName) {
        String tierId = tierIdFor(royalScore);
        boolean distrusted = royalScore < 0 || "distrusted".equals(tierId) || "infamous".equals(tierId);
        if (distrusted && (guarantorName == null || guarantorName.isBlank())) {
            return new ContractEligibility(false, true, tierId, royalScore,
                    "mcaquests.audience.royal.guarantor_required");
        }
        return new ContractEligibility(true, distrusted, tierId, royalScore, "");
    }

    public static Map<StandingAudience, Integer> snapshotAll(MinecraftServer server, ServerPlayer player,
                                                             @Nullable QuestReputation.Community community) {
        Map<StandingAudience, Integer> map = new EnumMap<>(StandingAudience.class);
        for (StandingAudience a : StandingAudience.values()) {
            map.put(a, getScore(server, player, a, community, null));
        }
        return map;
    }

    public static String keyFor(StandingAudience audience, @Nullable String scopeId) {
        return scopeId == null || scopeId.isBlank()
                ? audience.serializedName()
                : audience.serializedName() + ":" + scopeId.trim();
    }
}
