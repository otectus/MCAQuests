package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * Composable subscription filter for {@link NarrativeEventBus}.
 */
@FunctionalInterface
public interface NarrativeEventFilter {

    boolean matches(NarrativeEvent event);

    static NarrativeEventFilter any() {
        return event -> true;
    }

    static NarrativeEventFilter ofType(ResourceLocation typeId) {
        return event -> typeId.equals(event.typeId());
    }

    static NarrativeEventFilter ofTypes(Set<ResourceLocation> typeIds) {
        return event -> typeIds.contains(event.typeId());
    }

    static NarrativeEventFilter ofCategory(CircumstanceCategory category) {
        return event -> NarrativeEventTypes.get(event.typeId())
                .map(t -> t.category() == category)
                .orElse(false);
    }

    static NarrativeEventFilter ofSourceMod(String sourceModId) {
        return event -> sourceModId.equals(event.sourceModId());
    }

    static NarrativeEventFilter authoritativeOnly() {
        return NarrativeEvent::authoritative;
    }

    default NarrativeEventFilter and(NarrativeEventFilter other) {
        return event -> this.matches(event) && other.matches(event);
    }

    static NarrativeEventFilter ofSettlement(@Nullable ResourceLocation dimension, int settlementId) {
        return event -> event.settlementId().isPresent()
                && event.settlementId().getAsInt() == settlementId
                && (dimension == null || dimension.equals(event.dimension()));
    }
}
