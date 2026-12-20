package dev.otectus.mcaquests.command;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.data.NarrativeContentValidator;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueRegistry;
import dev.otectus.mcaquests.narrative.director.DirectorBudget;
import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.director.NarrativeWeights;
import dev.otectus.mcaquests.narrative.director.OpportunityTrace;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.narrative.graph.ActiveGraphState;
import dev.otectus.mcaquests.narrative.history.HistoricalRecord;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.narrative.npc.NpcMotivationEngine;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategoryRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.reputation.QuestReputation;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Administrative, diagnostic, simulation, and repair commands for MCA: Quests 2.0.0 emergent
 * storytelling systems. Clear tags distinguish read-only diagnostics from simulation & mutations.
 */
public final class NarrativeCommands {

    private NarrativeCommands() {
    }

    public static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(narrativeCommand())
                .then(circumstanceCommand())
                .then(eventCommand())
                .then(opportunityCommand())
                .then(graphCommand())
                .then(npcCommand())
                .then(historyCommand())
                .then(repairCommand());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> narrativeCommand() {
        return Commands.literal("narrative")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("status").executes(NarrativeCommands::narrativeStatus))
                .then(Commands.literal("weights").executes(NarrativeCommands::narrativeWeights))
                .then(Commands.literal("stats").executes(NarrativeCommands::narrativeStats))
                .then(Commands.literal("export").executes(NarrativeCommands::narrativeExport))
                .then(Commands.literal("trace")
                        .executes(ctx -> narrativeTrace(ctx, 15))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, 128))
                                .executes(ctx -> narrativeTrace(ctx, IntegerArgumentType.getInteger(ctx, "limit")))))
                .then(Commands.literal("reevaluate")
                        .requires(src -> src.hasPermission(3))
                        .executes(NarrativeCommands::narrativeReevaluate));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> circumstanceCommand() {
        return Commands.literal("circumstance")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("list").executes(NarrativeCommands::circumstanceList))
                .then(Commands.literal("info")
                        .then(uuidArg("id", true)
                                .executes(NarrativeCommands::circumstanceInfo)))
                .then(Commands.literal("spawn")
                        .requires(src -> src.hasPermission(3))
                        .then(Commands.argument("type", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        CircumstanceTypeRegistry.all().stream().map(CircumstanceTypeDefinition::id), b))
                                .executes(ctx -> circumstanceSpawn(ctx, ResourceLocationArgument.getId(ctx, "type"), 50))
                                .then(Commands.argument("severity", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> circumstanceSpawn(ctx,
                                                ResourceLocationArgument.getId(ctx, "type"),
                                                IntegerArgumentType.getInteger(ctx, "severity"))))))
                .then(Commands.literal("escalate")
                        .requires(src -> src.hasPermission(3))
                        .then(uuidArg("id", true).executes(NarrativeCommands::circumstanceEscalate)))
                .then(Commands.literal("resolve")
                        .requires(src -> src.hasPermission(3))
                        .then(uuidArg("id", true)
                                .executes(ctx -> circumstanceResolve(ctx, "admin_resolved"))
                                .then(Commands.argument("outcome", StringArgumentType.word())
                                        .executes(ctx -> circumstanceResolve(ctx, StringArgumentType.getString(ctx, "outcome"))))))
                .then(Commands.literal("remove")
                        .requires(src -> src.hasPermission(3))
                        .then(uuidArg("id", true).executes(NarrativeCommands::circumstanceRemove)));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> eventCommand() {
        return Commands.literal("event")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("list")
                        .executes(ctx -> eventList(ctx, 15))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, 128))
                                .executes(ctx -> eventList(ctx, IntegerArgumentType.getInteger(ctx, "limit")))))
                .then(Commands.literal("publish")
                        .requires(src -> src.hasPermission(3))
                        .then(Commands.argument("type", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        NarrativeEventTypes.all().stream().map(t -> t.id()), b))
                                .executes(ctx -> eventPublish(ctx, ResourceLocationArgument.getId(ctx, "type"), -1))
                                .then(Commands.argument("settlementId", IntegerArgumentType.integer(0))
                                        .executes(ctx -> eventPublish(ctx,
                                                ResourceLocationArgument.getId(ctx, "type"),
                                                IntegerArgumentType.getInteger(ctx, "settlementId"))))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> opportunityCommand() {
        return Commands.literal("opportunity")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("list").executes(NarrativeCommands::opportunityList))
                .then(Commands.literal("info")
                        .then(uuidArg("id", false).executes(NarrativeCommands::opportunityInfo)))
                .then(Commands.literal("retire")
                        .requires(src -> src.hasPermission(3))
                        .then(uuidArg("id", false)
                                .executes(ctx -> opportunityRetire(ctx, "admin_retired"))
                                .then(Commands.argument("reason", StringArgumentType.word())
                                        .executes(ctx -> opportunityRetire(ctx, StringArgumentType.getString(ctx, "reason"))))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> graphCommand() {
        return Commands.literal("graph")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("inspect")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> graphInspect(ctx, EntityArgument.getPlayer(ctx, "player"), null))
                                .then(Commands.argument("questId", ResourceLocationArgument.id())
                                        .executes(ctx -> graphInspect(ctx,
                                                EntityArgument.getPlayer(ctx, "player"),
                                                ResourceLocationArgument.getId(ctx, "questId"))))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> npcCommand() {
        return Commands.literal("npc")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("profile")
                        .then(Commands.argument("uuid", StringArgumentType.word())
                                .executes(NarrativeCommands::npcProfile)));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> historyCommand() {
        return Commands.literal("history")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("list")
                        .executes(ctx -> historyList(ctx, 15))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, 100))
                                .executes(ctx -> historyList(ctx, IntegerArgumentType.getInteger(ctx, "limit")))))
                .then(Commands.literal("compact")
                        .requires(src -> src.hasPermission(3))
                        .executes(NarrativeCommands::historyCompact));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> repairCommand() {
        return Commands.literal("repair")
                .requires(src -> src.hasPermission(3))
                .then(Commands.literal("narrative").executes(NarrativeCommands::repairNarrativeCmd))
                .then(Commands.literal("claims")
                        .executes(NarrativeCommands::repairClaimsCmd)
                        .then(Commands.literal("preview").executes(NarrativeCommands::repairClaimsPreviewCmd))
                        .then(Commands.literal("confirm").executes(NarrativeCommands::repairClaimsConfirmCmd)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> uuidArg(
            String name, boolean circumstanceIds) {
        return Commands.argument(name, StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    MinecraftServer srv = ctx.getSource().getServer();
                    if (circumstanceIds) {
                        return SharedSuggestionProvider.suggest(
                                CircumstanceSavedData.get(srv).allLive().stream().map(c -> c.id().toString()), builder);
                    }
                    return SharedSuggestionProvider.suggest(
                            OpportunitySavedData.get(srv).allLive().stream().map(o -> o.opportunityId().toString()), builder);
                });
    }

    // ------------------------------------------------------------------ handlers

    private static int narrativeStatus(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        var budget = DirectorBudget.snapshot();
        var bus = NarrativeEventBus.stats();
        var circs = CircumstanceSavedData.get(server);
        var opps = OpportunitySavedData.get(server);
        var hist = WorldHistorySavedData.get(server);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[DIAGNOSTIC] Narrative Director enabled=%s | liveCircs=%d (total=%d) | liveOpps=%d | history=%d",
                McaQuestsConfig.COMMON.enableEmergentNarrative.get(),
                circs.liveCount(), circs.all().size(), opps.allLive().size(), hist.size())), false);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "Registries: circumstances=%d archetypes=%d professions=%d dialogues=%d | validator errors=%d warnings=%d",
                CircumstanceTypeRegistry.size(), StoryArchetypeRegistry.size(),
                ProfessionCategoryRegistry.size(), NarrativeDialogueRegistry.size(),
                NarrativeContentValidator.lastErrors().size(), NarrativeContentValidator.lastWarnings().size())), false);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "Budgets: cycles=%d avg=%.2fus last=%.2fus max=%.2fus | bus queued=%d processed=%d dedup=%d dropped=%d",
                budget.totalCycles(), budget.avgCycleMicros(), budget.lastCycleMicros(), budget.maxCycleMicros(),
                bus.pending(), bus.processed(), bus.deduplicated(), bus.droppedBackpressure())), false);
        return 1;
    }

    private static int narrativeWeights(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[DIAGNOSTIC] Narrative Weights: nonCombat=%.2f combat=%.2f complexityMax=%d density=%.2f discoveryFloor=%.2f",
                McaQuestsConfig.COMMON.nonCombatOpportunityWeight.get(),
                McaQuestsConfig.COMMON.combatOpportunityWeight.get(),
                McaQuestsConfig.COMMON.narrativeComplexity.get(),
                McaQuestsConfig.COMMON.opportunityDensityMultiplier.get(),
                NarrativeWeights.MINIMUM_DISCOVERY_FLOOR)), false);
        return 1;
    }

    private static int narrativeStats(CommandContext<CommandSourceStack> ctx) {
        return narrativeStatus(ctx);
    }

    private static int narrativeTrace(CommandContext<CommandSourceStack> ctx, int limit) {
        List<OpportunityTrace.Entry> entries = OpportunityTrace.recent(limit);
        if (entries.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] No opportunity traces recorded yet."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Last " + entries.size() + " director trace entries:"), false);
        for (OpportunityTrace.Entry e : entries) {
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  [%s] %s @ settle=%s weight=%.2f (%s)",
                    e.accepted() ? "ACCEPT" : "REJECT", e.archetypeId(),
                    e.settlementId().isPresent() ? e.settlementId().getAsInt() : "-",
                    e.weight(), e.reason())), false);
        }
        return entries.size();
    }

    private static int narrativeReevaluate(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        long now = server.overworld().getGameTime();
        int drained = NarrativeEventBus.drainBudget(server, DirectorBudget.maxEventsPerTick());
        NarrativeDirector.runCycle(server, now);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SIMULATION] Drained " + drained + " events and executed immediate NarrativeDirector cycle @ tick " + now), true);
        return 1;
    }

    private static int narrativeExport(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        JsonObject root = new JsonObject();
        root.addProperty("exported_epoch_ms", System.currentTimeMillis());
        root.addProperty("game_time", server.overworld().getGameTime());

        var budget = DirectorBudget.snapshot();
        JsonObject bJson = new JsonObject();
        bJson.addProperty("cycles", budget.totalCycles());
        bJson.addProperty("avg_cycle_us", budget.avgCycleMicros());
        bJson.addProperty("max_cycle_us", budget.maxCycleMicros());
        bJson.addProperty("circumstances_evaluated", budget.circumstancesEvaluated());
        bJson.addProperty("opportunities_generated", budget.opportunitiesGenerated());
        bJson.addProperty("autonomy_actions", budget.autonomyActions());
        root.add("director_budget", bJson);

        var busStats = NarrativeEventBus.stats();
        JsonObject eJson = new JsonObject();
        eJson.addProperty("published", busStats.published());
        eJson.addProperty("processed", busStats.processed());
        eJson.addProperty("deduplicated", busStats.deduplicated());
        eJson.addProperty("dropped_backpressure", busStats.droppedBackpressure());
        eJson.addProperty("rejected_loops", busStats.rejectedLoops());
        eJson.addProperty("pending", busStats.pending());
        root.add("event_bus", eJson);

        JsonArray circArr = new JsonArray();
        for (Circumstance c : CircumstanceSavedData.get(server).allLive()) {
            JsonObject cj = new JsonObject();
            cj.addProperty("id", c.id().toString());
            cj.addProperty("type", c.typeId().toString());
            cj.addProperty("category", c.category().serializedName());
            cj.addProperty("status", c.status().serializedName());
            cj.addProperty("severity", c.severity());
            cj.addProperty("stage", c.stage());
            cj.addProperty("provenance", c.provenance().serializedName());
            circArr.add(cj);
        }
        root.add("live_circumstances", circArr);

        JsonArray oppArr = new JsonArray();
        for (QuestOpportunity o : OpportunitySavedData.get(server).allLive()) {
            JsonObject oj = new JsonObject();
            oj.addProperty("id", o.opportunityId().toString());
            oj.addProperty("archetype", o.archetypeId().toString());
            oj.addProperty("quest", o.questDefinitionId().toString());
            oj.addProperty("approach", o.approachId());
            oj.addProperty("ownership", o.ownership().serializedName());
            oj.addProperty("status", o.status().serializedName());
            oppArr.add(oj);
        }
        root.add("live_opportunities", oppArr);

        JsonObject compatObj = new JsonObject();
        CompatRegistry.get().providers().forEach(p -> compatObj.addProperty(p.id(), p.status().name()));
        root.add("compat", compatObj);

        Path outDir = FMLPaths.CONFIGDIR.get().resolve(McaQuests.MOD_ID).resolve("diagnostics");
        Path outFile = outDir.resolve("narrative_report_" + System.currentTimeMillis() + ".json");
        try {
            Files.createDirectories(outDir);
            Files.writeString(outFile, new GsonBuilder().setPrettyPrinting().create().toJson(root));
        } catch (IOException e) {
            ctx.getSource().sendFailure(Component.literal("Failed writing diagnostic bundle: " + e.getMessage()));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Exported narrative diagnostic bundle to " + outFile), false);
        return 1;
    }

    private static int circumstanceList(CommandContext<CommandSourceStack> ctx) {
        List<Circumstance> live = CircumstanceSavedData.get(ctx.getSource().getServer()).allLive();
        if (live.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] No live circumstances."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Live circumstances (" + live.size() + "):"), false);
        for (Circumstance c : live) {
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  %s | %s | sev=%d stage=%d settle=%s [%s]",
                    c.id(), c.typeId(), c.severity(), c.stage(),
                    c.settlementId().isPresent() ? c.settlementId().getAsInt() : "-",
                    c.status().serializedName())), false);
        }
        return live.size();
    }

    private static int circumstanceInfo(CommandContext<CommandSourceStack> ctx) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        Optional<Circumstance> opt = CircumstanceSavedData.get(ctx.getSource().getServer()).get(id);
        if (opt.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("Circumstance not found: " + id));
            return 0;
        }
        Circumstance c = opt.get();
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[DIAGNOSTIC] Circumstance %s (%s): cat=%s status=%s sev=%d urg=%d stage=%d prog=%d opps=%d",
                c.id(), c.typeId(), c.category().serializedName(), c.status().serializedName(),
                c.severity(), c.urgency(), c.stage(), c.progress(), c.associatedOpportunityIds().size())), false);
        return 1;
    }

    private static int circumstanceSpawn(CommandContext<CommandSourceStack> ctx, ResourceLocation typeId, int severity) {
        ServerLevel level = ctx.getSource().getLevel();
        var nearest = QuestReputation.resolveNearest(level, net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()), 128);
        OptionalInt settle = nearest.map(c -> OptionalInt.of(c.villageId())).orElse(OptionalInt.empty());
        Optional<CircumstanceTypeDefinition> def = CircumstanceTypeRegistry.get(typeId);
        CircumstanceCategory cat = def.map(CircumstanceTypeDefinition::category).orElse(CircumstanceCategory.CUSTOM);
        CircumstanceScope scope = def.map(CircumstanceTypeDefinition::defaultScope)
                .orElse(settle.isPresent() ? CircumstanceScope.SETTLEMENT : CircumstanceScope.REGION);
        var opened = CircumstanceManager.openOrUpdate(ctx.getSource().getServer(), new CircumstanceManager.OpenSpec(
                typeId, cat, CircumstanceProvenance.GENERATED_NARRATIVE, scope,
                level.dimension().location(), settle, null, null,
                net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()),
                severity, Math.min(100, severity),
                def.map(CircumstanceTypeDefinition::defaultDurationTicks).orElse(72000L),
                0L, McaQuests.MOD_ID, "", null));
        if (opened.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("[SIMULATION] Circumstance creation rejected by world contradiction/capacity/cooldown rules."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SIMULATION] Opened circumstance " + opened.get().id() + " (" + typeId + ") severity=" + severity), true);
        return 1;
    }

    private static int circumstanceEscalate(CommandContext<CommandSourceStack> ctx) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        boolean ok = CircumstanceManager.escalate(ctx.getSource().getServer(), id, 1, 15, 10);
        if (!ok) {
            ctx.getSource().sendFailure(Component.literal("[MUTATION] Could not escalate circumstance " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[MUTATION] Escalated circumstance " + id), true);
        return 1;
    }

    private static int circumstanceResolve(CommandContext<CommandSourceStack> ctx, String outcome) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        boolean ok = CircumstanceManager.resolve(ctx.getSource().getServer(), id, outcome, null);
        if (!ok) {
            ctx.getSource().sendFailure(Component.literal("[MUTATION] Could not resolve circumstance " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[MUTATION] Resolved circumstance " + id + " as '" + outcome + "'"), true);
        return 1;
    }

    private static int circumstanceRemove(CommandContext<CommandSourceStack> ctx) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        boolean ok = CircumstanceSavedData.get(ctx.getSource().getServer()).remove(id);
        if (!ok) {
            ctx.getSource().sendFailure(Component.literal("[MUTATION] Circumstance not found: " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[MUTATION] Removed circumstance " + id), true);
        return 1;
    }

    private static int eventList(CommandContext<CommandSourceStack> ctx, int limit) {
        List<NarrativeEvent> recent = NarrativeEventBus.recentEvents();
        if (recent.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] No recent narrative events recorded."), false);
            return 0;
        }
        int start = Math.max(0, recent.size() - limit);
        List<NarrativeEvent> slice = recent.subList(start, recent.size());
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Recent events (" + slice.size() + "):"), false);
        for (NarrativeEvent e : slice) {
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  %s | src=%s auth=%s settle=%s t=%d",
                    e.typeId(), e.sourceModId(), e.authoritative(),
                    e.settlementId().isPresent() ? e.settlementId().getAsInt() : "-",
                    e.gameTime())), false);
        }
        return slice.size();
    }

    private static int eventPublish(CommandContext<CommandSourceStack> ctx, ResourceLocation typeId, int settlementId) {
        MinecraftServer server = ctx.getSource().getServer();
        ServerLevel level = ctx.getSource().getLevel();
        NarrativeEvent ev = NarrativeEvent.builder(typeId)
                .sourceModId(McaQuests.MOD_ID)
                .authoritative(false)
                .gameTime(server.overworld().getGameTime())
                .dimension(level.dimension().location())
                .settlementId(settlementId >= 0 ? OptionalInt.of(settlementId) : OptionalInt.empty())
                .pos(net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()))
                .dedupeKey("cmd:" + typeId + ":" + server.overworld().getGameTime())
                .build();
        NarrativeEventBus.PublishOutcome outcome = NarrativeEventBus.publish(server, ev);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SIMULATION] Published narrative event " + typeId + " -> " + outcome), true);
        return 1;
    }

    private static int opportunityList(CommandContext<CommandSourceStack> ctx) {
        List<QuestOpportunity> live = OpportunitySavedData.get(ctx.getSource().getServer()).allLive();
        if (live.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] No live opportunities."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Live opportunities (" + live.size() + "):"), false);
        for (QuestOpportunity o : live) {
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  %s | %s (%s) | claims=%d/%d | %s",
                    o.opportunityId(), o.questDefinitionId(), o.approachId(),
                    o.claimedByPlayers().size(), o.maxParticipants(), o.status().serializedName())), false);
        }
        return live.size();
    }

    private static int opportunityInfo(CommandContext<CommandSourceStack> ctx) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        Optional<QuestOpportunity> opt = OpportunitySavedData.get(ctx.getSource().getServer()).get(id);
        if (opt.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("Opportunity not found: " + id));
            return 0;
        }
        QuestOpportunity o = opt.get();
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[DIAGNOSTIC] Opportunity %s: quest=%s arch=%s circ=%s own=%s ch=%s claims=%d/%d status=%s",
                o.opportunityId(), o.questDefinitionId(), o.archetypeId(), o.circumstanceId(),
                o.ownership().serializedName(), o.discoveryChannel().serializedName(),
                o.claimedByPlayers().size(), o.maxParticipants(), o.status().serializedName())), false);
        return 1;
    }

    private static int opportunityRetire(CommandContext<CommandSourceStack> ctx, String reason) {
        UUID id = parseUuid(ctx, "id");
        if (id == null) return 0;
        MinecraftServer server = ctx.getSource().getServer();
        OpportunitySavedData data = OpportunitySavedData.get(server);
        Optional<QuestOpportunity> opt = data.get(id);
        if (opt.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("[MUTATION] Opportunity not found: " + id));
            return 0;
        }
        boolean ok = opt.get().transitionStatus(OpportunityStatus.RETIRED, reason, server.overworld().getGameTime());
        if (ok) data.markDirty();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[MUTATION] Opportunity " + id + " retire=" + ok + " (" + reason + ")"), true);
        return ok ? 1 : 0;
    }

    private static int graphInspect(CommandContext<CommandSourceStack> ctx, ServerPlayer player,
                                    @Nullable ResourceLocation filterQuestId) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No quest capability for " + player.getScoreboardName()));
            return 0;
        }
        int shown = 0;
        for (ActiveQuest aq : dataOpt.get().active()) {
            if (filterQuestId != null && !aq.questId().equals(filterQuestId)) {
                continue;
            }
            ActiveGraphState gs = aq.graphState();
            if (gs == null) {
                continue;
            }
            shown++;
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "[DIAGNOSTIC] %s (%s): node=%s pendingChoice=%s outcome=%s visited=%s disabledIdx=%s",
                    aq.questId(), QuestManager.logInstanceKey(aq),
                    gs.currentNodeId(), gs.isChoicePending(), gs.resolvedOutcome().serializedName(),
                    gs.visitedNodes(), gs.disabledObjectiveIndices())), false);
        }
        if (shown == 0) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "[DIAGNOSTIC] No branching quest graphs active for " + player.getScoreboardName()), false);
        }
        return shown;
    }

    private static int npcProfile(CommandContext<CommandSourceStack> ctx) {
        UUID npcId = parseUuid(ctx, "uuid");
        if (npcId == null) return 0;
        var viewOpt = NpcMotivationEngine.getProfileView(ctx.getSource().getServer(), npcId);
        if (viewOpt.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] No narrative profile recorded for NPC " + npcId), false);
            return 0;
        }
        var v = viewOpt.get();
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[DIAGNOSTIC] NPC %s (%s): prof=%s settle=%s endeavor=%s motivations=%s memories=%d",
                v.npcUuid(), v.displayName(),
                v.profession().map(ResourceLocation::toString).orElse("-"),
                v.settlementId().isPresent() ? v.settlementId().getAsInt() : "-",
                v.activeEndeavorSummary().orElse("-"),
                v.motivationSummaries(), v.recentMemoryKeys().size())), false);
        return 1;
    }

    private static int historyList(CommandContext<CommandSourceStack> ctx, int limit) {
        List<HistoricalRecord> records = WorldHistorySavedData.get(ctx.getSource().getServer()).recent(limit);
        if (records.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] World history chronicle is empty."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("[DIAGNOSTIC] Recent chronicle records (" + records.size() + "):"), false);
        for (HistoricalRecord r : records) {
            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                    "  [t=%d] %s (%s/%s) settle=%s %s",
                    r.gameTime(), r.category(), r.significance().serializedName(),
                    r.reliability().serializedName(),
                    r.settlementId().isPresent() ? r.settlementId().getAsInt() : "-",
                    r.summaryKey())), false);
        }
        return records.size();
    }

    private static int historyCompact(CommandContext<CommandSourceStack> ctx) {
        int cap = McaQuestsConfig.COMMON.maxWorldHistoryRecords.get();
        int compacted = WorldHistorySavedData.get(ctx.getSource().getServer()).compact(Math.max(32, cap / 2));
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[MUTATION] Compacted " + compacted + " older historical records into settlement era summaries."), true);
        return compacted;
    }

    private static int repairNarrativeCmd(CommandContext<CommandSourceStack> ctx) {
        int fixed = repairNarrative(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[MUTATION] Narrative repair completed; cleaned " + fixed + " orphaned reference(s)."), true);
        return fixed;
    }

    public record ClaimsRepairReport(int expiredReservationsReleased,
                                     int expiredUnclaimedClosed,
                                     int expiredActivePreserved,
                                     int failedWithReceiptFlagged,
                                     int failedWithReceiptCorrected) {
        public int totalMutated() {
            return expiredReservationsReleased + expiredUnclaimedClosed + failedWithReceiptCorrected;
        }
    }

    private static int repairClaimsCmd(CommandContext<CommandSourceStack> ctx) {
        ClaimsRepairReport report = repairClaimsDetailed(ctx.getSource().getServer(), false);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Claims repair completed: " + report.expiredReservationsReleased() + " reservation(s) released, "
                        + report.expiredUnclaimedClosed() + " expired unclaimed opportunity(ies) closed, "
                        + report.expiredActivePreserved() + " expired opportunity(ies) with active claimants preserved"
                        + (report.failedWithReceiptFlagged() > 0
                        ? "; " + report.failedWithReceiptFlagged() + " pre-fix FAILED/receipt contradiction(s) flagged (run 'repair claims confirm' after review)."
                        : ".")), true);
        return report.totalMutated();
    }

    private static int repairClaimsPreviewCmd(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        ClaimsRepairReport report = previewClaimsRepair(server);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[PREVIEW] Claims repair: " + report.expiredUnclaimedClosed() + " expired unclaimed opportunity(ies) to close, "
                        + report.expiredActivePreserved() + " expired opportunity(ies) with active claimants preserved, "
                        + report.failedWithReceiptFlagged() + " FAILED opportunity(ies) correlated with completion receipts for review."), false);
        return report.expiredUnclaimedClosed() + report.failedWithReceiptFlagged();
    }

    private static int repairClaimsConfirmCmd(CommandContext<CommandSourceStack> ctx) {
        ClaimsRepairReport report = repairClaimsDetailed(ctx.getSource().getServer(), true);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[MUTATION] Claims repair confirmed: " + report.expiredReservationsReleased() + " reservation(s) released, "
                        + report.expiredUnclaimedClosed() + " expired unclaimed closed, "
                        + report.expiredActivePreserved() + " active-claimant expired preserved, "
                        + report.failedWithReceiptCorrected() + " unambiguous FAILED/receipt world record(s) reconciled (no rewards re-paid)."), true);
        return report.totalMutated();
    }

    /** Dry-run preview of claim maintenance and pre-fix FAILED/receipt discrepancies. */
    public static ClaimsRepairReport previewClaimsRepair(MinecraftServer server) {
        if (server == null) {
            return new ClaimsRepairReport(0, 0, 0, 0, 0);
        }
        long now = server.overworld().getGameTime();
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        int unclaimedExpired = 0;
        int activeExpired = 0;
        for (QuestOpportunity opp : oppData.allLive()) {
            if (opp.isExpired(now)) {
                if (opp.claimedByPlayers().isEmpty()) {
                    unclaimedExpired++;
                } else {
                    activeExpired++;
                }
            }
        }
        int flagged = findContradictoryFailedOpportunities(server, oppData).size();
        return new ClaimsRepairReport(0, unclaimedExpired, activeExpired, flagged, 0);
    }

    /** Repairs expired unclaimed opportunities and expired order reservations; preserves active obligations. */
    public static int repairClaims(MinecraftServer server) {
        return repairClaimsDetailed(server, false).totalMutated();
    }

    public static ClaimsRepairReport repairClaimsDetailed(MinecraftServer server, boolean confirmWorldOutcomeCorrections) {
        if (server == null) {
            return new ClaimsRepairReport(0, 0, 0, 0, 0);
        }
        long now = server.overworld().getGameTime();
        long day = dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(server).currentBusinessDay();
        int expiredReservations = dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(server)
                .releaseExpiredReservations(now, day);
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        int cleanedUnclaimed = 0;
        int preservedActive = 0;
        for (QuestOpportunity opp : oppData.allLive()) {
            if (!opp.isExpired(now)) {
                continue;
            }
            if (!opp.claimedByPlayers().isEmpty()) {
                // Keep valid prior obligations settleable; intake is already closed by expiry checks.
                preservedActive++;
                continue;
            }
            if (opp.closeWithOutcome(
                    dev.otectus.mcaquests.narrative.opportunity.QuestOutcome.EXPIRED, "repair_claims", now)) {
                cleanedUnclaimed++;
            }
        }
        List<QuestOpportunity> contradictory = findContradictoryFailedOpportunities(server, oppData);
        int corrected = 0;
        if (confirmWorldOutcomeCorrections) {
            for (QuestOpportunity opp : contradictory) {
                if (opp.closeWithOutcome(
                        dev.otectus.mcaquests.narrative.opportunity.QuestOutcome.FULFILLED,
                        "repair_claims_confirmed_receipt", now)) {
                    corrected++;
                }
            }
        }
        if (cleanedUnclaimed > 0 || corrected > 0) {
            oppData.markDirty();
        }
        return new ClaimsRepairReport(expiredReservations, cleanedUnclaimed, preservedActive,
                contradictory.size(), corrected);
    }

    /**
     * Identifies terminal FAILED opportunities whose bound instance matches an existing player completion
     * receipt (e.g. from the pre-2.0.3 NeoForge completion bug). Never infers from FAILED alone.
     */
    private static List<QuestOpportunity> findContradictoryFailedOpportunities(MinecraftServer server,
                                                                                OpportunitySavedData oppData) {
        List<QuestOpportunity> matches = new java.util.ArrayList<>();
        for (QuestOpportunity opp : oppData.all()) {
            if (opp.status() != OpportunityStatus.FAILED || opp.activeQuestInstances().isEmpty()) {
                continue;
            }
            boolean matchedReceipt = false;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
                if (dataOpt.isEmpty()) continue;
                for (UUID inst : opp.activeQuestInstances()) {
                    if (dataOpt.get().completionReceipt(inst).isPresent()) {
                        matchedReceipt = true;
                        break;
                    }
                }
                if (matchedReceipt) break;
            }
            if (matchedReceipt) {
                matches.add(opp);
            }
        }
        return matches;
    }

    /** Public helper for repairing orphaned opportunity/circumstance/graph references cleanly. */
    public static int repairNarrative(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        int repairs = 0;
        long now = server.overworld().getGameTime();
        CircumstanceSavedData circData = CircumstanceSavedData.get(server);
        OpportunitySavedData oppData = OpportunitySavedData.get(server);

        for (QuestOpportunity opp : oppData.allLive()) {
            Optional<Circumstance> parent = circData.get(opp.circumstanceId());
            Optional<QuestDefinition> questDef = QuestRegistry.get(opp.questDefinitionId());
            if (parent.isEmpty() || !parent.get().isLive() || questDef.isEmpty()) {
                if (opp.transitionStatus(OpportunityStatus.RETIRED, "repair_orphan", now)) {
                    repairs++;
                }
            }
        }
        if (repairs > 0) {
            oppData.markDirty();
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
            if (dataOpt.isEmpty()) continue;
            boolean playerChanged = false;
            for (ActiveQuest aq : dataOpt.get().active()) {
                ActiveGraphState gs = aq.graphState();
                if (gs == null) {
                    continue;
                }
                Optional<QuestDefinition> defOpt = QuestRegistry.get(aq.questId());
                Optional<dev.otectus.mcaquests.narrative.graph.QuestGraphNode> nodeOpt = defOpt
                        .flatMap(d -> d.narrativeMeta().flatMap(m -> m.graph()))
                        .flatMap(g -> g.node(gs.currentNodeId()));
                if (nodeOpt.isEmpty()) {
                    // Never drop an invalid graph to force linear completion (HIGH-13): quarantine and preserve.
                    if (!aq.isGraphQuarantined()) {
                        String reason = defOpt.isEmpty() ? "missing_definition" : "missing_node";
                        aq.setGraphRecovery(new ActiveQuest.GraphRecovery(gs.currentNodeId(), reason, ""));
                        playerChanged = true;
                        repairs++;
                    }
                } else if (aq.isGraphQuarantined() && aq.tryRestoreGraphRecovery(defOpt.get())) {
                    playerChanged = true;
                    repairs++;
                }
            }
            if (playerChanged) {
                QuestManager.syncLog(player);
            }
        }
        return repairs;
    }

    @Nullable
    private static UUID parseUuid(CommandContext<CommandSourceStack> ctx, String arg) {
        String raw = StringArgumentType.getString(ctx, arg);
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal("Invalid UUID: " + raw));
            return null;
        }
    }
}
