package dev.otectus.mcaquests.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadCounters;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadStatus;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.stream.Collectors;

/**
 * {@code /mcaquests compat townstead …} — the operator-facing view of the Townstead integration
 * (Townstead spec §12).
 *
 * <p>Three things it deliberately does <b>not</b> do. It never mutates anything, so it is safe to run
 * on a live server at permission level 2. It never speaks in reflection terminology to a normal
 * player — "hunger is unavailable" rather than "handle unbound". And it never reaches into
 * {@code compat.townstead}: everything here comes through {@link TownsteadBridge}, so this class
 * loads perfectly well on a server that has never heard of Townstead, which is exactly the server
 * whose owner most needs {@code status} to explain why nothing is happening.
 */
public final class TownsteadCompatCommands {

    private static final String MOD_ID = "townstead";
    private static final double SNAPSHOT_RADIUS = 10.0D;

    private TownsteadCompatCommands() {
    }

    /** The {@code compat townstead} subtree, grafted onto {@code /mcaquests} by the main command. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("compat")
                .then(Commands.literal("townstead")
                        .then(Commands.literal("status")
                                .requires(source -> source.hasPermission(2))
                                .executes(TownsteadCompatCommands::status))
                        .then(Commands.literal("probe")
                                .requires(source -> source.hasPermission(2))
                                .executes(TownsteadCompatCommands::probe))
                        .then(Commands.literal("buildings")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> buildings(ctx, -1))
                                .then(Commands.argument("villageId", IntegerArgumentType.integer(0))
                                        .executes(ctx -> buildings(ctx,
                                                IntegerArgumentType.getInteger(ctx, "villageId")))))
                        .then(Commands.literal("snapshot")
                                .requires(source -> source.hasPermission(2))
                                .executes(TownsteadCompatCommands::snapshot)));
    }

    // ------------------------------------------------------------------------------------- status

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!ModList.get().isLoaded(MOD_ID)) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.not_installed"), false);
            return 0;
        }

        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.detected",
                bridge.detectedVersion(), bridge.variant().orElse("?")), false);
        source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.binding",
                bridge.bindingPath()), false);
        // Measured against what this binding path can offer at all (1.8.2): a 0.7.x install offers the fifteen
        // legacy capabilities, and is not "partial" for lacking 0.8's.
        long offeredBound = bridge.offeredCapabilities().stream().filter(bridge::has).count();
        source.sendSuccess(() -> Component.translatable(statusKey(bridge.status()),
                offeredBound, bridge.offeredCapabilities().size()), false);

        List<String> missing = missingCapabilities(bridge);
        if (!missing.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.missing",
                    String.join(", ", missing)), false);
        }
        List<String> notOffered = new ArrayList<>();
        for (TownsteadCapability capability : TownsteadCapability.values()) {
            if (!bridge.offeredCapabilities().contains(capability)) {
                notOffered.add(capability.name());
            }
        }
        if (!notOffered.isEmpty() && bridge.isAvailable()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.not_offered",
                    String.join(", ", notOffered)), false);
        }
        // The world's own switches (1.8.2), which say what can run here, separately from what bound.
        if (TownsteadFeatureAvailability.settingsKnown()) {
            java.util.Set<String> off = TownsteadFeatureAvailability.settings().disabled();
            source.sendSuccess(() -> off.isEmpty()
                    ? Component.translatable("mcaquests.command.townstead.status.settings_all_on",
                            TownsteadFeatureAvailability.knownSystems().size())
                    : Component.translatable("mcaquests.command.townstead.status.settings_off",
                            String.join(", ", off)), false);
            java.util.List<String> needsOff = TownsteadFeatureAvailability.settings().needSwitch().entrySet().stream()
                    .filter(e -> !e.getValue()).map(java.util.Map.Entry::getKey).toList();
            if (!needsOff.isEmpty()) {
                source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.needs_off",
                        String.join(", ", needsOff)), false);
            }
        } else if (bridge.isAvailable()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.settings_unknown"),
                    false);
        }
        List<String> unresolved = bridge.unresolvedMembers();
        if (!unresolved.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.unresolved",
                    unresolved.size(), String.join(", ", unresolved)), false);
        }

        if (McaQuestsConfig.COMMON.townsteadDebugBindingLogs.get()) {
            // Only on request, and only when asked for. A server that is running fine says nothing;
            // a server that is not can be asked what the integration has actually been doing.
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.counters",
                    TownsteadCounters.describe()), false);
        }
        source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.status.toggles",
                onOff(McaQuestsConfig.COMMON.townsteadContentEnabled.get()),
                onOff(McaQuestsConfig.COMMON.townsteadReactionsEnabled.get()),
                onOff(McaQuestsConfig.COMMON.townsteadNeedRewardsEnabled.get()),
                onOff(McaQuestsConfig.COMMON.townsteadProfessionXpRewardsEnabled.get()),
                onOff(McaQuestsConfig.COMMON.townsteadSkillRewardsEnabled.get())), false);
        return 1;
    }

    private static String statusKey(TownsteadStatus status) {
        return switch (status) {
            case FULL -> "mcaquests.command.townstead.status.full";
            case PARTIAL -> "mcaquests.command.townstead.status.partial";
            case DISABLED -> "mcaquests.command.townstead.status.disabled";
            case ABSENT -> "mcaquests.command.townstead.status.absent";
        };
    }

    // -------------------------------------------------------------------------------------- probe

    /**
     * Checks each capability by <em>contract</em> rather than by asking the binding whether it bound:
     * a capability is only useful if a real read through it produces a value, and the two can differ
     * when Townstead is present but has no state for the subject at hand. Non-mutating throughout.
     */
    private static int probe(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (!bridge.isAvailable()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.probe.unavailable"), false);
            return 0;
        }

        ServerPlayer player = source.getPlayer();
        Entity villager = player == null ? null : McaQuestsCommand.nearestMcaVillager(player, SNAPSHOT_RADIUS);
        ServerLevel level = source.getLevel();
        TownsteadEvaluation evaluation = new TownsteadEvaluation();

        report(source, TownsteadCapability.READ_CALENDAR,
                evaluation.calendar(source.getServer()).isPresent());

        if (villager == null) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.probe.no_villager"), false);
        } else {
            boolean villagerRead = evaluation.villager(villager).isPresent();
            report(source, TownsteadCapability.READ_VILLAGER, villagerRead);
            report(source, TownsteadCapability.READ_NEEDS,
                    villagerRead && evaluation.villager(villager).orElseThrow().needs() != null);
            report(source, TownsteadCapability.READ_SCHEDULE,
                    villagerRead && evaluation.villager(villager).orElseThrow().schedule() != null);
            report(source, TownsteadCapability.READ_PROFESSION,
                    villagerRead && evaluation.villager(villager).orElseThrow().hasProfession());
            report(source, TownsteadCapability.READ_BUILDING,
                    McaCompat.getWorkstationPos(villager)
                            .flatMap(pos -> evaluation.buildingAt(level, pos)).isPresent());

            OptionalInt village = McaCompat.getHomeVillageId(villager);
            report(source, TownsteadCapability.READ_SPIRIT,
                    village.isPresent() && evaluation.spirit(level, village.getAsInt()).isPresent());

            // Townstead 0.8's reads (1.8.2). Every one is a read; nothing here writes to the villager.
            report(source, TownsteadCapability.READ_CAREERS, bridge.career(villager).isPresent());
            report(source, TownsteadCapability.READ_NEED_LEVELS,
                    bridge.needs(villager).map(needs -> !needs.levels().isEmpty()).orElse(false));
            report(source, TownsteadCapability.READ_HANGOUTS, !bridge.hangoutVenueIds().isEmpty());
            if (village.isPresent()) {
                net.minecraft.resources.ResourceLocation dimension = level.dimension().location();
                report(source, TownsteadCapability.READ_WORK,
                        !bridge.worksites(source.getServer(), dimension, village.getAsInt()).isEmpty());
                report(source, TownsteadCapability.READ_STOCK, bridge.stockCount(level, village.getAsInt(),
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("minecraft", "bread"), false).isPresent());
                report(source, TownsteadCapability.READ_POLITICS,
                        bridge.settlementFaction(source.getServer(), dimension, village.getAsInt()).isPresent());
            } else {
                // Village-scoped reads say they were skipped rather than vanish from the report.
                for (TownsteadCapability capability : List.of(TownsteadCapability.READ_WORK,
                        TownsteadCapability.READ_STOCK, TownsteadCapability.READ_POLITICS)) {
                    source.sendSuccess(() -> Component.translatable(TownsteadBridge.Holder.get().has(capability)
                            ? "mcaquests.command.townstead.probe.no_village"
                            : "mcaquests.command.townstead.probe.unbound", capability.name()), false);
                }
            }
        }
        OptionalInt probeVillage = villager != null ? McaCompat.getHomeVillageId(villager)
                : (player == null ? OptionalInt.empty()
                        : McaCompat.findNearestVillageId(level, player.blockPosition(), 96));
        if (probeVillage.isPresent()) {
            TownsteadEvaluation.VillageBuildingReport buildingReport =
                    evaluation.evaluateVillageBuildings(level, probeVillage.getAsInt());
            if (buildingReport.readable()) {
                long complete = buildingReport.buildings().stream()
                        .filter(b -> b.completeness() == TownsteadVillageBuilding.Completeness.COMPLETE).count();
                long verified = buildingReport.buildings().stream()
                        .filter(b -> b.completeness() == TownsteadVillageBuilding.Completeness.VERIFIED_LEGACY_SYNTHETIC)
                        .count();
                long incomplete = buildingReport.buildings().stream()
                        .filter(b -> b.completeness() == TownsteadVillageBuilding.Completeness.INCOMPLETE).count();
                source.sendSuccess(() -> Component.literal("  buildings #" + probeVillage.getAsInt()
                        + ": total=" + buildingReport.buildings().size()
                        + ", complete=" + complete + ", verified_legacy=" + verified
                        + ", incomplete=" + incomplete), false);
            } else {
                source.sendSuccess(() -> Component.literal("  buildings #" + probeVillage.getAsInt()
                        + ": unreadable (" + buildingReport.unreadableReason() + ")"), false);
            }
        }
        report(source, TownsteadCapability.READ_SETTINGS, bridge.settings(source.getServer()).isPresent());
        // These are subscriptions and a write; a probe must not write to the world to prove one.
        reportUnprobed(source, TownsteadCapability.OBSERVE_WORK);
        reportUnprobed(source, TownsteadCapability.OBSERVE_CONVERSATIONS);
        reportUnprobed(source, TownsteadCapability.RECORD_CHRONICLES);
        return 1;
    }

    /** A capability that can only be shown bound, never exercised, by a read-only probe (1.8.2). */
    private static void reportUnprobed(CommandSourceStack source, TownsteadCapability capability) {
        boolean bound = TownsteadBridge.Holder.get().has(capability);
        source.sendSuccess(() -> Component.translatable(bound
                ? "mcaquests.command.townstead.probe.not_exercised"
                : "mcaquests.command.townstead.probe.unbound", capability.name()), false);
    }

    private static void report(CommandSourceStack source, TownsteadCapability capability, boolean live) {
        boolean bound = TownsteadBridge.Holder.get().has(capability);
        String key = !bound
                ? "mcaquests.command.townstead.probe.unbound"
                : live ? "mcaquests.command.townstead.probe.ok" : "mcaquests.command.townstead.probe.no_data";
        source.sendSuccess(() -> Component.translatable(key, capability.name()), false);
    }

    // ---------------------------------------------------------------------------------- buildings

    private static int buildings(CommandContext<CommandSourceStack> ctx, int explicitVillageId) {
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();
        ServerPlayer player = source.getPlayer();
        OptionalInt villageOpt;
        if (explicitVillageId >= 0) {
            villageOpt = OptionalInt.of(explicitVillageId);
        } else if (player != null) {
            villageOpt = McaCompat.findNearestVillageId(level, player.blockPosition(), 96);
        } else {
            source.sendFailure(Component.literal("Specify a villageId when running from console."));
            return 0;
        }
        if (villageOpt.isEmpty()) {
            source.sendFailure(Component.literal("No village found nearby in " + level.dimension().location() + "."));
            return 0;
        }
        int villageId = villageOpt.getAsInt();
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        TownsteadEvaluation.VillageBuildingReport report =
                new TownsteadEvaluation().evaluateVillageBuildings(level, villageId);
        String villageName = McaCompat.villageName(level, villageId).orElse("");
        source.sendSuccess(() -> Component.literal("Townstead buildings for " + level.dimension().location()
                + " #" + villageId + (villageName.isBlank() ? "" : " (" + villageName + ")")
                + " [bridge=" + bridge.bindingPath() + ", version='" + bridge.detectedVersion() + "']:"), false);
        if (!report.readable()) {
            source.sendSuccess(() -> Component.literal("  unreadable: " + report.unreadableReason()), false);
            return 1;
        }
        List<TownsteadVillageBuilding> list = report.buildings();
        if (list.isEmpty()) {
            source.sendSuccess(() -> Component.literal("  (0 registered buildings)"), false);
            return 1;
        }
        int shown = Math.min(16, list.size());
        for (int i = 0; i < shown; i++) {
            TownsteadVillageBuilding b = list.get(i);
            source.sendSuccess(() -> Component.literal("  #" + b.id()
                    + " type=" + b.type()
                    + " family=" + b.family()
                    + " tier=" + b.level()
                    + " size=" + b.size()
                    + " rawComplete=" + b.rawComplete().map(String::valueOf).orElse("unknown")
                    + " completeness=" + b.completeness()
                    + " source=" + b.evidenceSource()
                    + " reason=" + b.evidenceReason()), false);
        }
        if (list.size() > shown) {
            source.sendSuccess(() -> Component.literal("  ... (" + (list.size() - shown) + " more omitted)"), false);
        }
        return 1;
    }

    // ----------------------------------------------------------------------------------- snapshot

    /**
     * Dumps the nearest villager's Townstead state <b>using the paths a quest author would write</b>,
     * not Townstead's internal field names — so the output can be pasted straight into a
     * {@code townstead_value} condition.
     */
    private static int snapshot(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("mcaquests.command.townstead.snapshot.needs_player"));
            return 0;
        }
        Entity villager = McaQuestsCommand.nearestMcaVillager(player, SNAPSHOT_RADIUS);
        if (villager == null) {
            source.sendFailure(Component.translatable("mcaquests.command.townstead.snapshot.no_villager"));
            return 0;
        }

        TownsteadEvaluation evaluation = new TownsteadEvaluation();
        var view = evaluation.villager(villager).orElse(null);
        if (view == null) {
            source.sendFailure(Component.translatable("mcaquests.command.townstead.snapshot.no_state"));
            return 0;
        }

        source.sendSuccess(() -> Component.translatable("mcaquests.command.townstead.snapshot.header",
                view.name()), false);
        for (String line : lines(view)) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static List<String> lines(dev.otectus.mcaquests.compat.TownsteadVillagerView view) {
        List<String> lines = new ArrayList<>();
        lines.add(path("lifeStage", view.lifeStage()));
        lines.add(path("professionId", view.professionId()));
        lines.add(path("professionLevel", view.professionLevel()));
        lines.add(path("professionXp", view.professionXp()));
        lines.add(path("personalityId", view.personalityId()));
        lines.add(path("rootId", view.rootId()));
        lines.add(path("needs.hunger", view.needs().hunger()));
        lines.add(path("needs.thirst", view.needs().thirst()));
        lines.add(path("needs.fatigue", view.needs().fatigue()));
        lines.add(path("needs.energy", view.needs().energy()));
        lines.add(path("needs.collapsed", view.needs().collapsed()));
        lines.add(path("needs.gated", view.needs().gated()));
        // Townstead 0.8's structured needs (1.8.2), by the short names a path uses.
        for (String need : java.util.List.of("hunger", "thirst", "energy", "temperature")) {
            view.needs().level(need).ifPresent(level -> lines.add(path("needs.levels." + need + ".band",
                    level.enabled() ? level.band() : "(not simulated)")));
        }
        lines.add(path("needs.temperature", view.needs().temperature()));
        lines.add(path("schedule.currentActivity", view.schedule().currentActivity()));
        lines.add(path("schedule.plannedActivity", view.schedule().plannedActivity()));
        lines.add(path("schedule.templateId", view.schedule().templateId()));
        lines.add(path("heritage", view.heritage().keySet().stream().collect(Collectors.joining(", "))));
        return lines;
    }

    private static String path(String key, @Nullable Object value) {
        return "  " + key + " = " + value;
    }

    private static List<String> missingCapabilities(TownsteadBridge bridge) {
        List<String> missing = new ArrayList<>();
        for (TownsteadCapability capability : bridge.offeredCapabilities()) {
            if (!bridge.has(capability)) {
                missing.add(capability.name());
            }
        }
        return missing;
    }

    private static Component onOff(boolean value) {
        return Component.translatable(value
                ? "mcaquests.command.townstead.toggle.on"
                : "mcaquests.command.townstead.toggle.off");
    }
}
