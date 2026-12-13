package dev.otectus.mcaquests.narrative.director;

import dev.otectus.mcaquests.McaQuestsConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, deterministic multi-factor narrative weighting calculator with a guaranteed discovery floor
 * so players always remain exposed to professions, relationships, and lifestyles outside their current focus.
 */
public final class NarrativeWeights {

    /** Floor applied to variety/discovery so non-matching lifestyles retain a meaningful chance. */
    public static final double MINIMUM_DISCOVERY_FLOOR = 0.25;

    public record WeightFactor(String name, double multiplier, String note) {
    }

    public record WeightResult(double totalWeight, List<WeightFactor> breakdown) {
    }

    public record Context(
            int severity,
            int urgency,
            boolean motivationMatch,
            boolean settlementConditionMatch,
            boolean playerProfessionMatch,
            boolean skillOrClassMatch,
            int npcHearts,
            int villageReputation,
            boolean recentHistoryReinforces,
            boolean exactCircumstanceMatch,
            double distanceBlocks,
            int recentSameArchetypeCount,
            int activeUnresolvedStories,
            boolean combatOriented) {

        public static Context baseline(int severity, int urgency, boolean combatOriented) {
            return new Context(severity, urgency, false, true, false, false,
                    0, 0, false, true, 0.0, 0, 1, combatOriented);
        }
    }

    private NarrativeWeights() {
    }

    public static WeightResult evaluate(StoryArchetypeDefinition def, Context ctx) {
        double combatWeight = ctx.combatOriented()
                ? McaQuestsConfig.COMMON.combatOpportunityWeight.get()
                : McaQuestsConfig.COMMON.nonCombatOpportunityWeight.get();
        return evaluate(def, ctx, combatWeight);
    }

    public static WeightResult evaluate(StoryArchetypeDefinition def, Context ctx, double combatVsNonCombatScale) {
        List<WeightFactor> factors = new ArrayList<>(14);
        double w = Math.max(1.0, def.baseWeight());

        // 1. Local need & severity
        double needFactor = 0.7 + (Math.max(0, Math.min(100, ctx.severity())) / 100.0) * 1.1;
        factors.add(new WeightFactor("local_need", needFactor, "severity=" + ctx.severity()));
        w *= needFactor;

        // 2. NPC motivation alignment
        double motFactor = ctx.motivationMatch() ? 1.35 : 0.95;
        factors.add(new WeightFactor("npc_motivation", motFactor, ctx.motivationMatch() ? "aligned" : "neutral"));
        w *= motFactor;

        // 3. Settlement conditions
        double settlementFactor = ctx.settlementConditionMatch() ? 1.15 : 0.75;
        factors.add(new WeightFactor("settlement_condition", settlementFactor,
                ctx.settlementConditionMatch() ? "matched" : "indirect"));
        w *= settlementFactor;

        // 4. Player interest & profession (boosted when aligned, NEVER zeroed when misaligned)
        double interestFactor = ctx.playerProfessionMatch() ? 1.25 : 0.85;
        factors.add(new WeightFactor("player_interest", interestFactor,
                ctx.playerProfessionMatch() ? "aligned" : "discovery_eligible"));
        w *= interestFactor;

        // 5. Relevant skills & abilities
        double skillFactor = ctx.skillOrClassMatch() ? 1.20 : 0.95;
        factors.add(new WeightFactor("skills_and_abilities", skillFactor, ctx.skillOrClassMatch() ? "matched" : "open"));
        w *= skillFactor;

        // 6. Existing relationships
        double relFactor = ctx.npcHearts() >= 50 ? 1.30 : (ctx.npcHearts() >= 15 ? 1.12 : 1.0);
        factors.add(new WeightFactor("relationships", relFactor, "hearts=" + ctx.npcHearts()));
        w *= relFactor;

        // 7. Reputation
        double repFactor = ctx.villageReputation() >= 150 ? 1.25 : (ctx.villageReputation() >= 25 ? 1.10 : 1.0);
        factors.add(new WeightFactor("reputation", repFactor, "rep=" + ctx.villageReputation()));
        w *= repFactor;

        // 8. Recent historical continuity
        double histFactor = ctx.recentHistoryReinforces() ? 1.30 : 1.0;
        factors.add(new WeightFactor("recent_history", histFactor, ctx.recentHistoryReinforces() ? "callback" : "none"));
        w *= histFactor;

        // 9. Narrative relevance
        double relvFactor = ctx.exactCircumstanceMatch() ? 1.50 : 0.80;
        factors.add(new WeightFactor("narrative_relevance", relvFactor,
                ctx.exactCircumstanceMatch() ? "direct" : "tangential"));
        w *= relvFactor;

        // 10. Urgency
        double urgencyFactor = 0.85 + (Math.max(0, Math.min(100, ctx.urgency())) / 100.0) * 0.65;
        factors.add(new WeightFactor("urgency", urgencyFactor, "urgency=" + ctx.urgency()));
        w *= urgencyFactor;

        // 11. Geographic proximity
        double proxFactor = ctx.distanceBlocks() <= 64.0 ? 1.15
                : (ctx.distanceBlocks() <= 256.0 ? 1.0 : 0.75);
        factors.add(new WeightFactor("geographic_proximity", proxFactor,
                "dist=" + Math.round(ctx.distanceBlocks())));
        w *= proxFactor;

        // 12. Variety, repetition avoidance & guaranteed discovery floor
        double repPenalty = Math.max(MINIMUM_DISCOVERY_FLOOR, Math.pow(0.65, Math.max(0, ctx.recentSameArchetypeCount())));
        factors.add(new WeightFactor("variety_and_discovery", repPenalty,
                "recentCount=" + ctx.recentSameArchetypeCount()));
        w *= repPenalty;

        // 13. Existing unresolved stories pressure
        double unresolvedFactor = ctx.activeUnresolvedStories() > 6 ? 0.75 : 1.0;
        factors.add(new WeightFactor("unresolved_stories", unresolvedFactor,
                "unresolved=" + ctx.activeUnresolvedStories()));
        w *= unresolvedFactor;

        double lifestyleScale = Math.max(MINIMUM_DISCOVERY_FLOOR, combatVsNonCombatScale);
        factors.add(new WeightFactor("lifestyle_balance", lifestyleScale,
                ctx.combatOriented() ? "combat" : "noncombat"));
        w *= lifestyleScale;

        double finalWeight = Math.max(MINIMUM_DISCOVERY_FLOOR, w);
        return new WeightResult(finalWeight, List.copyOf(factors));
    }
}
