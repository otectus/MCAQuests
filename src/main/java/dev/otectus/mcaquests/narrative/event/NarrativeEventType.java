package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import net.minecraft.resources.ResourceLocation;

/**
 * Schema metadata and lifecycle defaults for one registered {@link NarrativeEvent} type.
 */
public record NarrativeEventType(
        ResourceLocation id,
        int schemaVersion,
        CircumstanceCategory category,
        long defaultTtlTicks,
        long dedupeWindowTicks,
        boolean persistAcrossReload,
        boolean opensCircumstanceByDefault,
        ResourceLocation defaultCircumstanceType) {

    public NarrativeEventType(ResourceLocation id,
                              int schemaVersion,
                              CircumstanceCategory category,
                              long defaultTtlTicks,
                              long dedupeWindowTicks,
                              boolean persistAcrossReload) {
        this(id, schemaVersion, category, defaultTtlTicks, dedupeWindowTicks, persistAcrossReload, false, id);
    }
}
