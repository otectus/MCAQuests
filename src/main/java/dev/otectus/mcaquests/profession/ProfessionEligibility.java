package dev.otectus.mcaquests.profession;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.AnyOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import dev.otectus.mcaquests.quest.condition.leaf.ProfessionCondition;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.VillagerProfessionsData;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Shared profession-eligibility rules for both offer generation and active-quest reevaluation.
 *
 * <p>Checks both the giver's own {@link GiverSpec#professions()} and any profession requirements inside
 * {@link QuestDefinition#conditions()}. Unrelated offer-time conditions (hearts, weather, time of day,
 * held items, history) evaluate as {@code UNKNOWN} under Kleene three-valued logic so an active quest
 * is never dropped because the weather or relationship hearts changed after acceptance.
 */
public final class ProfessionEligibility {

    private enum TriState {
        TRUE,
        FALSE,
        UNKNOWN
    }

    private ProfessionEligibility() {
    }

    /** True when a villager with {@code actualProfession} satisfies {@code giver}'s profession restriction. */
    public static boolean matchesGiver(GiverSpec giver, @Nullable ResourceLocation actualProfession,
                                       ProfessionMatchingMode mode) {
        return giver.isGeneric() || ProfessionMatcher.matchesAny(giver.professions(), actualProfession, mode);
    }

    /** True when {@code actualProfession} still satisfies both {@code def.giver()} and profession conditions. */
    public static boolean isEligible(QuestDefinition def, @Nullable ResourceLocation actualProfession) {
        return isEligible(def, actualProfession, McaQuestsConfig.COMMON.professionMatchingMode.get());
    }

    /** Pure, config-free variant of {@link #isEligible(QuestDefinition, ResourceLocation)}. */
    public static boolean isEligible(QuestDefinition def, @Nullable ResourceLocation actualProfession,
                                     ProfessionMatchingMode mode) {
        return matchesGiver(def.giver(), actualProfession, mode)
                && conditionsAllow(def.conditions().orElse(null), actualProfession, mode);
    }

    /**
     * Evaluates only the profession constraints inside {@code condition}. Non-profession leaves yield
     * {@link TriState#UNKNOWN}, so this returns {@code false} only when {@code actualProfession}
     * makes the condition tree unsatisfiable regardless of non-profession conditions.
     */
    public static boolean conditionsAllow(@Nullable QuestCondition condition,
                                        @Nullable ResourceLocation actualProfession,
                                        ProfessionMatchingMode mode) {
        return evaluate(condition, actualProfession, mode) != TriState.FALSE;
    }

    private static TriState evaluate(@Nullable QuestCondition condition,
                                     @Nullable ResourceLocation actualProfession,
                                     ProfessionMatchingMode mode) {
        if (condition == null) {
            return TriState.UNKNOWN;
        }
        if (condition instanceof ProfessionCondition profession) {
            return ProfessionMatcher.matchesAny(profession.professions(), actualProfession, mode)
                    ? TriState.TRUE : TriState.FALSE;
        }
        if (condition instanceof AllOfCondition all) {
            boolean allTrue = true;
            for (QuestCondition child : all.conditions()) {
                TriState state = evaluate(child, actualProfession, mode);
                if (state == TriState.FALSE) {
                    return TriState.FALSE;
                }
                if (state == TriState.UNKNOWN) {
                    allTrue = false;
                }
            }
            return allTrue ? TriState.TRUE : TriState.UNKNOWN;
        }
        if (condition instanceof AnyOfCondition any) {
            boolean allFalse = true;
            for (QuestCondition child : any.conditions()) {
                TriState state = evaluate(child, actualProfession, mode);
                if (state == TriState.TRUE) {
                    return TriState.TRUE;
                }
                if (state == TriState.UNKNOWN) {
                    allFalse = false;
                }
            }
            return allFalse ? TriState.FALSE : TriState.UNKNOWN;
        }
        if (condition instanceof NotCondition not) {
            return switch (evaluate(not.condition(), actualProfession, mode)) {
                case TRUE -> TriState.FALSE;
                case FALSE -> TriState.TRUE;
                case UNKNOWN -> TriState.UNKNOWN;
            };
        }
        return TriState.UNKNOWN;
    }

    /**
     * Pure active-quest profession eligibility check combining current giver profession and recorded
     * offline transition history. Fails safe (returns {@code true}) when the giver is neither loaded
     * nor recorded in {@link VillagerProfessionsData}, or when the quest is an external contract.
     */
    public static boolean isActiveQuestPermitted(ActiveQuest active, QuestDefinition def,
                                                 @Nullable ResourceLocation actualProfession,
                                                 @Nullable VillagerProfessionsData.Entry ledgerEntry,
                                                 long now, ProfessionMatchingMode mode) {
        if (active.isExternal() || active.rewardClaimed()) {
            return true;
        }
        ResourceLocation current = actualProfession != null
                ? actualProfession
                : (ledgerEntry != null ? ledgerEntry.currentProfession() : null);
        if (current == null) {
            return true;
        }
        if (!isEligible(def, current, mode)) {
            return false;
        }
        // Situation quests backdate startGameTime to the shared instance open time, so only apply
        // post-acceptance transition history to non-situation quests.
        if (ledgerEntry != null && active.situationInstance().isEmpty()) {
            return ledgerEntry.allProfessionsEligible(def, active.startGameTime(), now, true, mode);
        }
        return true;
    }

    /**
     * Collects every active quest in {@code data} issued by {@code villagerUuid} whose resolved
     * definition is no longer eligible under {@code actualProfession} (or {@code ledgerEntry}).
     */
    public static List<ActiveQuest> findInvalidatedQuests(
            PlayerQuestData data, UUID villagerUuid,
            @Nullable ResourceLocation actualProfession,
            @Nullable VillagerProfessionsData.Entry ledgerEntry,
            long now, ProfessionMatchingMode mode,
            Function<ResourceLocation, Optional<QuestDefinition>> resolver) {
        ResourceLocation current = actualProfession != null
                ? actualProfession
                : (ledgerEntry != null ? ledgerEntry.currentProfession() : null);
        if (current == null) {
            return List.of();
        }
        List<ActiveQuest> invalidated = new ArrayList<>();
        for (ActiveQuest active : data.active()) {
            if (!villagerUuid.equals(active.villagerUuid()) || active.isExternal() || active.rewardClaimed()) {
                continue;
            }
            QuestDefinition base = resolver.apply(active.questId()).orElse(null);
            if (base == null) {
                continue; // fail safe for missing or quarantined definitions
            }
            QuestDefinition def = active.resolve(base);
            if (!isActiveQuestPermitted(active, def, current, ledgerEntry, now, mode)) {
                invalidated.add(active);
            }
        }
        return invalidated;
    }
}
