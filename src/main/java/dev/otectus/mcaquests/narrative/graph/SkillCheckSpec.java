package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;

/**
 * Optional skill or reputation threshold checked when selecting a narrative branch choice.
 */
public record SkillCheckSpec(
        String skillId,
        int minLevel,
        String checkMode,
        String successBonusTag,
        String failPenaltyTag) {

    public static final Codec<SkillCheckSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("skill").forGetter(SkillCheckSpec::skillId),
            StrictCodecs.strictOptional(Codec.INT, "min_level", 1).forGetter(SkillCheckSpec::minLevel),
            StrictCodecs.strictOptional(Codec.STRING, "mode", "require").forGetter(SkillCheckSpec::checkMode),
            StrictCodecs.strictOptional(Codec.STRING, "success_tag", "").forGetter(SkillCheckSpec::successBonusTag),
            StrictCodecs.strictOptional(Codec.STRING, "fail_tag", "").forGetter(SkillCheckSpec::failPenaltyTag)
    ).apply(instance, SkillCheckSpec::new));
}
