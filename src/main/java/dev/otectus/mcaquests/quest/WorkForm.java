package dev.otectus.mcaquests.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/**
 * Top-level taxonomy separating authored work into three distinct behavioral contracts (Runecraft §07):
 * <ul>
 *   <li>{@link #GUIDE} — portable, village-independent, retroactive, untimed, and party-credit friendly;</li>
 *   <li>{@link #PERSONAL_STORY} — resident-bound, contextual, personal grace clock (pauses on absence);</li>
 *   <li>{@link #WORLD_OPPORTUNITY} — cause-driven civic/economic demand, spot-eligible, world business deadlines, strict conservation.</li>
 * </ul>
 */
public enum WorkForm {
    GUIDE("guide"),
    PERSONAL_STORY("personal_story"),
    WORLD_OPPORTUNITY("world_opportunity");

    public static final Codec<WorkForm> CODEC = Codec.STRING.flatXmap(
            raw -> {
                WorkForm parsed = byNameOrNull(raw);
                return parsed != null
                        ? DataResult.success(parsed)
                        : DataResult.error(() -> "Unknown work_form '" + raw + "' (expected guide, personal_story, or world_opportunity)");
            },
            form -> DataResult.success(form.serializedName)
    );

    private final String serializedName;

    WorkForm(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isGuide() {
        return this == GUIDE;
    }

    public boolean isPersonalStory() {
        return this == PERSONAL_STORY;
    }

    public boolean isWorldOpportunity() {
        return this == WORLD_OPPORTUNITY;
    }

    public static WorkForm byNameOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (WorkForm form : values()) {
            if (form.serializedName.equals(norm)) {
                return form;
            }
        }
        return null;
    }

    /**
     * Resolves an explicit {@code work_form} when authored, or applies the legacy defaulting rule:
     * entries bound to relationship chains or family targets default to {@link #PERSONAL_STORY};
     * templates, external contracts, institutional commissions, and emergent opportunities default to
     * {@link #WORLD_OPPORTUNITY}.
     */
    public static WorkForm inferDefault(QuestDefinition def) {
        if (def == null) {
            return PERSONAL_STORY;
        }
        QuestNarrativeMeta meta = def.narrativeMetaOrNone();
        WorkForm explicit = byNameOrNull(meta.workForm());
        if (explicit != null) {
            return explicit;
        }
        if (def.category().map(c -> "guide".equalsIgnoreCase(c) || "tutorial".equalsIgnoreCase(c)).orElse(false)
                || meta.lifestyleTags().contains("guide")
                || meta.lifestyleTags().contains("onboarding")) {
            return GUIDE;
        }
        if (def.institutionalCommission() || def.isTemplate()) {
            return WORLD_OPPORTUNITY;
        }
        if (def.chain().isPresent()) {
            return PERSONAL_STORY;
        }
        ResourceLocation id = def.id();
        if (id != null && (id.getPath().startsWith("chains/") || id.getPath().startsWith("relations/"))) {
            return PERSONAL_STORY;
        }
        if (meta.archetypeId().isPresent() || !meta.circumstanceCategory().isBlank()) {
            return WORLD_OPPORTUNITY;
        }
        return PERSONAL_STORY;
    }
}
