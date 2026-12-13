package dev.otectus.mcaquests.narrative.dialogue;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.QuestDialogueHooks;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;

/**
 * Composes structured, knowledge-bounded, role-differentiated narrative dialogue from world
 * circumstances and datapack dialogue templates without external AI dependencies.
 */
public final class NarrativeDialogueComposer {

    private static boolean bootstrapped;

    private NarrativeDialogueComposer() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        QuestDialogueHooks.addResolver(McaQuests.MOD_ID + ":narrative_context",
                NarrativeDialogueComposer::resolveQuestHookLine);
    }

    /**
     * Composes a role- and epistemic-scope-appropriate line for {@code ctx}.
     * Unknown facts never leak as established truth; hearsay is framed explicitly as rumor.
     */
    public static Component compose(NarrativeDialogueContext ctx) {
        if (ctx.circumstance() == null || !ctx.knowledgeScope().isKnown()) {
            return Component.translatable("mcaquests.dialogue.narrative.unknown_inquiry");
        }
        Circumstance c = ctx.circumstance();
        String category = c.category().serializedName();

        List<DialogueTemplateDefinition> matches = new ArrayList<>();
        for (DialogueTemplateDefinition tpl : NarrativeDialogueRegistry.all()) {
            if (tpl.matches(category, ctx.speakerRole(), ctx.knowledgeScope())) {
                matches.add(tpl);
            }
        }
        Component core;
        if (!matches.isEmpty()) {
            matches.sort(Comparator.comparingInt(DialogueTemplateDefinition::weight).reversed()
                    .thenComparing(d -> d.id().toString()));
            DialogueTemplateDefinition best = matches.stream()
                    .filter(d -> d.tone().equals(ctx.tone()))
                    .findFirst()
                    .orElse(matches.get(0));
            core = Component.translatable(best.lineKey(),
                    c.typeId().getPath(),
                    ctx.settlementName().isBlank() ? Component.translatable("mcaquests.ui.unknown_settlement") : ctx.settlementName(),
                    ctx.speakerRole());
            if (ctx.knowledgeScope().isUncertain()) {
                return Component.translatable(best.rumorFrameKey(), core);
            }
            return core;
        }

        // Deterministic role-differentiated translatable fallback.
        String fallbackKey = "mcaquests.dialogue.narrative.role." + ctx.speakerRole() + "." + category;
        core = Component.translatable(
                fallbackKey,
                ctx.settlementName().isBlank() ? Component.translatable("mcaquests.ui.unknown_settlement") : ctx.settlementName(),
                Component.translatable("mcaquests.circumstance." + c.typeId().getNamespace() + "." + c.typeId().getPath()));
        if (ctx.knowledgeScope().isUncertain()) {
            return Component.translatable("mcaquests.dialogue.narrative.rumor_frame", core);
        }
        return core;
    }

    /**
     * Computes what a speaker villager plausibly knows about a given {@link Circumstance}.
     */
    public static KnowledgeScope inferKnowledgeScope(@Nullable MinecraftServer server,
                                                     Entity villager,
                                                     @Nullable Circumstance circumstance) {
        if (circumstance == null) {
            return KnowledgeScope.UNKNOWN;
        }
        if (circumstance.affectedNpcs().contains(villager.getUUID())) {
            return KnowledgeScope.DIRECT_WITNESS;
        }
        ResourceLocation dim = villager.level().dimension().location();
        OptionalInt homeVillage = McaCompat.getHomeVillageId(villager);
        if (circumstance.settlementId().isPresent() && homeVillage.isPresent()) {
            if (dim.equals(circumstance.dimension())
                    && homeVillage.getAsInt() == circumstance.settlementId().getAsInt()) {
                return circumstance.severity() >= 40
                        ? KnowledgeScope.SETTLEMENT_COMMON
                        : KnowledgeScope.RUMOR_HEARSAY;
            }
            return KnowledgeScope.RUMOR_HEARSAY;
        }
        if (dim.equals(circumstance.dimension())) {
            return KnowledgeScope.RUMOR_HEARSAY;
        }
        return KnowledgeScope.UNKNOWN;
    }

    @Nullable
    private static Component resolveQuestHookLine(ServerPlayer player, @Nullable Entity villager,
                                                  QuestDefinition def, String lifecycleState, Component fallback) {
        if (villager == null || player.getServer() == null) {
            return null;
        }
        if (!QuestDefinition.OFFER.equals(lifecycleState) && !QuestDefinition.IN_PROGRESS.equals(lifecycleState)) {
            return null;
        }
        String circCategory = def.narrativeMetaOrNone().circumstanceCategory();
        if (circCategory.isBlank()) {
            return null;
        }
        MinecraftServer server = player.getServer();
        OptionalInt villageId = McaCompat.getHomeVillageId(villager);
        List<Circumstance> live = villageId.isPresent()
                ? CircumstanceSavedData.get(server).liveForSettlement(villager.level().dimension().location(), villageId.getAsInt())
                : CircumstanceSavedData.get(server).allLive();
        Circumstance relevant = live.stream()
                .filter(c -> c.category().serializedName().equals(circCategory))
                .findFirst()
                .orElse(null);
        if (relevant == null) {
            return null;
        }
        boolean priorHistory = QuestCapabilities.get(player)
                .map(data -> data.history().completionCountByGiver(def.id(), villager.getUUID()) > 0)
                .orElse(false);
        KnowledgeScope scope = inferKnowledgeScope(server, villager, relevant);
        if (!scope.isKnown()) {
            return null;
        }
        String villageNameStr = (villager.level() instanceof ServerLevel sl && villageId.isPresent())
                ? McaCompat.villageName(sl, villageId.getAsInt()).orElse("")
                : "";
        NarrativeDialogueContext ctx = NarrativeDialogueContext.forCircumstance(
                villager.getUUID(),
                McaCompat.getVillagerDisplayName(villager).getString(),
                McaCompat.getProfessionId(villager).orElse(null),
                villageNameStr,
                relevant,
                scope,
                McaCompat.getHearts(player, villager),
                priorHistory);
        return compose(ctx);
    }
}
