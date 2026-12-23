package dev.otectus.mcaquests.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.FtbqBridge;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.mca.McaBinding;
import dev.otectus.mcaquests.compat.mca.McaGiftHookProbe;
import dev.otectus.mcaquests.data.FtbqReferenceWalker;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.network.FtbqEditorIdsSync;
import dev.otectus.mcaquests.event.ConversationCredit;
import dev.otectus.mcaquests.project.ProjectManager;
import dev.otectus.mcaquests.project.ProjectRecovery;
import dev.otectus.mcaquests.project.data.ProjectRegistry;
import dev.otectus.mcaquests.project.state.PendingReward;
import dev.otectus.mcaquests.project.state.ProjectSavedData;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.delivery.DeliveryView;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.reputation.ReputationService;
import dev.otectus.mcaquests.quest.reputation.ReputationTier;
import dev.otectus.mcaquests.quest.reputation.ReputationTierSet;
import dev.otectus.mcaquests.quest.reputation.ReputationTiers;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.situation.SituationDefinition;
import dev.otectus.mcaquests.quest.situation.SituationManager;
import dev.otectus.mcaquests.quest.situation.SituationRegistry;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.title.TitleService;
import dev.otectus.mcaquests.quest.OfferSessionService;
import dev.otectus.mcaquests.state.OfferSession;
import dev.otectus.mcaquests.quest.guidance.ActiveGuidance;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import dev.otectus.mcaquests.quest.guidance.GuidanceSnapshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraft.ChatFormatting;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.level.ServerLevel;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.PlayerTitles;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Locale;

