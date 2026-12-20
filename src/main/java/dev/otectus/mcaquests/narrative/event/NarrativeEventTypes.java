package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of built-in and mod-registered {@link NarrativeEventType}s.
 */
public final class NarrativeEventTypes {

    private static final Map<ResourceLocation, NarrativeEventType> TYPES = new ConcurrentHashMap<>();

    public static final NarrativeEventType SETTLEMENT_FOUNDED = builtin("settlement_founded", CircumstanceCategory.MIGRATION, 24000L, 1200L, true);
    public static final NarrativeEventType SETTLEMENT_EXPANDED = builtin("settlement_expanded", CircumstanceCategory.INFRASTRUCTURE, 24000L, 1200L, true);
    public static final NarrativeEventType SETTLEMENT_DAMAGED = builtin("settlement_damaged", CircumstanceCategory.INFRASTRUCTURE, 48000L, 600L, true, true, rl("damaged_infrastructure"));
    public static final NarrativeEventType SETTLEMENT_SHORTAGE = builtin("settlement_shortage", CircumstanceCategory.RESOURCE_SHORTAGE, 48000L, 1200L, true, true, rl("resource_shortage"));
    public static final NarrativeEventType TRADE_DISRUPTED = builtin("trade_disrupted", CircumstanceCategory.ECONOMY, 48000L, 1200L, true, true, rl("disrupted_trade_route"));
    public static final NarrativeEventType CARAVAN_ATTACKED = builtin("caravan_attacked", CircumstanceCategory.CONFLICT, 48000L, 600L, true, true, rl("disrupted_trade_route"));
    public static final NarrativeEventType NPC_INJURED = builtin("npc_injured", CircumstanceCategory.HEALTH, 24000L, 600L, false, true, rl("injured_villager"));
    public static final NarrativeEventType NPC_DIED = builtin("npc_died", CircumstanceCategory.FAMILY, 48000L, 200L, true, true, rl("family_difficulty"));
    public static final NarrativeEventType NPC_MARRIED = builtin("npc_married", CircumstanceCategory.SOCIAL, 24000L, 1200L, true, true, rl("community_celebration"));
    public static final NarrativeEventType NPC_PROFESSION_CHANGED = builtin("npc_profession_changed", CircumstanceCategory.PROFESSION, 24000L, 200L, false);
    public static final NarrativeEventType NPC_MIGRATED = builtin("npc_migrated", CircumstanceCategory.MIGRATION, 24000L, 1200L, true, true, rl("refugee_arrival"));
    public static final NarrativeEventType CRIME_COMMITTED = builtin("crime_committed", CircumstanceCategory.CRIME, 48000L, 400L, true, true, rl("criminal_activity"));
    public static final NarrativeEventType CRIMINAL_APPREHENDED = builtin("criminal_apprehended", CircumstanceCategory.CRIME, 24000L, 400L, true);
    public static final NarrativeEventType LEADERSHIP_CHANGED = builtin("leadership_changed", CircumstanceCategory.POLITICS, 48000L, 1200L, true, true, rl("political_instability"));
    public static final NarrativeEventType WAR_DECLARED = builtin("war_declared", CircumstanceCategory.CONFLICT, 72000L, 1200L, true, true, rl("military_conflict"));
    public static final NarrativeEventType PEACE_ESTABLISHED = builtin("peace_established", CircumstanceCategory.POLITICS, 48000L, 1200L, true, true, rl("community_celebration"));
    public static final NarrativeEventType CONSTRUCTION_COMPLETED = builtin("construction_completed", CircumstanceCategory.INFRASTRUCTURE, 24000L, 600L, true);
    public static final NarrativeEventType ARTIFACT_DISCOVERED = builtin("artifact_discovered", CircumstanceCategory.SCHOLARSHIP, 48000L, 1200L, true, true, rl("academic_discovery"));
    public static final NarrativeEventType PROFESSION_MILESTONE = builtin("profession_milestone", CircumstanceCategory.PROFESSION, 24000L, 600L, false, true, rl("professional_ambition"));
    public static final NarrativeEventType RELATIONSHIP_CHANGED = builtin("relationship_changed", CircumstanceCategory.SOCIAL, 24000L, 600L, false);
    public static final NarrativeEventType RELIGIOUS_CELEBRATION = builtin("religious_celebration", CircumstanceCategory.RELIGION, 48000L, 2400L, true, true, rl("religious_celebration"));
    public static final NarrativeEventType QUEST_COMPLETED = builtin("quest_completed", CircumstanceCategory.SOCIAL, 12000L, 100L, false);
    public static final NarrativeEventType QUEST_FAILED = builtin("quest_failed", CircumstanceCategory.SOCIAL, 12000L, 100L, false);
    public static final NarrativeEventType CIRCUMSTANCE_OPENED = builtin("circumstance_opened", CircumstanceCategory.CUSTOM, 12000L, 100L, false);
    public static final NarrativeEventType CIRCUMSTANCE_ESCALATED = builtin("circumstance_escalated", CircumstanceCategory.CUSTOM, 12000L, 100L, false);
    public static final NarrativeEventType CIRCUMSTANCE_PROGRESSED = builtin("circumstance_progressed", CircumstanceCategory.CUSTOM, 12000L, 100L, false);
    public static final NarrativeEventType CIRCUMSTANCE_RESOLVED = builtin("circumstance_resolved", CircumstanceCategory.CUSTOM, 12000L, 100L, false);
    public static final NarrativeEventType HARVEST_FAILED = builtin("harvest_failed", CircumstanceCategory.FOOD_SUPPLY, 48000L, 2400L, true, true, rl("failed_harvest"));
    public static final NarrativeEventType RUIN_DISCOVERED = builtin("ruin_discovered", CircumstanceCategory.EXPLORATION, 48000L, 2400L, true, true, rl("discovered_ruins"));
    public static final NarrativeEventType MOBCOMPAT_CHARACTER_SURRENDERED = builtin("mobcompat_character_surrendered", CircumstanceCategory.CONFLICT, 24000L, 200L, true);
    public static final NarrativeEventType MOBCOMPAT_CHARACTER_REDEEMED = builtin("mobcompat_character_redeemed", CircumstanceCategory.SOCIAL, 48000L, 200L, true);
    public static final NarrativeEventType MOBCOMPAT_SURRENDER_BROKEN = builtin("mobcompat_surrender_broken", CircumstanceCategory.CONFLICT, 24000L, 200L, false);

