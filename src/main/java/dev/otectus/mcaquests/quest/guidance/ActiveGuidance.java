package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.TargetRole;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Where the player is being sent, and which of their tasks is sending them.
 *
 * <p>The spatial half of a {@link TaskGuide}: the record the world marker, the map waypoints and the
 * atlas read. A task with no place has a {@code TaskGuide} and no {@code ActiveGuidance}.
 *
 * <p>Identified by quest id <em>and</em> giver, like {@code QuestLogEntry}, because the same quest can
 * be active from two different villagers; and since 1.9.0 by {@link #instanceKey} as well, the accepted
 * copy's own key, so a delayed result or an automatic map point cannot attach itself to a later
 * acceptance of the same quest from the same giver.
 *
 * @param instanceKey  the accepted copy's key, or a project's instance key
 * @param objectiveKey the stable key of the objective the place belongs to; empty for a hand-in
 * @param verb         what is done there
 * @param role         what the place is to the task: where to act, a leg of the way, a suggestion
 * @param kind         whether the task is a quest or a village project
 */
public record ActiveGuidance(ResourceLocation questId, UUID villagerUuid, GuidanceTarget target,
                             String instanceKey, String objectiveKey, GuideVerb verb, TargetRole role,
                             TaskGuide.Kind kind) {

    public ActiveGuidance {
        instanceKey = instanceKey == null || instanceKey.isEmpty() ? questId + "@" + villagerUuid : instanceKey;
        objectiveKey = objectiveKey == null ? "" : objectiveKey;
        verb = verb == null ? GuideVerb.DO : verb;
        role = role == null ? TargetRole.ACTION_TARGET : role;
        kind = kind == null ? TaskGuide.Kind.QUEST : kind;
    }

    /** The 1.8 shape: a quest, its giver and a place, with nothing said about the action. */
    public ActiveGuidance(ResourceLocation questId, UUID villagerUuid, GuidanceTarget target) {
        this(questId, villagerUuid, target, "", "", GuideVerb.DO, TargetRole.ACTION_TARGET,
                TaskGuide.Kind.QUEST);
    }

    public static void encode(RegistryFriendlyByteBuf buf, ActiveGuidance guidance) {
        buf.writeResourceLocation(guidance.questId);
        buf.writeUUID(guidance.villagerUuid);
        GuidanceTarget.encode(buf, guidance.target);
        buf.writeUtf(guidance.instanceKey, 256);
        buf.writeUtf(guidance.objectiveKey, 64);
        buf.writeVarInt(guidance.verb.ordinal());
        buf.writeVarInt(guidance.role.ordinal());
        buf.writeVarInt(guidance.kind.ordinal());
    }

    public static ActiveGuidance decode(RegistryFriendlyByteBuf buf) {
        return new ActiveGuidance(buf.readResourceLocation(), buf.readUUID(), GuidanceTarget.decode(buf),
                buf.readUtf(256), buf.readUtf(64), GuideVerb.byOrdinal(buf.readVarInt()),
                TargetRole.byOrdinal(buf.readVarInt()), TaskGuide.Kind.byOrdinal(buf.readVarInt()));
    }

    /** Whether this guidance is about the quest {@code questId} from {@code villagerUuid}. */
    public boolean isAbout(ResourceLocation questId, UUID villagerUuid) {
        return this.questId.equals(questId) && this.villagerUuid.equals(villagerUuid);
    }

    /** True when this place is a suggestion or a search area rather than somewhere the task requires. */
    public boolean advisory() {
        return role == TargetRole.SUGGESTED_SOURCE || role == TargetRole.SEARCH_REGION;
    }
}