/**
 * Admin/debug commands under {@code /mcaquests} (spec section 24). {@code debug villager} exercises
 * the entire {@link McaCompat} adapter end-to-end, and {@code debug mca} reports which MCA package
 * layout the runtime binding resolved against — ask for that one first on any MCA-shaped bug report.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class McaQuestsCommand {

    private McaQuestsCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    /**
     * {@code <operation> <objective> <argument>}, which previews, then {@code confirm [reason]}, which
     * applies what was previewed (1.8.1, {@code QuestRepair}).
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> repairOperation(
            String name, com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> argument) {
        return Commands.literal(name)
                .then(Commands.argument("objective", IntegerArgumentType.integer(0))
                        .then(argument
                                .executes(ctx -> repair(ctx, name, false, ""))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> repair(ctx, name, true, ""))
                                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                                .executes(ctx -> repair(ctx, name, true,
                                                        StringArgumentType.getString(ctx, "reason")))))));
    }

    private static int debugActive(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        dev.otectus.mcaquests.quest.QuestRepair.Found found = dev.otectus.mcaquests.quest.QuestRepair.find(target,
                StringArgumentType.getString(ctx, "instance"));
        if (!found.found()) {
            ctx.getSource().sendFailure(Component.literal(found.problem()));
            return 0;
        }
        dev.otectus.mcaquests.quest.QuestRepair.inspect(target, found.active())
                .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> ctx, String name, boolean confirm, String reason)
            throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        dev.otectus.mcaquests.quest.QuestRepair.Found found = dev.otectus.mcaquests.quest.QuestRepair.find(target,
                StringArgumentType.getString(ctx, "instance"));
        if (!found.found()) {
            ctx.getSource().sendFailure(Component.literal(found.problem()));
            return 0;
        }
        String argument = switch (name) {
            case "legacy-dimension" -> ResourceLocationArgument.getId(ctx, "argument").toString();
            case "credit", "accept-building" -> String.valueOf(IntegerArgumentType.getInteger(ctx, "argument"));
            default -> StringArgumentType.getString(ctx, "argument");
        };
        dev.otectus.mcaquests.quest.QuestRepair.Operation operation = new dev.otectus.mcaquests.quest.QuestRepair
                .Operation(name, IntegerArgumentType.getInteger(ctx, "objective"), argument);
        String operator = ctx.getSource().getTextName();
        ServerPlayer operatorPlayer = ctx.getSource().getPlayer();
        if (!confirm) {
            dev.otectus.mcaquests.quest.QuestRepair.preview(operator, operatorPlayer, target, found.active(), operation)
                    .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
            return 1;
        }
        Component result = dev.otectus.mcaquests.quest.QuestRepair.apply(operator, operatorPlayer, target,
                found.active(), operation, reason);
        ctx.getSource().sendSuccess(() -> result, true);
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> publication() {
        var command = Commands.literal("publication");
        for (var choice : dev.otectus.mcaquests.narrative.fieldwork.PublicationChoice.values()) {
            command.then(Commands.literal(choice.serializedName()).executes(ctx -> {
                var player = ctx.getSource().getPlayerOrException();
                player.getPersistentData().putString(
                        dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective.NEXT_PUBLICATION, choice.serializedName());
                player.sendSystemMessage(Component.translatable("mcaquests.study.choice", choice.serializedName()));
                return 1;
            }));
        }
        return command;
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mcaquests")
                .then(BoardCommands.board())
                .then(publication())
                .then(Commands.literal("list")
                        .requires(src -> src.hasPermission(2))
                        .executes(McaQuestsCommand::listQuests))
                .then(Commands.literal("validate")
                        .requires(src -> src.hasPermission(3))
                        .executes(McaQuestsCommand::validateQuests))
                .then(Commands.literal("reload")
                        .requires(src -> src.hasPermission(3))
                        .executes(McaQuestsCommand::reloadQuests))
                .then(Commands.literal("export-schema")
                        .requires(src -> src.hasPermission(3))
                        .executes(McaQuestsCommand::exportSchema))
                .then(NarrativeCommands.narrativeCommand())
                .then(NarrativeCommands.circumstanceCommand())
                .then(NarrativeCommands.eventCommand())
                .then(NarrativeCommands.opportunityCommand())
                .then(NarrativeCommands.graphCommand())
                .then(NarrativeCommands.npcCommand())
                .then(NarrativeCommands.historyCommand())
                .then(NarrativeCommands.repairCommand())
                .then(Commands.literal("debug")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("villager")
                                .executes(McaQuestsCommand::debugVillager))
                        .then(Commands.literal("mca")
                                .executes(McaQuestsCommand::debugMca))
                        .then(Commands.literal("hooks")
                                .executes(McaQuestsCommand::debugHooks))
                        .then(Commands.literal("perf")
                                .executes(McaQuestsCommand::debugPerf)
                                .then(Commands.literal("reset")
                                        .executes(McaQuestsCommand::debugPerfReset)))
                        .then(Commands.literal("delivery")
                                .executes(McaQuestsCommand::debugDelivery))
                        .then(Commands.literal("quest")
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::debugQuest)))
                        .then(Commands.literal("guidance")
                                .executes(McaQuestsCommand::debugGuidance))
                        .then(Commands.literal("waypoints")
                                .executes(McaQuestsCommand::debugWaypoints))
                        .then(Commands.literal("offers")
                                .executes(McaQuestsCommand::debugOffers)
                                .then(Commands.literal("reroll")
                                        .executes(McaQuestsCommand::debugOffersReroll)))
                        .then(Commands.literal("economy")
                                .executes(ctx -> debugEconomy(ctx, ""))
                                .then(Commands.argument("settlement", StringArgumentType.word())
                                        .executes(ctx -> debugEconomy(ctx, StringArgumentType.getString(ctx, "settlement")))))
                        .then(Commands.literal("simulation")
                                .executes(McaQuestsCommand::debugSimulation))
                        // 1.8.1: one ACCEPTED copy, not an offer: progress, history, bindings, refusals.
                        .then(Commands.literal("active")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> {
                                            dev.otectus.mcaquests.quest.QuestRepair.list(EntityArgument.getPlayer(ctx, "player"))
                                                    .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
                                            return 1;
                                        })
                                        .then(Commands.argument("instance", StringArgumentType.string())
                                                .executes(McaQuestsCommand::debugActive)))))
                .then(Commands.literal("quest")
                        .requires(src -> src.hasPermission(3))
                        .then(Commands.literal("rebase")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("id", ResourceLocationArgument.id())
                                                .executes(ctx -> {
                                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                                    QuestManager.previewRebase(target, ResourceLocationArgument.getId(ctx, "id"))
                                                            .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
                                                    return 1;
                                                })
                                                .then(Commands.literal("confirm")
                                                        .executes(ctx -> {
                                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                                            Component result = QuestManager.applyRebase(target,
                                                                    ResourceLocationArgument.getId(ctx, "id"));
                                                            ctx.getSource().sendSuccess(() -> result, true);
                                                            return 1;
                                                        })))))
                        // 1.8.1: repair one accepted copy, one objective, by a previewed operation.
                        .then(Commands.literal("repair")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("instance", StringArgumentType.string())
                                                .then(Commands.literal("preview")
                                                        .executes(McaQuestsCommand::debugActive))
                                                .then(repairOperation("rebind",
                                                        Commands.argument("argument", StringArgumentType.word())
                                                                .suggests((c, b) -> {
                                                                    b.suggest("giver");
                                                                    b.suggest("here");
                                                                    return b.buildFuture();
                                                                })))
                                                .then(repairOperation("legacy-dimension",
                                                        Commands.argument("argument", ResourceLocationArgument.id())))
                                                .then(repairOperation("credit",
                                                        Commands.argument("argument", IntegerArgumentType.integer(1))))
                                                .then(repairOperation("accept-building",
                                                        Commands.argument("argument", IntegerArgumentType.integer()))))))
                        // 1.8.0: a copy held after a hand-over that could not be verified undone. The
                        // same preview-then-confirm shape as rebase.
                        .then(Commands.literal("release")
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("id", ResourceLocationArgument.id())
                                                .executes(ctx -> {
                                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                                    QuestManager.previewRelease(target, ResourceLocationArgument.getId(ctx, "id"))
                                                            .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
                                                    return 1;
                                                })
                                                .then(Commands.literal("confirm")
                                                        .executes(ctx -> {
                                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                                            Component result = QuestManager.applyRelease(target,
                                                                    ResourceLocationArgument.getId(ctx, "id"));
                                                            ctx.getSource().sendSuccess(() -> result, true);
                                                            return 1;
                                                        }))))))
                .then(Commands.literal("rewards")
                        .then(Commands.literal("held")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(McaQuestsCommand::rewardsHeld)))
                        .then(Commands.literal("retry")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(McaQuestsCommand::rewardsRetry))))
                        .then(Commands.literal("dismiss")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(McaQuestsCommand::rewardsDismiss)))))
                .then(Commands.literal("escort")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("release")
                                .then(Commands.argument("targets", EntityArgument.entities())
                                        .executes(McaQuestsCommand::escortRelease))))
                .then(Commands.literal("project")
                        .then(Commands.literal("list")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::projectList))
                        .then(Commands.literal("info")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::projectInfo)))
                        .then(Commands.literal("validate")
                                .requires(src -> src.hasPermission(3))
                                .executes(McaQuestsCommand::projectValidate))
                        .then(Commands.literal("reset")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::projectReset)
                                        .then(Commands.literal("all")
                                                .executes(ctx -> projectBulk(ctx, ProjectRecovery.Operation.BULK_RESET)))))
                        .then(Commands.literal("advance")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::projectAdvance)
                                        .then(Commands.literal("all")
                                                .executes(ctx -> projectBulk(ctx, ProjectRecovery.Operation.BULK_SKIP)))))
                        // 1.7.0: one instance at a time. Read-only at level 2; every change is a preview
                        // that issues a token, applied by `confirm` at level 3.
                        .then(Commands.literal("instances")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::projectInstances)))
                        .then(Commands.literal("instance")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1))
                                                .then(Commands.literal("info")
                                                        .executes(McaQuestsCommand::projectInstanceInfo))
                                                .then(Commands.literal("recheck")
                                                        .executes(McaQuestsCommand::projectInstanceRecheck))
                                                .then(Commands.literal("skip")
                                                        .requires(src -> src.hasPermission(3))
                                                        .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.SKIP_NO_REWARDS, -1, 0))
                                                        .then(Commands.literal("normal_rewards")
                                                                .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.SKIP_NORMAL_REWARDS, -1, 0))))
                                                .then(Commands.literal("reset")
                                                        .requires(src -> src.hasPermission(3))
                                                        .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.RESET, -1, 0)))
                                                .then(Commands.literal("rebase")
                                                        .requires(src -> src.hasPermission(3))
                                                        .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.REBASE, -1, 0)))
                                                .then(Commands.literal("rebind")
                                                        .requires(src -> src.hasPermission(3))
                                                        .then(Commands.literal("anchor")
                                                                .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.REBIND_ANCHOR, -1, 0)))
                                                        .then(Commands.literal("village")
                                                                .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.REBIND_VILLAGE, -1, 0))))
                                                .then(Commands.literal("rebaseline")
                                                        .requires(src -> src.hasPermission(3))
                                                        .then(Commands.argument("objective", IntegerArgumentType.integer(0))
                                                                .then(Commands.argument("value", IntegerArgumentType.integer(0))
                                                                        .executes(ctx -> projectPreview(ctx, ProjectRecovery.Operation.REBASELINE,
                                                                                IntegerArgumentType.getInteger(ctx, "objective"),
                                                                                IntegerArgumentType.getInteger(ctx, "value")))))))))
                        .then(Commands.literal("confirm")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("token", StringArgumentType.word())
                                        .executes(McaQuestsCommand::projectConfirm)))
                        .then(Commands.literal("debug")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::projectDebug)))
                        .then(Commands.literal("pending")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                        .executes(McaQuestsCommand::projectPending)
                                        .then(Commands.literal("retry")
                                                .requires(src -> src.hasPermission(3))
                                                .executes(McaQuestsCommand::projectPendingRetry)))))
                .then(Commands.literal("situation")
                        .then(Commands.literal("list")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::situationList))
                        .then(Commands.literal("info")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .executes(McaQuestsCommand::situationInfo)))
                        .then(Commands.literal("validate")
                                .requires(src -> src.hasPermission(3))
                                .executes(McaQuestsCommand::situationValidate))
                        .then(Commands.literal("debug")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::situationDebug))
                        .then(Commands.literal("food")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::situationFood))
                        .then(Commands.literal("trace")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.literal("on").executes(ctx -> situationTrace(ctx, Boolean.TRUE)))
                                .then(Commands.literal("off").executes(ctx -> situationTrace(ctx, Boolean.FALSE)))
                                .then(Commands.literal("config").executes(ctx -> situationTrace(ctx, null)))))
                .then(Commands.literal("reputation")
                        .then(Commands.literal("get")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("village", IntegerArgumentType.integer())
                                        .executes(McaQuestsCommand::reputationGet)))
                        .then(Commands.literal("set")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("village", IntegerArgumentType.integer())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer())
                                                .executes(McaQuestsCommand::reputationSet))))
                        .then(Commands.literal("add")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("village", IntegerArgumentType.integer())
                                        .then(Commands.argument("delta", IntegerArgumentType.integer())
                                                .executes(McaQuestsCommand::reputationAdd))))
                        .then(Commands.literal("tiers")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::reputationTiers)))
                .then(Commands.literal("title")
                        .then(Commands.literal("grant")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("title", ResourceLocationArgument.id())
                                                .executes(McaQuestsCommand::titleGrant)
                                                .then(Commands.argument("village", IntegerArgumentType.integer())
                                                        .executes(McaQuestsCommand::titleGrantVillage)))))
                        .then(Commands.literal("list")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(McaQuestsCommand::titleList)))
                        .then(Commands.literal("clear")
                                .requires(src -> src.hasPermission(3))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(McaQuestsCommand::titleClear))))
                .then(Commands.literal("ftbq")
                        .then(Commands.literal("status")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::ftbqStatus))
                        .then(Commands.literal("validate")
                                .requires(src -> src.hasPermission(3))
                                .executes(McaQuestsCommand::ftbqValidate))
                        .then(Commands.literal("recheck")
                                .requires(src -> src.hasPermission(2))
                                .executes(McaQuestsCommand::ftbqRecheckSelf)
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(McaQuestsCommand::ftbqRecheckPlayer))))
                .then(CompatCommands.build()));
    }

    /**
     * Operator-facing label for a player: their MCA character name plus their unique Minecraft username
     * when the two differ. MCA names are player-settable and non-unique, so the username keeps admin
     * feedback tied to a specific account (a mistargeted grant is otherwise undetectable from output).
     */
    private static String adminName(ServerPlayer player) {
        String mca = McaCompat.getPlayerName(player);
        String account = player.getGameProfile().getName();
        return mca.equals(account) ? account : mca + " (" + account + ")";
    }

    private static int titleGrant(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        ResourceLocation title = ResourceLocationArgument.getId(ctx, "title");
        String name = adminName(target);
        boolean added = TitleService.grantGlobal(target, title);
        ctx.getSource().sendSuccess(() -> Component.literal((added ? "Granted" : "Already had")
                + " global title '" + title + "' to " + name + "."), true);
        return added ? 1 : 0;
    }

    private static int titleGrantVillage(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        ResourceLocation title = ResourceLocationArgument.getId(ctx, "title");
        int village = IntegerArgumentType.getInteger(ctx, "village");
        String name = adminName(target);
        boolean added = TitleService.grantVillage(target, village, title);
        ctx.getSource().sendSuccess(() -> Component.literal((added ? "Granted" : "Already had")
                + " title '" + title + "' to " + name
                + " for village #" + village + "."), true);
        return added ? 1 : 0;
    }

    private static int titleList(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        String name = adminName(target);
        PlayerTitles titles = QuestCapabilities.get(target).map(PlayerQuestData::titles).orElse(null);
        if (titles == null || titles.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    name + " has no titles."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Titles for " + name + ":"), false);
        if (!titles.global().isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(" global: " + titles.global()), false);
        }
        titles.byVillage().forEach((village, set) -> ctx.getSource().sendSuccess(
                () -> Component.literal(" village " + village + ": " + set), false));
        return titles.global().size() + titles.byVillage().values().stream().mapToInt(java.util.Set::size).sum();
    }

    private static int titleClear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        String name = adminName(target);
        QuestCapabilities.get(target).ifPresent(d -> {
            d.titles().clear();
            dev.otectus.mcaquests.quest.JournalService.markDirty(target.getUUID());
        });
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Cleared all titles for " + name + "."), true);
        return 1;
    }

    // ---------------------------------------------------------------- ftbq (spec §21, task M5.3)

    /**
     * {@code /mcaquests ftbq status}: whether FTB Quests is present, its version (via {@link ModList},
     * core-safe — no {@code compat.ftbq} import needed), whether the real bridge started, the
     * {@code enableFtbQuestsIntegration} master switch, the mcaquests task/reward counts currently in
     * the book, and whether the editor known-ids sync is active. Degrades to a single line when FTB
     * Quests isn't even installed (spec §24).
     */
    private static int ftbqStatus(CommandContext<CommandSourceStack> ctx) {
        boolean detected = ModList.get() != null && ModList.get().isLoaded("ftbquests");
        if (!detected) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.status.not_installed"), false);
            return 0;
        }
        String version = ModList.get().getModContainerById("ftbquests")
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("?");
        FtbqBridge bridge = FtbqBridge.Holder.get();
        boolean bridgeActive = bridge.isReal();
        boolean masterSwitch = McaQuestsConfig.COMMON.enableFtbQuestsIntegration.get();
        boolean idsSync = FtbqEditorIdsSync.shouldSync();

        ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.status.detected", version), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(bridgeActive
                ? "mcaquests.command.ftbq.status.bridge_active"
                : "mcaquests.command.ftbq.status.bridge_inactive"), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(masterSwitch
                ? "mcaquests.command.ftbq.status.master_switch_on"
                : "mcaquests.command.ftbq.status.master_switch_off"), false);
        if (bridgeActive) {
            int[] counts = bridge.integrationObjectCounts();
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.status.book_objects",
                    counts[0], counts[1]), false);
        } else {
            // The Noop bridge can only ever answer {0, 0} — an honest "unavailable" beats a fake zero count.
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("mcaquests.command.ftbq.status.book_objects_unavailable"), false);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(idsSync
                ? "mcaquests.command.ftbq.status.ids_sync_on"
                : "mcaquests.command.ftbq.status.ids_sync_off"), false);
        return 1;
    }

    /**
     * {@code /mcaquests ftbq validate}: the two §21 sweeps, with the severity model both spec passages
     * imply. A finding is an <b>error</b> only when the id is genuinely malformed (could never resolve
     * against any registry state — {@link FtbqBridge.BookReference#malformed()}); an unresolved but
     * well-formed reference is a <b>warning</b> in BOTH directions, because both directions bless the
     * forward-reference pattern: spec §20 says book authors "legitimately reference ids from datapacks
     * they haven't written yet", and §17 (via {@link dev.otectus.mcaquests.compat.FtbqIds}) says a
     * datapack may reference a book chapter/quest/task that hasn't been built yet. The MCA → book
     * sweep can only ever produce warnings here: {@code FtbqIds.hexIdCodec} already rejects malformed
     * hex ids at datapack load, so every id the walker sees is well-formed by construction. Errors go
     * through {@code sendFailure}; warnings through {@code sendSuccess}, so a forward reference never
     * renders as a failure. Degrades to a single line when FTB Quests is absent or the integration is
     * disabled (spec §24).
     */
    private static int ftbqValidate(CommandContext<CommandSourceStack> ctx) {
        FtbqBridge bridge = FtbqBridge.Holder.get();
        if (!bridge.isAvailable()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.validate.inactive"), false);
            return 1;
        }

        List<FtbqBridge.BookReference> bookErrors = new ArrayList<>();
        List<FtbqBridge.BookReference> bookWarnings = new ArrayList<>();
        for (FtbqBridge.BookReference ref : bridge.validateBookReferences()) {
            (ref.malformed() ? bookErrors : bookWarnings).add(ref);
        }
        List<FtbqReferenceWalker.Reference> datapackWarnings = new ArrayList<>();
        for (QuestDefinition def : QuestRegistry.all()) {
            for (FtbqReferenceWalker.Reference ref : FtbqReferenceWalker.collect(def)) {
                boolean resolves = switch (ref.kind()) {
                    case QUEST -> bridge.questIdExists(ref.hexId());
                    case CHAPTER -> bridge.chapterIdExists(ref.hexId());
                    case TASK -> bridge.taskIdExists(ref.hexId());
                };
                if (!resolves) {
                    datapackWarnings.add(ref);
                }
            }
        }

        if (bookErrors.isEmpty() && bookWarnings.isEmpty() && datapackWarnings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.validate.all_valid"), false);
        }
        if (!bookErrors.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("mcaquests.command.ftbq.validate.book_errors_header",
                    bookErrors.size()));
            bookErrors.forEach(ref -> ctx.getSource().sendFailure(Component.translatable(
                    "mcaquests.command.ftbq.validate.book_finding.malformed",
                    ref.chapterName(), ref.questCode(), ref.taskName(), ref.field(), ref.unknownId())));
        }
        if (!bookWarnings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.validate.book_warnings_header",
                    bookWarnings.size()), false);
            bookWarnings.forEach(ref -> ctx.getSource().sendSuccess(() -> Component.translatable(
                    "mcaquests.command.ftbq.validate.book_finding.unresolved",
                    ref.chapterName(), ref.questCode(), ref.taskName(), ref.field(), ref.unknownId()), false));
        }
        if (!datapackWarnings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.validate.datapack_warnings_header",
                    datapackWarnings.size()), false);
            datapackWarnings.forEach(ref -> ctx.getSource().sendSuccess(() -> Component.translatable(
                    "mcaquests.command.ftbq.validate.datapack_finding",
                    ref.questId(), ref.field(), ref.kind().name().toLowerCase(Locale.ROOT), ref.hexId()), false));
        }
        int errorCount = bookErrors.size();
        int warningCount = bookWarnings.size() + datapackWarnings.size();
        ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.validate.summary",
                errorCount, warningCount), false);
        return errorCount == 0 ? 1 : 0;
    }

    private static int ftbqRecheckSelf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return ftbqRecheck(ctx, ctx.getSource().getPlayerOrException());
    }

    private static int ftbqRecheckPlayer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return ftbqRecheck(ctx, EntityArgument.getPlayer(ctx, "player"));
    }

    /** {@code /mcaquests ftbq recheck [player]}: {@code bridge.recheckAll} for {@code target} (default self). */
    private static int ftbqRecheck(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        FtbqBridge bridge = FtbqBridge.Holder.get();
        if (!bridge.isAvailable()) {
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.recheck.inactive"), false);
            return 0;
        }
        String name = adminName(target);
        bridge.recheckAll(target);
        ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.ftbq.recheck.done", name), true);
        return 1;
    }

    private static int reputationGet(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int village = IntegerArgumentType.getInteger(ctx, "village");
        MinecraftServer server = ctx.getSource().getServer();
        // Standing is per player from 1.1.0, so this reports the executor's own standing. An
        // administrator inspecting somebody else uses /mcareputation get <player>, which exists
        // precisely because this command's signature cannot name one.
        ServerPlayer viewer = ctx.getSource().getPlayerOrException();
        int rep = dev.otectus.mcaquests.quest.reputation.QuestReputation.score(viewer,
                dev.otectus.mcaquests.quest.reputation.QuestReputation.inLevel(ctx.getSource().getLevel(), village));
        ReputationTierSet ladder = ReputationTiers.getDefault();
        ReputationTier tier = ladder.tierFor(rep);
        String next = ladder.nextTier(rep)
                .map(t -> t.name() + " at " + t.threshold())
                .orElse("(max)");
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Village #" + village + ": reputation " + rep + " — tier " + tier.name() + " — next: " + next), false);
        return rep;
    }

    private static int reputationSet(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int village = IntegerArgumentType.getInteger(ctx, "village");
        int amount = IntegerArgumentType.getInteger(ctx, "amount");
        MinecraftServer server = ctx.getSource().getServer();
        ServerPlayer subject = ctx.getSource().getPlayerOrException();
        var community = dev.otectus.mcaquests.quest.reputation.QuestReputation.inLevel(ctx.getSource().getLevel(), village);
        int current = dev.otectus.mcaquests.quest.reputation.QuestReputation.score(subject, community);
        long delta = (long) amount - current;
        if (delta < Integer.MIN_VALUE || delta > Integer.MAX_VALUE) {
            ctx.getSource().sendFailure(Component.literal("Requested reputation change is outside the supported integer range."));
            return 0;
        }
        int newRep = dev.otectus.mcaquests.quest.reputation.QuestReputation.award(server, subject.getUUID(),
                community, (int) delta, null, null, null);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Village #" + village + " reputation set to " + newRep + "."), true);
        return newRep;
    }

    private static int reputationAdd(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        int village = IntegerArgumentType.getInteger(ctx, "village");
        int delta = IntegerArgumentType.getInteger(ctx, "delta");
        MinecraftServer server = ctx.getSource().getServer();
        ServerPlayer subject = ctx.getSource().getPlayerOrException();
        int newRep = dev.otectus.mcaquests.quest.reputation.QuestReputation.award(server, subject.getUUID(),
                dev.otectus.mcaquests.quest.reputation.QuestReputation.inLevel(ctx.getSource().getLevel(), village), delta, null, null, null);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Village #" + village + " reputation now " + newRep + " (" + (delta >= 0 ? "+" : "") + delta + ")."), true);
        return newRep;
    }

    private static int reputationTiers(CommandContext<CommandSourceStack> ctx) {
        ReputationTierSet ladder = ReputationTiers.getDefault();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Default reputation ladder (" + ladder.tiers().size() + " tier(s)):"), false);
        for (ReputationTier tier : ladder.tiers()) {
            String title = tier.grantsTitle().map(t -> "  grants " + t).orElse("");
            ctx.getSource().sendSuccess(() -> Component.literal(
                    " - " + tier.threshold() + "+  " + tier.name() + " [" + tier.id() + "]" + title), false);
        }
        return ladder.tiers().size();
    }

    private static ServerPlayer asPlayer(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getEntity() instanceof ServerPlayer p ? p : null;
    }

    private static int projectList(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        List<ProjectState> instances = ProjectManager.activeInstances(server);
        ctx.getSource().sendSuccess(() -> Component.literal(
                ProjectRegistry.size() + " project definition(s) loaded; " + instances.size() + " active instance(s):"), false);
        for (ProjectState state : instances) {
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + state.projectId()
                    + " [" + state.scope().lower() + "] key=" + state.identity()
                    + " phase " + (state.currentPhase() + 1) + " (" + state.status().lower() + ")"), false);
        }
        return instances.size();
    }

    private static int projectInfo(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        MinecraftServer server = ctx.getSource().getServer();
        List<ProjectState> matching = ProjectManager.activeInstances(server).stream()
                .filter(s -> s.projectId().equals(id)).toList();
        if (matching.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No active instance of '" + id + "'. Use /mcaquests project list."));
            return 0;
        }
        for (ProjectState state : matching) {
            ctx.getSource().sendSuccess(() -> Component.literal(id + " [" + state.scope().lower() + "] "
                    + state.identity() + "  phase " + (state.currentPhase() + 1)
                    + "  status=" + state.status().lower()
                    + "  sponsors=" + state.sponsors().size()
                    + "  participants=" + state.participants().size()
                    + "  reputation=" + ProjectManager.reputationOf(server, state.identity())), false);
            for (int i = 0; i < state.progressCount(); i++) {
                final int idx = i;
                ctx.getSource().sendSuccess(() -> Component.literal(
                        "   objective " + idx + ": shared " + state.progress(idx).count()), false);
            }
        }
        return matching.size();
    }

    private static int projectValidate(CommandContext<CommandSourceStack> ctx) {
        List<String> errors = ProjectRegistry.lastErrors();
        if (errors.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "All " + ProjectRegistry.size() + " loaded project(s) are valid."), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(errors.size() + " project note(s) from the last load:"), false);
        errors.forEach(e -> ctx.getSource().sendSuccess(() -> Component.literal(" - " + e), false));
        return 0;
    }

    /**
     * The pre-1.7.0 bare form. It still works when exactly one instance matches — that one is the only
     * reading of the request — and refuses otherwise, listing the instances, rather than silently resetting
     * every village running the project. {@code reset <id> all} is the explicit, confirmed bulk form.
     */
    private static int projectReset(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        MinecraftServer server = ctx.getSource().getServer();
        List<ProjectState> matching = ProjectRecovery.instancesOf(server, id);
        if (matching.size() != 1) {
            return refuseAmbiguous(ctx, id, matching, "reset");
        }
        int n = ProjectManager.adminReset(server, id);
        ctx.getSource().sendSuccess(() -> Component.literal("Reset " + n + " instance of '" + id + "'."), true);
        return n;
    }

    /** As {@link #projectReset}: one match only, no rewards; {@code advance <id> all} for bulk. */
    private static int projectAdvance(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        MinecraftServer server = ctx.getSource().getServer();
        List<ProjectState> matching = ProjectRecovery.instancesOf(server, id).stream()
                .filter(state -> !state.status().isTerminal()).toList();
        if (matching.size() != 1) {
            return refuseAmbiguous(ctx, id, matching, "advance");
        }
        int n = ProjectManager.adminAdvance(server, id);
        ctx.getSource().sendSuccess(() -> Component.literal("Advanced " + n + " instance of '" + id
                + "' one phase, without rewards."), true);
        return n;
    }

    private static int refuseAmbiguous(CommandContext<CommandSourceStack> ctx, ResourceLocation id,
                                       List<ProjectState> matching, String verb) {
        MinecraftServer server = ctx.getSource().getServer();
        if (matching.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No instance of '" + id + "' to " + verb + "."));
            return 0;
        }
        ctx.getSource().sendFailure(Component.literal("Refused: '" + id + "' has " + matching.size()
                + " instances, and a bare id would " + verb + " all of them. Pick one with "
                + "/mcaquests project instance " + id + " <n> ..., or use '" + verb + " " + id
                + " all' to preview every one."));
        List<ProjectState> all = ProjectRecovery.instancesOf(server, id);
        for (int i = 0; i < all.size(); i++) {
            Component line = ProjectRecovery.summary(server, i + 1, all.get(i));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 0;
    }

    private static int projectBulk(CommandContext<CommandSourceStack> ctx, ProjectRecovery.Operation operation) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        ProjectRecovery.previewBulk(ctx.getSource().getTextName(), ctx.getSource().getServer(), id, operation)
                .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    private static int projectInstances(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        MinecraftServer server = ctx.getSource().getServer();
        List<ProjectState> all = ProjectRecovery.instancesOf(server, id);
        if (all.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No instance of '" + id + "'."));
            return 0;
        }
        for (int i = 0; i < all.size(); i++) {
            Component line = ProjectRecovery.summary(server, i + 1, all.get(i));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return all.size();
    }

    private static java.util.Optional<ProjectState> selectedInstance(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        int n = IntegerArgumentType.getInteger(ctx, "n");
        java.util.Optional<ProjectState> state = ProjectRecovery.instance(ctx.getSource().getServer(), id, n);
        if (state.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No instance #" + n + " of '" + id
                    + "'. List them with /mcaquests project instances " + id + "."));
        }
        return state;
    }

    private static int projectInstanceInfo(CommandContext<CommandSourceStack> ctx) {
        return selectedInstance(ctx).map(state -> {
            ProjectRecovery.describe(ctx.getSource().getServer(), state)
                    .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
            return 1;
        }).orElse(0);
    }

    /** Runs exactly the periodic sweep for one instance and refreshes every open view of it. */
    private static int projectInstanceRecheck(CommandContext<CommandSourceStack> ctx) {
        return selectedInstance(ctx).map(state -> {
            MinecraftServer server = ctx.getSource().getServer();
            dev.otectus.mcaquests.project.state.ProjectSavedData data =
                    dev.otectus.mcaquests.project.state.ProjectSavedData.get(server);
            boolean changed = ProjectManager.pollOne(server, data, state, true);
            server.getPlayerList().getPlayers().forEach(ProjectManager::syncProjects);
            dev.otectus.mcaquests.project.ProjectMenuSessions.refreshAll(server);
            ctx.getSource().sendSuccess(() -> Component.literal("Rechecked " + state.key().asString() + ": "
                    + (changed ? "state changed" : "no change") + ". Now phase " + (state.currentPhase() + 1)
                    + ", " + state.status().lower() + "."), false);
            ProjectRecovery.describe(server, state).forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
            return 1;
        }).orElse(0);
    }

    private static int projectPreview(CommandContext<CommandSourceStack> ctx, ProjectRecovery.Operation operation,
                                      int objective, int value) {
        return selectedInstance(ctx).map(state -> {
            ProjectRecovery.preview(ctx.getSource().getTextName(), ctx.getSource().getServer(), state, operation,
                    objective, value).forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
            return 1;
        }).orElse(0);
    }

    private static int projectConfirm(CommandContext<CommandSourceStack> ctx) {
        Component result = ProjectRecovery.confirm(ctx.getSource().getTextName(), ctx.getSource().getServer(),
                StringArgumentType.getString(ctx, "token"));
        ctx.getSource().sendSuccess(() -> result, true);
        return 1;
    }

    private static int projectDebug(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }
        ProjectManager.explainAvailability(player, target, id)
                .forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    /**
     * Lists what a player is still owed, including entries held after repeated delivery failures.
     * Resolves through the profile cache so an offline player — the usual case for owed rewards — can
     * be inspected by name.
     */
    private static int projectPending(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        MinecraftServer server = ctx.getSource().getServer();
        GameProfile profile = singleProfile(ctx);
        List<PendingReward> owed = ProjectSavedData.get(server).pendingOf(profile.getId());
        if (owed.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "mcaquests.command.project.pending.none", profile.getName()), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.command.project.pending.header",
                owed.size(), profile.getName()), false);
        for (PendingReward reward : owed) {
            ctx.getSource().sendSuccess(() -> reward.kind() == PendingReward.Kind.BANKED
                    ? Component.translatable("mcaquests.command.project.pending.banked",
                            reward.banked().type().name().toLowerCase(Locale.ROOT), reward.attempts())
                    : Component.translatable("mcaquests.command.project.pending.phase",
                            String.valueOf(reward.projectId()), reward.phase() + 1, reward.rewardIndex(),
                            reward.attempts()), false);
            if (ProjectManager.isHeld(reward)) {
                ctx.getSource().sendSuccess(() -> Component.translatable(
                        "mcaquests.command.project.pending.held"), false);
            }
        }
        return owed.size();
    }

    /** Clears the attempt counts so held entries are tried again, and runs a pass if the player is online. */
    private static int projectPendingRetry(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        MinecraftServer server = ctx.getSource().getServer();
        GameProfile profile = singleProfile(ctx);
        int reset = ProjectManager.resetPendingAttempts(server, profile.getId());
        ServerPlayer online = server.getPlayerList().getPlayer(profile.getId());
        if (online != null) {
            ProjectManager.deliverPending(online);
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "mcaquests.command.project.pending.retried", reset, profile.getName()), true);
        } else {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "mcaquests.command.project.pending.retry_queued", reset, profile.getName()), true);
        }
        return reset;
    }

    /** A single profile, so "pending @a" cannot silently report on one arbitrary player. */
    private static GameProfile singleProfile(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Collection<GameProfile> profiles = GameProfileArgument.getGameProfiles(ctx, "player");
        if (profiles.size() != 1) {
            throw EntityArgument.ERROR_NOT_SINGLE_PLAYER.create();
        }
        return profiles.iterator().next();
    }

    // ---------------------------------------------------------------- situations (0.8.0)

    private static int situationList(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        long now = server.overworld().getGameTime();
        List<SituationInstance> open = SituationManager.openInstances(server);
        ctx.getSource().sendSuccess(() -> Component.literal(
                SituationRegistry.size() + " situation definition(s) loaded; " + open.size() + " open:"), false);
        for (SituationInstance instance : open) {
            String scope = SituationRegistry.get(instance.defId()).map(def -> def.scope().lower()).orElse("?");
            long remaining = instance.remainingTicks(now);
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + instance.defId() + " [" + scope
                    + "] village=" + instance.villageId() + " closes in " + remaining + "t"
                    + " participants=" + instance.participants().size()), false);
        }
        return open.size();
    }

    private static int situationInfo(CommandContext<CommandSourceStack> ctx) {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        MinecraftServer server = ctx.getSource().getServer();
        long now = server.overworld().getGameTime();
        List<SituationInstance> matching = SituationManager.openInstances(server).stream()
                .filter(instance -> instance.defId().equals(id)).toList();
        if (matching.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No open situation '" + id + "'. Use /mcaquests situation list."));
            return 0;
        }
        for (SituationInstance instance : matching) {
            long remaining = instance.remainingTicks(now);
            ctx.getSource().sendSuccess(() -> Component.literal(id + "  village=" + instance.villageId()
                    + "  status=" + instance.status().lower() + "  closes in " + remaining + "t"
                    + "  participants=" + instance.participants().size()
                    + instance.villagerUuid().map(uuid -> "  villager=" + uuid).orElse("")), false);
        }
        return matching.size();
    }

    private static int situationValidate(CommandContext<CommandSourceStack> ctx) {
        var errors = SituationRegistry.lastErrors();
        var warnings = new java.util.ArrayList<>(SituationRegistry.lastWarnings());
        for (SituationDefinition def : SituationRegistry.all()) {
            if (def.offer().objectives().isEmpty()) {
                warnings.add("Situation '" + def.id() + "' has an offer with no objectives (acceptable but never completable).");
            }
        }
        if (errors.isEmpty() && warnings.isEmpty()) {
            ctx.getSource().sendSuccess(
                    () -> Component.literal("All " + SituationRegistry.size() + " loaded situation(s) are valid."), false);
            return 1;
        }
        if (!errors.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal(errors.size() + " situation error(s) from the last load:"));
            errors.forEach(e -> ctx.getSource().sendFailure(Component.literal(" - " + e)));
        }
        if (!warnings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(warnings.size() + " warning(s):"), false);
            warnings.forEach(w -> ctx.getSource().sendSuccess(() -> Component.literal(" - " + w), false));
        }
        return errors.isEmpty() ? 1 : 0;
    }

    private static int situationDebug(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }
        MinecraftServer server = ctx.getSource().getServer();
        java.util.OptionalInt villageId = McaCompat.getHomeVillageId(target);
        if (villageId.isEmpty()) {
            ctx.getSource().sendSuccess(
                    () -> Component.literal("That villager has no home village, so it can't surface situations."), false);
            return 0;
        }
        int vid = villageId.getAsInt();
        List<SituationInstance> open = SituationManager.openInstances(server).stream()
                .filter(instance -> instance.villageId() == vid).toList();
        ctx.getSource().sendSuccess(
                () -> Component.literal("Village #" + vid + ": " + open.size() + " open situation(s)."), false);
        for (SituationInstance instance : open) {
            String scope = SituationRegistry.get(instance.defId()).map(def -> def.scope().lower()).orElse("?");
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + instance.defId() + " [" + scope + "]"), false);
        }
        return open.size();
    }

    /**
     * Reports what the {@code low_food} detector sees for the village nearest the caller (2.0.5): the
     * reading with its provenance, the persisted food watch, and any open situations there.
     */
    private static int situationFood(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = ctx.getSource().getServer();
        net.minecraft.server.level.ServerLevel level = player.serverLevel();
        java.util.OptionalInt villageId = McaCompat.findNearestVillageId(level, player.blockPosition(), 128);
        if (villageId.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No MCA village within 128 blocks."));
            return 0;
        }
        int vid = villageId.getAsInt();
        var reading = McaCompat.readVillageFood(level, vid);
        String key = dev.otectus.mcaquests.quest.situation.state.TownsteadSignalKeys.village(level, vid);
        var watch = dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData.get(server).foodWatch(key);
        String center = McaCompat.villageCenter(level, vid).map(net.minecraft.core.BlockPos::toShortString).orElse("?");
        ctx.getSource().sendSuccess(() -> Component.literal("Village #" + vid + " in " + level.dimension().location()
                + " (center " + center + ")"), false);
        ctx.getSource().sendSuccess(() -> Component.literal(" reading: " + reading.describe()), false);
        ctx.getSource().sendSuccess(() -> Component.literal(" watch: " + (watch == null ? "none (next complete scan seeds it)"
                : "stable=" + watch.stableFood() + " pending=" + watch.pendingFood() + "x" + watch.pendingScans()
                + " storage=" + Long.toHexString(watch.fingerprint()) + " at=" + watch.lastCompleteTick()
                + (watch.fingerprint() == reading.fingerprint() ? "" : " (different storage: reseeds)"))), false);
        List<SituationInstance> open = SituationManager.openInstances(server).stream()
                .filter(instance -> instance.villageId() == vid
                        && instance.dimension().equals(level.dimension().location()))
                .toList();
        for (SituationInstance instance : open) {
            ctx.getSource().sendSuccess(() -> Component.literal(" open: " + instance.defId() + " " + instance.instanceId()
                    + " evidence=" + (instance.evidence().isEmpty() ? "pre-2.0.5" : instance.evidence())), false);
        }
        return reading.complete() ? 1 : 0;
    }

    private static int situationTrace(CommandContext<CommandSourceStack> ctx, @javax.annotation.Nullable Boolean enabled) {
        dev.otectus.mcaquests.quest.situation.SituationTrace.setRuntime(enabled);
        boolean now = dev.otectus.mcaquests.quest.situation.SituationTrace.enabled();
        ctx.getSource().sendSuccess(() -> Component.literal("Situation trace is " + (now ? "on" : "off")
                + (enabled == null ? " (following debug.situationTrace)" : " until restart") + "."), true);
        return now ? 1 : 0;
    }

    private static int listQuests(CommandContext<CommandSourceStack> ctx) {
        var quests = QuestRegistry.all();
        if (quests.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("No quests loaded."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Loaded " + quests.size() + " quest(s):"), false);
        quests.forEach(q -> ctx.getSource().sendSuccess(() -> Component.literal(" - " + q.id()), false));
        return quests.size();
    }

    private static int validateQuests(CommandContext<CommandSourceStack> ctx) {
        reportUnavailableContent(ctx);
        var validation = dev.otectus.mcaquests.data.NarrativeValidationResult.lastResult();
        int pausedCopies = dev.otectus.mcaquests.data.NarrativeValidationResult
                .countPausedLiveCopies(ctx.getSource().getServer());
        for (String line : validation.formatSummaryLines(pausedCopies)) {
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        var errors = new java.util.ArrayList<>(QuestRegistry.lastErrors());
        for (String errLine : validation.errorMessages()) {
            if (!errors.contains(errLine)) {
                errors.add(errLine);
            }
        }
        var warnings = new java.util.ArrayList<>(QuestRegistry.lastWarnings());
        for (String warnLine : validation.warningMessages()) {
            if (!warnings.contains(warnLine)) {
                warnings.add(warnLine);
            }
        }
        // Progression cross-refs are computed here (after all datapacks loaded) since runtime fails safe.
        warnings.addAll(dev.otectus.mcaquests.data.ProgressionValidator.collectWarnings(QuestRegistry.all()));
        // Achievability against the *running* Townstead: the only place a quest that parses perfectly
        // and can still never be finished shows up (spec 5.11).
        warnings.addAll(dev.otectus.mcaquests.data.TownsteadContentValidator.collectWarnings(
                QuestRegistry.all(),
                dev.otectus.mcaquests.project.data.ProjectRegistry.all(),
                dev.otectus.mcaquests.quest.situation.SituationRegistry.all()));
        // Biome / dimension / structure ids resolve against the running world's dynamic registries, which
        // do not exist at parse time — so this is the earliest moment a typo'd id can be seen at all.
        warnings.addAll(dev.otectus.mcaquests.data.RegistryIdValidator.collectWarnings(
                ctx.getSource().getServer().registryAccess(), QuestRegistry.all()));
        // Also here rather than at reload: a translation key can only be checked against a loaded
        // language, which a dedicated server does not have.
        warnings.addAll(dev.otectus.mcaquests.data.TranslationKeyValidator.collectWarnings(
                QuestRegistry.all(),
                dev.otectus.mcaquests.quest.situation.SituationRegistry.all()));
        var notes = dev.otectus.mcaquests.data.TownsteadContentValidator.collectDesignNotes(QuestRegistry.all());
        if (errors.isEmpty() && warnings.isEmpty() && notes.isEmpty()) {
            ctx.getSource().sendSuccess(
                    () -> Component.literal("All " + QuestRegistry.size() + " loaded quest(s) are valid."), false);
            return 1;
        }
        if (!errors.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal(errors.size() + " quest error(s) from the last load:"));
            errors.forEach(e -> ctx.getSource().sendFailure(Component.literal(" - " + e)));
        }
        if (!warnings.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(warnings.size() + " warning(s):"), false);
            warnings.forEach(w -> ctx.getSource().sendSuccess(() -> Component.literal(" - " + w), false));
        }
        if (!notes.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(notes.size() + " design note(s):"), false);
            notes.forEach(n -> ctx.getSource().sendSuccess(() -> Component.literal(" - " + n), false));
        }
        return errors.isEmpty() ? 1 : 0;
    }

    /**
     * What the last reload deliberately did not load because an optional mod it needs is missing (1.7.0).
     * Informational: this is the supported state of an installation without that mod, not an error.
     */
    private static void reportUnavailableContent(CommandContext<CommandSourceStack> ctx) {
        for (dev.otectus.mcaquests.data.UnavailableContent.Kind kind : dev.otectus.mcaquests.data.UnavailableContent.Kind.values()) {
            var excluded = dev.otectus.mcaquests.data.UnavailableContent.all(kind);
            if (excluded.isEmpty()) {
                continue;
            }
            java.util.Map<String, Integer> byMod = new java.util.TreeMap<>();
            excluded.values().forEach(entry -> byMod.merge(entry.why().describe(), 1, Integer::sum));
            ctx.getSource().sendSuccess(() -> Component.literal(excluded.size() + " "
                    + kind.name().toLowerCase(java.util.Locale.ROOT) + " definition(s) not loaded (optional mod missing): "
                    + byMod), false);
        }
    }

    private static int reloadQuests(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        var server = src.getServer();
        src.sendSuccess(() -> Component.literal("Reloading datapacks (quests)..."), true);
        server.reloadResources(server.getPackRepository().getSelectedIds())
                .thenRunAsync(() -> {
                    var validation = dev.otectus.mcaquests.data.NarrativeValidationResult.lastResult();
                    int pausedCopies = dev.otectus.mcaquests.data.NarrativeValidationResult
                            .countPausedLiveCopies(server);
                    for (String line : validation.formatSummaryLines(pausedCopies)) {
                        src.sendSuccess(() -> Component.literal(line), true);
                    }
                    src.sendSuccess(() -> Component.literal(
                            "Quests reloaded: " + QuestRegistry.size() + " loaded, "
                                    + validation.errors().size() + " error(s), "
                                    + pausedCopies + " paused active copy(ies)."), true);
                    // Every loader has swapped by the time this callback runs, so this is the one point
                    // after a reload where the achievability pass can see all three registries at once.
                    dev.otectus.mcaquests.data.TownsteadAchievabilityReport.run();
                    // §12.6: re-evaluate FTB progress for online players now that the registry swap is
                    // done (new/changed quest ids may change what mcaquests-side FTB tasks match). Routed
                    // strictly through the FtbqBridge interface — never compat.ftbq — so this is a free
                    // no-op via NoopFtbqBridge when FTB Quests is absent or disabled.
                    for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                        FtbqBridge.Holder.get().recheckAll(player);
                        // Task M5.1: re-sync FTB editor known-ids too — a reload may add/remove quest,
                        // chain, ladder, tier, title, project, or situation ids the editor dropdowns offer.
                        FtbqEditorIdsSync.maybeSend(player);
                    }
                }, server)
                .exceptionally(error -> {
                    McaQuests.LOGGER.error("[MCA: Quests] Datapack reload failed", error);
                    server.execute(() -> src.sendFailure(Component.literal("Quest datapack reload failed; see the server log for details.")));
                    return null;
                });
        return 1;
    }

    private static final String[] BUNDLED_SCHEMAS = {
            "circumstance_type.schema.json",
            "profession_category.schema.json",
            "story_archetype.schema.json",
            "narrative_dialogue.schema.json",
            "quest_graph.schema.json",
            "quest.schema.json",
            "situation.schema.json"
    };

    private static int exportSchema(CommandContext<CommandSourceStack> ctx) {
        Path dir = FMLPaths.CONFIGDIR.get().resolve(McaQuests.MOD_ID);
        Path file = dir.resolve("example_quest.json");
        Path schemaDir = dir.resolve("schemas");
        int copied = 0;
        try {
            Files.createDirectories(dir);
            Files.writeString(file, EXAMPLE_QUEST);
            Files.createDirectories(schemaDir);
            for (String schemaName : BUNDLED_SCHEMAS) {
                try (java.io.InputStream in = McaQuestsCommand.class.getResourceAsStream("/schemas/" + schemaName)) {
                    if (in != null) {
                        Files.write(schemaDir.resolve(schemaName), in.readAllBytes());
                        copied++;
                    }
                }
            }
        } catch (IOException e) {
            ctx.getSource().sendFailure(Component.literal("Failed to write schemas: " + e.getMessage()));
            return 0;
        }
        int finalCopied = copied;
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Wrote example quest to " + file + " and " + finalCopied + " draft-2020-12 schema(s) to "
                        + schemaDir + " (see DATAPACK.md)."), false);
        return 1;
    }

    /** A representative, valid quest covering the common fields — emitted by {@code /mcaquests export-schema}. */
    private static final String EXAMPLE_QUEST = """
            {
              "format_version": 1,
              "id": "mcaquests:example_quest",
              "enabled": true,
              "weight": 10,
              "category": "delivery",
              "title": { "text": "An Example Quest" },
              "repeat": { "type": "cooldown", "cooldown_ticks": 24000 },
              "giver": {
                "professions": ["minecraft:farmer", "minecraft:fisherman"],
                "adult_only": true,
                "min_hearts": 0
              },
              "dialogue": {
                "offer": { "text": "Could you bring me 10 wheat?" },
                "accept": { "text": "Thank you kindly!" },
                "decline": { "text": "Maybe another time." },
                "in_progress": { "text": "Any luck with that wheat?" },
                "ready": { "text": "You have it all? Wonderful!" },
                "complete": { "text": "Bless you, friend." }
              },
              "objectives": [
                { "type": "mcaquests:item_delivery", "item": "minecraft:wheat", "count": 10, "consume": true }
              ],
              "rewards": [
                { "type": "mcaquests:item", "item": "minecraft:emerald", "count": 2 },
                { "type": "mcaquests:xp", "amount": 20 },
                { "type": "mcaquests:hearts", "amount": 20 }
              ],
              "turn_in": { "mode": "original_giver" },
              "conditions": {
                "all_of": [
                  { "type": "mcaquests:time", "period": "DAY" },
                  { "type": "mcaquests:hearts", "min": 0 }
                ]
              },
              "priority": 1,
              "weight_bonus": [
                { "when": { "type": "mcaquests:hearts", "min": 50 }, "amount": 10 }
              ],
              "chain": {
                "chain": "mcaquests:example_arc",
                "stage": 2,
                "stage_total": 4,
                "relationship_arc": { "text": "An Example Arc" },
                "chapter": { "text": "Chapter Two" },
                "prerequisites": ["mcaquests:example_arc_stage1"],
                "unlocks": ["mcaquests:example_arc_stage3"]
              }
            }
            """;

    /**
     * Reports which MCA package layout the runtime binding matched, and anything in its manifest that
     * did not resolve. This is the single most useful thing to ask a bug reporter for: MCA has
     * repackaged mid-version-line before, and the difference between "bound to forge.net.mca.",
     * "bound to net.conczin.mca." and "no root matched" explains most MCA-shaped reports outright.
     */
    /** Lists the quest rewards a player is owed because they threw during a turn-in (1.7.0). */
    private static int rewardsHeld(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        java.util.List<dev.otectus.mcaquests.state.HeldQuestReward> held = QuestCapabilities.get(target)
                .map(dev.otectus.mcaquests.state.PlayerQuestData::heldRewards).orElse(java.util.List.of());
        if (held.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(target.getScoreboardName()
                    + " is owed no held quest rewards."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(target.getScoreboardName() + " is owed "
                + held.size() + " held quest reward(s):"), false);
        for (int i = 0; i < held.size(); i++) {
            dev.otectus.mcaquests.state.HeldQuestReward entry = held.get(i);
            int number = i + 1;
            ctx.getSource().sendSuccess(() -> Component.literal("  #" + number + " " + entry.questId()
                    + " reward #" + (entry.rewardIndex() + 1) + " (" + entry.rewardType() + "), failed at "
                    + entry.gameTime() + ": " + entry.error()), false);
        }
        return held.size();
    }

    /** Pays one held reward again, if its definition is unchanged since it failed (1.7.0, LOW-06). */
    private static int rewardsRetry(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        int index = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "n") - 1;
        QuestManager.RetryResult result = QuestManager.retryHeldRewardDetailed(target, index);
        if (result.paid()) {
            ctx.getSource().sendSuccess(result::message, true);
            return 1;
        }
        ctx.getSource().sendFailure(result.message());
        return 0;
    }

    /** Drops one held reward without paying it (1.7.0, LOW-06). */
    private static int rewardsDismiss(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        int index = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "n") - 1;
        java.util.Optional<dev.otectus.mcaquests.state.HeldQuestReward> removed = QuestCapabilities.get(target)
                .flatMap(data -> data.removeHeldReward(index));
        if (removed.isPresent()) {
            var entry = removed.get();
            ctx.getSource().sendSuccess(() -> Component.translatable("mcaquests.ui.recovery.dismissed",
                    index + 1, entry.questId().toString()), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("mcaquests.ui.recovery.retry_refused",
                index + 1, "not_found"));
        return 0;
    }

    /**
     * Frees escortees a quest left frozen (1.7.0). Every selected MCA villager gets its AI and
     * vulnerability back — the values a hold recorded, or moving and vulnerable when none was recorded —
     * stops being led, and loses its lease. The recovery for a villager held by a quest from before 1.7.0,
     * when holds were not saved and a restart could orphan one.
     */
    private static int escortRelease(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        int released = 0;
        for (Entity entity : EntityArgument.getEntities(ctx, "targets")) {
            if (!McaCompat.isMcaVillager(entity)) {
                continue;
            }
            McaCompat.releaseVillagerHold(entity);
            McaCompat.stopVillagerLeading(entity);
            released++;
        }
        int count = released;
        ctx.getSource().sendSuccess(() -> Component.literal("Released " + count
                + " villager(s) from escort holds: AI and vulnerability restored, leading stopped."), true);
        return count;
    }

    private static int debugMca(CommandContext<CommandSourceStack> ctx) {
        String report = "MCA binding: " + McaBinding.describe();
        ctx.getSource().sendSuccess(() -> Component.literal(report), false);
        // 1.7.0: how conversations reach talk objectives on this installation.
        String conversations = "Conversation signal: " + (ConversationCredit.dialogueHookActive()
                ? "MCA dialogue hook" + (dev.otectus.mcaquests.compat.mca.McaDialogueHookProbe.wasObserved()
                        ? " (seen working)" : " (applied, not yet seen)")
                : "interaction-event fallback (empty hand, not sneaking)")
                + " | hook: " + dev.otectus.mcaquests.compat.mca.McaDialogueHookProbe.describe();
        ctx.getSource().sendSuccess(() -> Component.literal(conversations), false);
        for (dev.otectus.mcaquests.compat.CompatRegistry.HookHealth hook
                : dev.otectus.mcaquests.compat.CompatRegistry.get().hookHealth()) {
            if ("mca".equals(hook.providerId())) {
                ctx.getSource().sendSuccess(() -> Component.literal("Hook health: " + hook.formatLine()), false);
            }
        }
        return 1;
    }

    private static int debugHooks(CommandContext<CommandSourceStack> ctx) {
        var hooks = dev.otectus.mcaquests.compat.CompatRegistry.get().hookHealth();
        ctx.getSource().sendSuccess(() -> Component.literal("Optional hook health (" + hooks.size() + "):"), false);
        for (dev.otectus.mcaquests.compat.CompatRegistry.HookHealth hook : hooks) {
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + hook.formatLine()), false);
        }
        return hooks.size();
    }

    private static int debugPerf(CommandContext<CommandSourceStack> ctx) {
        String report = dev.otectus.mcaquests.debug.PerfTelemetry.formatReport(
                dev.otectus.mcaquests.quest.guidance.GuidanceService.pendingUpdates(),
                dev.otectus.mcaquests.narrative.WorldAffairsSync.pendingDirtyCount());
        for (String line : report.split("\n")) {
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int debugPerfReset(CommandContext<CommandSourceStack> ctx) {
        dev.otectus.mcaquests.debug.PerfTelemetry.reset();
        ctx.getSource().sendSuccess(() -> Component.literal("Reset MCA: Quests performance telemetry counters."), false);
        return 1;
    }

    /**
     * Why an item hand-in is, or is not, payable right now.
     *
     * <p>A delivery has more ways to be stuck than a player can see: the goods may already be
     * committed, the authorised recipient may be somebody other than whoever is standing here, the
     * objective may be paused by an absent companion mod, or MCA's own Gift route may be missing on
     * this installation while the menu's Deliver button still works. All of those look identical from
     * the outside — "it will not take my items" — and this is the one place that tells them apart.
     *
     * <p>Read-only. It asks {@link DeliveryService} the same questions the quest menu asks when it
     * draws a card, so a line here and a greyed-out button there can never disagree; nothing is
     * transferred, credited or refused by running it. The one thing it writes is the lazy copy id the
     * menu would mint anyway the first time it drew this quest's delivery.
     *
     * <p>Item names and counts only. No stack NBT and no player data, because a diagnostic that has to
     * be redacted before it can be pasted into a bug report does not get pasted into bug reports.
     */
    private static int debugDelivery(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            ctx.getSource().sendFailure(Component.translatable("mcaquests.command.debug.delivery.no_data"));
            return 0;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            ctx.getSource().sendFailure(Component.translatable("mcaquests.command.debug.delivery.no_level"));
            return 0;
        }
        // The villager the player is standing at, which is what "deliverable here" is a question about.
        // Without one every line still reports its recipient, its counts and its ledger — the answer is
        // simply that nothing can be handed over from where they are.
        Entity nearby = nearestMcaVillager(player, 10.0D);
        LivingEntity here = nearby instanceof LivingEntity living ? living : null;

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("mcaquests.command.debug.delivery.header")
                .withStyle(ChatFormatting.GOLD));
        lines.add(here == null
                ? Component.translatable("mcaquests.command.debug.delivery.here.none")
                        .withStyle(ChatFormatting.GRAY)
                : Component.translatable("mcaquests.command.debug.delivery.here",
                        McaCompat.getVillagerDisplayName(here), here.getUUID().toString()));

        int obligations = 0;
        for (ActiveQuest active : data.active()) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue; // definition gone on a reload; the quest itself is reported elsewhere
            }
            QuestDefinition def = active.resolve(base);
            List<QuestObjective> objectives = def.objectives();
            // A copy with a delivery gets its id here, as the menu would mint it the first time it drew
            // the delivery; one with only possession, crafting or fishing objectives is left as it is.
            String copyId = objectives.stream().anyMatch(o -> DeliveryService.Obligation.of(o, 0).isPresent())
                    ? active.instance().toString()
                    : active.instanceIfPresent().map(java.util.UUID::toString).orElse("-");
            boolean named = false;
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective objective = objectives.get(i);
                DeliveryService.Obligation obligation = DeliveryService.Obligation.of(objective, i).orElse(null);
                Component kept = keptGoodsKind(objective);
                if (obligation == null && kept == null) {
                    continue;
                }
                if (!named) {
                    // 1.8.0: which copy, which pack its definition came from, and whether it reads as it was
                    // accepted -- so "it kept my items" can be told apart from a paused or upgraded copy.
                    lines.add(Component.translatable("mcaquests.command.debug.delivery.quest",
                            active.questId().toString(), copyId).withStyle(ChatFormatting.AQUA));
                    lines.add(Component.translatable("mcaquests.command.debug.delivery.copy",
                            dev.otectus.mcaquests.data.QuestRegistry.sourceOf(active.questId()).orElse("?"),
                            copyState(active, def)));
                    named = true;
                }
                obligations++;
                if (obligation == null) {
                    // Possession, crafting or fishing: no hand-in obligation, so the goods stay with the player.
                    lines.add(Component.translatable("mcaquests.command.debug.delivery.kept", i,
                            objective.describe(), kept, objective.current(player, active.progress(i)),
                            objective.required()));
                    continue;
                }
                DeliveryView view = DeliveryService.view(player, level, active, def, obligation, here);
                lines.add(Component.translatable("mcaquests.command.debug.delivery.objective",
                        view.objectiveIndex(), view.itemName(), view.delivered(), view.required(),
                        view.remaining(), view.available()));
                lines.add(Component.translatable("mcaquests.command.debug.delivery.policy",
                        Component.translatable(obligation.proofOnly() ? "mcaquests.command.debug.delivery.policy.proof"
                                : obligation.transfers() ? "mcaquests.command.debug.delivery.policy.transfer"
                                : "mcaquests.command.debug.delivery.policy.consume"),
                        obligation.itemName(), obligation.required(), yesNo(consumes(objective)),
                        obligation.destination() == null ? "none" : obligation.destination().kind().id(),
                        obligation.proofOnly() ? "-" : String.valueOf(
                                dev.otectus.mcaquests.quest.delivery.DeliveryLedger.units(objective, active.progress(i))),
                        obligation.proofOnly() ? "-" : String.valueOf(
                                dev.otectus.mcaquests.quest.delivery.DeliveryLedger.outstanding(objective, active.progress(i))),
                        view.available()));
                if (!obligation.proofOnly()
                        && dev.otectus.mcaquests.quest.delivery.DeliveryLedger.outstanding(objective, active.progress(i)) == 0) {
                    lines.add(Component.translatable("mcaquests.command.debug.delivery.paid")
                            .withStyle(ChatFormatting.GREEN));
                }
                lines.add(Component.translatable("mcaquests.command.debug.delivery.recipient",
                        view.recipientName(),
                        view.recipientUuid() == null
                                ? Component.translatable("mcaquests.command.debug.delivery.recipient.unresolved")
                                : Component.literal(view.recipientUuid().toString())));
                lines.add(Component.translatable("mcaquests.command.debug.delivery.routes",
                        yesNo(view.deliverableHere()), yesNo(view.giftCapable()), yesNo(view.proofOnly())));
                lines.add(view.reasonIfAny()
                        .map(reason -> Component.translatable("mcaquests.command.debug.delivery.reason",
                                reason.name().toLowerCase(Locale.ROOT), reason.message())
                                .withStyle(ChatFormatting.YELLOW))
                        .orElseGet(() -> Component.translatable("mcaquests.command.debug.delivery.reason.none")
                                .withStyle(ChatFormatting.GREEN)));
            }
        }
        if (obligations == 0) {
            lines.add(Component.translatable("mcaquests.command.debug.delivery.none")
                    .withStyle(ChatFormatting.GRAY));
        }

        // The bridge summary, which is the half of the answer that has nothing to do with this player:
        // whether Gift can pay a delivery at all on this installation, what became of the hook, and
        // which MCA package layout the binding matched.
        lines.add(DeliveryService.giftBridgeRefusal()
                .map(refusal -> Component.translatable("mcaquests.command.debug.delivery.bridge",
                        Component.translatable("mcaquests.command.debug.delivery.bridge.refused",
                                refusal.name().toLowerCase(Locale.ROOT)))
                        .withStyle(ChatFormatting.YELLOW))
                .orElseGet(() -> Component.translatable("mcaquests.command.debug.delivery.bridge",
                        DeliveryService.giftBridgeAvailable()
                                ? Component.translatable("mcaquests.command.debug.delivery.bridge.available")
                                : Component.translatable("mcaquests.command.debug.delivery.bridge.off"))));
        lines.add(Component.translatable("mcaquests.command.debug.delivery.hook",
                McaGiftHookProbe.describe()));
        lines.add(Component.translatable("mcaquests.command.debug.delivery.binding", McaBinding.describe()));

        lines.forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    /**
     * What an item-related objective that is not a delivery does with the goods, or {@code null} for an
     * objective that has nothing to do with items (1.8.0). These three take nothing at completion, which
     * is exactly why a quest built on them is "an item quest that kept my items".
     */
    @javax.annotation.Nullable
    private static Component keptGoodsKind(QuestObjective objective) {
        String kind = objective instanceof dev.otectus.mcaquests.quest.objective.ObtainItemObjective ? "possession"
                : objective instanceof dev.otectus.mcaquests.quest.objective.CraftItemObjective ? "craft"
                : objective instanceof dev.otectus.mcaquests.quest.objective.FishItemObjective ? "fish"
                : null;
        return kind == null ? null : Component.translatable("mcaquests.command.debug.delivery.kept." + kind);
    }

    /** Whether a delivery objective's authored {@code consume} is on; a destination takes the goods either way. */
    private static boolean consumes(QuestObjective objective) {
        if (objective instanceof dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective delivery) {
            return delivery.consume();
        }
        return objective instanceof dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective deliver
                && deliver.consume();
    }

    /** The one-word state of a held copy for the delivery diagnostic, most serious first (1.8.0). */
    private static Component copyState(ActiveQuest active, QuestDefinition def) {
        if (active.transactionFault().isPresent()) {
            return Component.translatable("mcaquests.command.debug.delivery.state.held", active.transactionFault().get())
                    .withStyle(ChatFormatting.RED);
        }
        if (active.rewardClaimed()) {
            return Component.translatable("mcaquests.command.debug.delivery.state.claimed").withStyle(ChatFormatting.RED);
        }
        if (dev.otectus.mcaquests.quest.QuestDrift.drifted(active, def)) {
            return Component.translatable("mcaquests.command.debug.delivery.state.paused").withStyle(ChatFormatting.YELLOW);
        }
        if (!active.contentMigrations().isEmpty()) {
            return Component.translatable("mcaquests.command.debug.delivery.state.migrated",
                    String.join(", ", active.contentMigrations()));
        }
        return Component.translatable("mcaquests.command.debug.delivery.state.active");
    }

    /** Debug lines are read, not parsed, so the two booleans get words rather than {@code true}. */
    private static Component yesNo(boolean value) {
        return Component.translatable(value
                ? "mcaquests.command.debug.delivery.yes"
                : "mcaquests.command.debug.delivery.no");
    }

    /**
     * Prints the offer set the villager in front of you is currently holding for you.
     *
     * <p>The observability that would have made the decline bug a five-minute diagnosis instead of a
     * report about "the story changing": it shows what was drawn, when, how long until it rerolls, and
     * what you have already turned down.
     */
    /**
     * Why the quest marker is, or is not, pointing anywhere.
     *
     * <p>A marker that does not appear has several possible causes and none of them are distinguishable
     * from inside the game: nothing is being followed, the objective genuinely has no place attached
     * (a delivery with no authored {@code source}), a world search found nothing in range, the target
     * is in another dimension, or a config is off. The first build of this feature shipped looking
     * broken when it was in fact merely silent, and there was no way to tell the two apart — which is
     * the whole reason this exists.
     *
     * <p>Read-only, except that asking a structure or biome objective where it points will run its one
     * cached world search if it has not run yet. That is the same work the marker itself would do.
     */
    private static int debugGuidance(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            ctx.getSource().sendFailure(Component.literal("No quest data for this player."));
            return 0;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            ctx.getSource().sendFailure(Component.literal("Not on a server level."));
            return 0;
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("Quest guidance").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("  highlightQuestTargets: "
                + McaQuestsConfig.COMMON.highlightQuestTargets.get()
                + ", autoTrackNewQuests: " + McaQuestsConfig.COMMON.autoTrackNewQuests.get()
                + " (showQuestMarker is a CLIENT setting and is not visible here)"));

        GuidanceSnapshot snapshot = GuidanceService.snapshot(player, level, data);
        if (data.active().isEmpty() && snapshot.tasks().isEmpty()) {
            lines.add(Component.literal("  No active quests or projects, so nothing to point at.")
                    .withStyle(ChatFormatting.GRAY));
            lines.forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
            return 1;
        }
        // 1.9.0: the mode, then every task's next action with the three statuses kept apart --
        // execution (can it be worked on), location (what is known about where) and the objective it
        // is about -- so "paused", "searching", "can be done anywhere" and "the feature is off" can be
        // told apart from the console.
        dev.otectus.mcaquests.state.GuidanceSelection selection = data.selection();
        lines.add(Component.literal("  Mode: " + selection.mode() + (selection.focusesQuest()
                ? " on " + selection.questId() + (selection.objectiveKey().isEmpty() ? "" : " / " + selection.objectiveKey())
                : selection.focusesProject() ? " on project " + selection.projectKey() : "")
                + ", auto-advance: " + data.autoAdvance()));
        for (dev.otectus.mcaquests.quest.guidance.TaskGuide task : snapshot.tasks()) {
            boolean primary = snapshot.primaryTask().filter(p -> p.instanceKey().equals(task.instanceKey())).isPresent();
            lines.add(Component.literal("  " + (primary ? "* " : "  ") + task.kind().name().toLowerCase(java.util.Locale.ROOT)
                            + " " + task.id() + " [" + task.objectiveKey() + "] " + task.verb() + " / "
                            + task.execution() + " / " + task.location() + " -> " + task.action().getString()
                            + task.target().map(t -> " @ " + describeGuidance(task.spatial().orElseThrow(), level)).orElse(""))
                    .withStyle(primary ? ChatFormatting.AQUA : task.target().isPresent() ? ChatFormatting.GREEN
                            : ChatFormatting.GRAY));
            task.detail().ifPresent(detail -> lines.add(Component.literal("      " + detail.getString())
                    .withStyle(ChatFormatting.DARK_GRAY)));
        }
        if (snapshot.primaryTask().isEmpty()) {
            lines.add(Component.literal(selection.mode() == dev.otectus.mcaquests.quest.guidance.GuidanceMode.OFF
                    ? "  Marker: none -- guidance is off for this player."
                    : "  Marker: none -- no task is followed or recommended.").withStyle(ChatFormatting.YELLOW));
        }
        snapshot.notices().forEach(notice -> lines.add(Component.literal("  Notice: " + notice.getString())
                .withStyle(ChatFormatting.GOLD)));
        lines.add(Component.literal("  Known places: " + data.knownPlaces().peopleCount() + " people, "
                + data.knownPlaces().portals().size() + " portals."));
        lines.forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    private static String describeGuidance(ActiveGuidance guidance, ServerLevel level) {
        var target = guidance.target();
        String where = target.pos().getX() + " " + target.pos().getY() + " " + target.pos().getZ();
        String dimension = target.dimension().equals(level.dimension())
                ? "" : " in " + target.dimension().location();
        return target.kind() + " \"" + target.label().getString() + "\" at " + where + dimension
                + (target.approximate() ? " (approximate)" : "")
                + (target.entityId().isPresent() ? " [entity " + target.entityId().getAsInt() + "]" : "");
    }

    /**
     * Points the operator at the client command that can actually answer this.
     *
     * <p>Waypoints are drawn by one player's own minimap, so this diagnostic never belonged on the
     * server dispatcher: a dedicated server has nothing to read, and in single-player it reached
     * client map APIs from the server command thread, which neither integration is documented as
     * tolerating.
     */
    private static int debugWaypoints(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(
                () -> Component.translatable("mcaquests.command.debug.waypoints.redirect"), false);
        return 1;
    }

    private static int debugOffers(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            ctx.getSource().sendFailure(Component.literal("No quest data for this player."));
            return 0;
        }
        long now = player.level().getGameTime();
        int refreshTicks = McaQuestsConfig.COMMON.offerRefreshTicks.get();
        // Asking for the offers is what draws or revalidates them, so this reports the real menu rather
        // than a snapshot that could differ from what the player would see.
        List<OfferSessionService.Offer> offers = OfferSessionService.currentOffers(player, target, data);
        OfferSession session = data.offers().get(target.getUUID());

        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("Offer session for "
                + McaCompat.getVillagerDisplayName(target).getString() + ":"));
        lines.add(Component.literal("  drawn at " + session.refreshedAtGameTime()
                + " (game time now " + now + ")"));
        lines.add(Component.literal("  rerolls in "
                + Math.max(0L, session.refreshedAtGameTime() + refreshTicks - now)
                + " ticks (offerRefreshTicks=" + refreshTicks + ")"));
        lines.add(Component.literal("  pack generation " + session.packGeneration()
                + ", seed " + session.seed()));
        if (offers.isEmpty()) {
            lines.add(Component.literal("  slots: (none)"));
        } else {
            for (int i = 0; i < offers.size(); i++) {
                OfferSessionService.Offer offer = offers.get(i);
                lines.add(Component.literal("  slot " + i + ": " + offer.slot().questId()
                        + (offer.slot().frozenValues() == null ? "" : " [template values frozen]")
                        + (offer.slot().voicedOffer() == null ? "" : " [dialogue voiced]")));
            }
        }
        if (session.declinedView().isEmpty()) {
            lines.add(Component.literal("  declined: (none)"));
        } else {
            session.declinedView().forEach((quest, until) -> lines.add(Component.literal(
                    "  declined: " + quest + (until == 0L ? " (until this set rerolls)"
                            : until <= now ? " (lapsed)" : " (" + (until - now) + " ticks left)"))));
        }
        lines.forEach(line -> ctx.getSource().sendSuccess(() -> line, false));
        return 1;
    }

    /** Throws away this villager's remembered offers so the next menu open draws a fresh set. */
    private static int debugOffersReroll(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            ctx.getSource().sendFailure(Component.literal("No quest data for this player."));
            return 0;
        }
        OfferSessionService.forceReroll(data, target.getUUID());
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Discarded this villager's offer set; it will be redrawn on the next open."), false);
        return 1;
    }

    private static int debugVillager(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }

        int hearts = McaCompat.getHearts(player, target);
        String profession = McaCompat.getProfessionId(target)
                .map(net.minecraft.resources.ResourceLocation::toString)
                .orElse("<none>");
        String message = "MCA villager debug:"
                + "\n  uuid=" + McaCompat.getVillagerUuid(target)
                + "\n  name=" + McaCompat.getVillagerDisplayName(target).getString()
                + "\n  profession=" + profession
                + "\n  adult=" + McaCompat.isAdult(target)
                + "\n  hearts=" + hearts;
        ctx.getSource().sendSuccess(() -> Component.literal(message), false);
        QuestManager.explainChainAvailability(player, target)
                .forEach(chainLine -> ctx.getSource().sendSuccess(() -> chainLine, false));
        return 1;
    }

    private static int debugEconomy(CommandContext<CommandSourceStack> ctx, String settlementFilter) {
        MinecraftServer server = ctx.getSource().getServer();
        var clock = dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(server);
        var ledger = dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(server);
        var settlements = dev.otectus.mcaquests.narrative.economy.SettlementRegistrySavedData.get(server);
        long open = ledger.allOrders().stream()
                .filter(o -> settlementFilter.isBlank() || o.settlementId().equalsIgnoreCase(settlementFilter))
                .filter(dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.OrderRecord::isOpen)
                .count();
        long closed = ledger.allOrders().stream()
                .filter(o -> settlementFilter.isBlank() || o.settlementId().equalsIgnoreCase(settlementFilter))
                .filter(o -> !o.isOpen())
                .count();
        int receipts = ledger.allOrders().stream()
                .filter(o -> settlementFilter.isBlank() || o.settlementId().equalsIgnoreCase(settlementFilter))
                .mapToInt(o -> ledger.receiptsForOrder(o.orderId()).size())
                .sum();
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[ECONOMY] day=%d periods=%d | settlements=%d | orders open=%d closed=%d (filter='%s') | receipts=%d | dupBlocked=%d",
                clock.currentBusinessDay(),
                clock.processedBusinessPeriods(),
                settlements.allSettlements().size(),
                open,
                closed,
                settlementFilter.isBlank() ? "*" : settlementFilter,
                receipts,
                ledger.blockedDuplicateSettlements())), false);
        return 1;
    }

    private static int debugSimulation(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        var sim = dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine.get(server);
        int dupBlocked = dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(server)
                .blockedDuplicateSettlements();
        var tel = sim.telemetry(dupBlocked);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "[SIMULATION] activeTrips=%d | lod0=%d lod1=%d lod2Settlements=%d | queueDepth=%d | oldestAge=%d | ticketCount=%d | payloadBytes=%d | gossipThrottled=%s",
                sim.allTrips().stream().filter(trip -> trip.isLive()).count(),
                tel.lod0Count(), tel.lod1Count(), tel.lod2SettlementCount(),
                tel.queueDepth(), tel.oldestDueActionAgeTicks(),
                tel.forcedChunkTickets(), tel.savedPayloadBytes(),
                tel.ambientGossipThrottled())), false);
        return 1;
    }

    /** Explains why one specific quest is or is not offered by the nearest MCA villager (chain diagnostics). */
    private static int debugQuest(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "id");
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity target = nearestMcaVillager(player, 10.0D);
        if (target == null) {
            ctx.getSource().sendFailure(Component.literal("No MCA villager within 10 blocks."));
            return 0;
        }
        QuestManager.explainOffer(player, target, id)
                .forEach(explainLine -> ctx.getSource().sendSuccess(() -> explainLine, false));
        return 1;
    }

    static Entity nearestMcaVillager(ServerPlayer player, double radius) {
        AABB box = player.getBoundingBox().inflate(radius);
        List<Entity> candidates = player.level().getEntities(player, box, McaCompat::isMcaVillager);
        return candidates.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
                .orElse(null);
    }
}