    private NarrativeEventTypes() {
    }

    public static void bootstrap() {
        // Class initialization populates TYPES deterministically.
    }

    public static NarrativeEventType register(NarrativeEventType type) {
        if (type == null || type.id() == null) {
            throw new IllegalArgumentException("NarrativeEventType requires non-null id");
        }
        TYPES.put(type.id(), type);
        return type;
    }

    public static Optional<NarrativeEventType> get(ResourceLocation id) {
        return id == null ? Optional.empty() : Optional.ofNullable(TYPES.get(id));
    }

    public static Collection<NarrativeEventType> all() {
        Map<ResourceLocation, NarrativeEventType> copy = new LinkedHashMap<>(TYPES);
        return Collections.unmodifiableCollection(copy.values());
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, path);
    }

    private static NarrativeEventType builtin(String path, CircumstanceCategory category,
                                              long ttl, long dedupeWindow, boolean persist) {
        return builtin(path, category, ttl, dedupeWindow, persist, false, rl(path));
    }

    private static NarrativeEventType builtin(String path, CircumstanceCategory category,
                                              long ttl, long dedupeWindow, boolean persist,
                                              boolean opensCircumstance, ResourceLocation defaultCircumstance) {
        return register(new NarrativeEventType(
                rl(path), 1, category, ttl, dedupeWindow, persist, opensCircumstance, defaultCircumstance));
    }
}
