package dev.otectus.mcaquests.quest.target;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether an objective's block, item or entity tag can match anything at all (1.8.1).
 *
 * <p>An empty tag is well-formed — the codec is satisfied and the id parses — but it matches nothing, so
 * an objective built on one can never advance. Until 1.8.1 that was only an operator warning at load
 * ({@code ObjectiveValidator}); the quest was still offered and an accepted copy sat at 0 in silence.
 * Now the objective refuses to be offered, and an accepted copy reports the reason in place of its
 * counter, keeps its progress, and resumes on its own when a datapack or mod fills the tag again — the
 * same suspend-do-not-fail behaviour a missing optional mod has always had.
 *
 * <p>Nothing is concluded before tags are bound: until the first bind every tag reads empty, so the
 * answer is "unknown" and the objective is left alone ({@link RegistryKind#tagsBound()}). Answers are
 * cached per bind, because objectives ask once a second.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class TagAvailability {

    private static final Map<TagKey<?>, Boolean> POPULATED = new ConcurrentHashMap<>();
    private static final Map<RegistryKind, Boolean> BOUND = new ConcurrentHashMap<>();

    private TagAvailability() {
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        clear();
    }

    public static void clear() {
        POPULATED.clear();
        BOUND.clear();
    }

    /** Why an objective with this tag may not be offered: empty when it can match, or cannot be known yet. */
    public static Optional<Component> unofferable(RegistryKind kind, Optional<? extends TagKey<?>> tag) {
        return isDefinitelyEmpty(kind, tag)
                ? Optional.of(Component.translatable("mcaquests.unofferable.empty_tag", name(tag.get())))
                : Optional.empty();
    }

    /** Why an accepted objective with this tag is paused: empty when it can match, or cannot be known yet. */
    public static Optional<Component> unavailable(RegistryKind kind, Optional<? extends TagKey<?>> tag) {
        return isDefinitelyEmpty(kind, tag)
                ? Optional.of(Component.translatable("mcaquests.objective.unavailable.empty_tag", name(tag.get())))
                : Optional.empty();
    }

    /** True only when tags are bound and this one has no members. */
    public static boolean isDefinitelyEmpty(RegistryKind kind, Optional<? extends TagKey<?>> tag) {
        if (tag.isEmpty() || !kind.isStatic()) {
            return false;
        }
        try {
            if (!BOUND.computeIfAbsent(kind, RegistryKind::tagsBound)) {
                BOUND.remove(kind); // keep asking until the first bind; never cache "not yet"
                return false;
            }
            return !POPULATED.computeIfAbsent(tag.get(), key -> populated(kind, key));
        } catch (RuntimeException unreadable) {
            return false; // "could not check" is never reported as "this is broken"
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean populated(RegistryKind kind, TagKey<?> key) {
        Registry registry = switch (kind) {
            case ITEM -> BuiltInRegistries.ITEM;
            case BLOCK -> BuiltInRegistries.BLOCK;
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE;
            default -> null;
        };
        if (registry == null) {
            return true;
        }
        Optional<?> named = registry.getTag((TagKey) key);
        return named.map(set -> ((net.minecraft.core.HolderSet.Named<?>) set).size() > 0).orElse(false);
    }

    private static Component name(TagKey<?> tag) {
        return DisplayNames.tagName(tag.location());
    }
}
