package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatArchetype;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.AnyOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Matches a quest giver bridged by {@code mcamobcompat} ({@code MCA: Mob Compatibility}) by
 * adapter id, archetype, native actor entity type, sub-role, standing, redemption provenance,
 * surrender stage, or presence.
 *
 * <pre>{@code
 * {"type": "mcaquests:mobcompat_character", "archetypes": ["pillager"], "redeemed": true}
 * }</pre>
 */
public record MobCompatCharacterCondition(
        List<String> adapters,
        List<String> archetypes,
        List<String> actorTypes,
        List<String> subRoles,
        List<String> standings,
        boolean present,
        Optional<Boolean> redeemed,
        List<String> surrenderStages,
        Optional<Boolean> redeemedByPlayer) implements QuestCondition {

    private enum TriState {
        TRUE,
        FALSE,
        UNKNOWN
    }

    public MobCompatCharacterCondition(
            List<String> adapters,
            List<String> archetypes,
            List<String> actorTypes,
            List<String> subRoles,
            List<String> standings,
            boolean present) {
        this(adapters, archetypes, actorTypes, subRoles, standings, present,
                Optional.empty(), List.of(), Optional.empty());
    }

    public MobCompatCharacterCondition {
        adapters = normalizeList(adapters);
        archetypes = normalizeList(archetypes);
        actorTypes = normalizeList(actorTypes);
        subRoles = normalizeList(subRoles);
        standings = normalizeList(standings);
        redeemed = redeemed == null ? Optional.empty() : redeemed;
        surrenderStages = normalizeList(surrenderStages);
        redeemedByPlayer = redeemedByPlayer == null ? Optional.empty() : redeemedByPlayer;
    }

    public static final MapCodec<MobCompatCharacterCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "adapters", List.of())
                    .forGetter(MobCompatCharacterCondition::adapters),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "archetypes", List.of())
                    .forGetter(MobCompatCharacterCondition::archetypes),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "actor_types", List.of())
                    .forGetter(MobCompatCharacterCondition::actorTypes),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "sub_roles", List.of())
                    .forGetter(MobCompatCharacterCondition::subRoles),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "standings", List.of())
                    .forGetter(MobCompatCharacterCondition::standings),
            StrictCodecs.strictOptional(Codec.BOOL, "present", true)
                    .forGetter(MobCompatCharacterCondition::present),
            StrictCodecs.strictOptional(Codec.BOOL, "redeemed")
                    .forGetter(MobCompatCharacterCondition::redeemed),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "surrender_stages", List.of())
                    .forGetter(MobCompatCharacterCondition::surrenderStages),
            StrictCodecs.strictOptional(Codec.BOOL, "redeemed_by_player")
                    .forGetter(MobCompatCharacterCondition::redeemedByPlayer)
    ).apply(instance, MobCompatCharacterCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.MOBCOMPAT_CHARACTER;
    }

    @Override
    public boolean test(QuestContext context) {
        UUID playerUuid = context.player() != null ? context.player().getUUID() : null;
        return matches(MobCompatBridge.characterInfo(context.mca(), context.villager()).orElse(null), playerUuid);
    }

    @Override
    public Component describe() {
        if (!present && adapters.isEmpty() && archetypes.isEmpty() && actorTypes.isEmpty()
                && subRoles.isEmpty() && standings.isEmpty()
                && redeemed.isEmpty() && surrenderStages.isEmpty() && redeemedByPlayer.isEmpty()) {
            return Component.translatable("mcaquests.condition.mobcompat_character.absent");
        }
        if (Boolean.TRUE.equals(redeemed.orElse(null)) && !archetypes.isEmpty()) {
            MobCompatArchetype archetype = MobCompatArchetype.fromId(archetypes.get(0));
            return Component.translatable("mcaquests.condition.mobcompat_character",
                    Component.translatable(archetype.redeemedRoleKey()));
        }
        if (!archetypes.isEmpty()) {
            MobCompatArchetype archetype = MobCompatArchetype.fromId(archetypes.get(0));
            return Component.translatable("mcaquests.condition.mobcompat_character",
                    Component.translatable(archetype.defaultRoleKey()));
        }
        return Component.translatable("mcaquests.condition.mobcompat_character.any");
    }

    /** Evaluates this condition directly against resolved MobCompat metadata without player context. */
    public boolean matches(@Nullable MobCompatBridge.ProxyCharacterInfo info) {
        return matches(info, null);
    }

    /** Evaluates this condition against resolved MobCompat metadata and an optional player UUID. */
    public boolean matches(@Nullable MobCompatBridge.ProxyCharacterInfo info, @Nullable UUID playerUuid) {
        boolean matched = info != null && matchesPositive(info, playerUuid);
        return matched == present;
    }

    private boolean matchesPositive(MobCompatBridge.ProxyCharacterInfo info, @Nullable UUID playerUuid) {
        if (redeemed.isPresent()) {
            if (info.redeemed() != redeemed.get()) {
                return false;
            }
        } else if (info.redeemed() && !containsIgnoreCase(standings, "resident")) {
            // Hostile/faction conditions without an explicit redeemed/resident selector must never
            // match a villager who has already left outlaw life through redemption.
            return false;
        }
        if (!adapters.isEmpty() && !containsIgnoreCase(adapters, info.adapter())) {
            return false;
        }
        if (!archetypes.isEmpty() && !containsIgnoreCase(archetypes, info.archetype().id())) {
            return false;
        }
        if (!actorTypes.isEmpty() && !containsIgnoreCase(actorTypes, info.actorType())) {
            return false;
        }
        if (!subRoles.isEmpty() && !containsIgnoreCase(subRoles, info.subRole())) {
            return false;
        }
        if (!standings.isEmpty() && !containsIgnoreCase(standings, info.standing())) {
            return false;
        }
        if (!surrenderStages.isEmpty() && !containsIgnoreCase(surrenderStages, info.surrenderStage())) {
            return false;
        }
        if (redeemedByPlayer.isPresent()) {
            boolean expectedByPlayer = redeemedByPlayer.get();
            if (playerUuid == null) {
                if (expectedByPlayer && !info.redeemed()) {
                    return false;
                }
            } else {
                boolean isRedeemer = info.redeemed() && Objects.equals(playerUuid, info.redeemedBy());
                if (isRedeemer != expectedByPlayer) {
                    return false;
                }
            }
        }
        return true;
    }

    /** True when {@code def}'s effective condition tree positively requires a MobCompat character. */
    public static boolean isMobCompatTargeted(QuestDefinition def) {
        return def.effectiveConditions().map(MobCompatCharacterCondition::requiresMobCompatCharacter).orElse(false);
    }

    /** True when every satisfiable branch of {@code condition} positively requires a MobCompat character. */
    public static boolean requiresMobCompatCharacter(@Nullable QuestCondition condition) {
        return requiresMobCompatCharacter(condition, false);
    }

    private static boolean requiresMobCompatCharacter(@Nullable QuestCondition condition, boolean negated) {
        if (condition == null) {
            return false;
        }
        if (condition instanceof MobCompatCharacterCondition mc) {
            return mc.present() != negated;
        }
        if (condition instanceof NotCondition not) {
            return requiresMobCompatCharacter(not.condition(), !negated);
        }
        if (condition instanceof AllOfCondition all) {
            return negated
                    ? all.conditions().stream().allMatch(c -> requiresMobCompatCharacter(c, true))
                    : all.conditions().stream().anyMatch(c -> requiresMobCompatCharacter(c, false));
        }
        if (condition instanceof AnyOfCondition any) {
            return negated
                    ? any.conditions().stream().anyMatch(c -> requiresMobCompatCharacter(c, true))
                    : !any.conditions().isEmpty()
                            && any.conditions().stream().allMatch(c -> requiresMobCompatCharacter(c, false));
        }
        return false;
    }

    /**
     * Evaluates only {@code mobcompat_character} leaves against {@code info} under Kleene three-valued logic.
     * Unrelated leaves evaluate as {@link TriState#UNKNOWN} so weather/hearts/history gates do not fail
     * a quick role or turn-in compatibility check.
     */
    public static boolean matchesCharacterConditions(@Nullable QuestCondition condition,
                                                     @Nullable MobCompatBridge.ProxyCharacterInfo info) {
        return evaluate(condition, info) != TriState.FALSE;
    }

    private static TriState evaluate(@Nullable QuestCondition condition,
                                     @Nullable MobCompatBridge.ProxyCharacterInfo info) {
        if (condition == null) {
            return TriState.UNKNOWN;
        }
        if (condition instanceof MobCompatCharacterCondition mc) {
            return mc.matches(info) ? TriState.TRUE : TriState.FALSE;
        }
        if (condition instanceof AllOfCondition all) {
            boolean allTrue = true;
            for (QuestCondition child : all.conditions()) {
                TriState state = evaluate(child, info);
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
                TriState state = evaluate(child, info);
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
            return switch (evaluate(not.condition(), info)) {
                case TRUE -> TriState.FALSE;
                case FALSE -> TriState.TRUE;
                case UNKNOWN -> TriState.UNKNOWN;
            };
        }
        return TriState.UNKNOWN;
    }

    private static List<String> normalizeList(List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private static boolean containsIgnoreCase(List<String> list, @Nullable String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String norm = value.trim().toLowerCase(Locale.ROOT);
        for (String item : list) {
            if (item.equals(norm)) {
                return true;
            }
        }
        return false;
    }
}
