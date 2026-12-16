package dev.otectus.mcaquests.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBehaviorHandler;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * {@code /mcaquests compat mobcompat …} — diagnostics and live entity inspection for
 * {@code mcamobcompat} ({@code MCA: Mob Compatibility}).
 */
public final class MobCompatCommands {

    private MobCompatCommands() {
    }

    /** The {@code mobcompat} subtree, grafted under {@code compat} by {@link CompatCommands}. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("mobcompat")
                .then(Commands.literal("status")
                        .requires(source -> source.hasPermission(2))
                        .executes(MobCompatCommands::status))
                .then(Commands.literal("probe")
                        .requires(source -> source.hasPermission(2))
                        .executes(MobCompatCommands::probe))
                .then(Commands.literal("inspect")
                        .requires(source -> source.hasPermission(2))
                        .executes(MobCompatCommands::inspect));
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        return report(ctx.getSource());
    }

    private static int probe(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        CompatRegistry.get().reprobeAll("the /mcaquests compat mobcompat probe command",
                source.getServer().registryAccess());
        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.reprobed"), false);
        return report(source);
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) {
            source.sendFailure(Component.translatable("mcaquests.command.compat.mobcompat.inspect.none"));
            return 0;
        }
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8.0),
                mob -> MobCompatBridge.characterInfo(mob).isPresent());
        if (candidates.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.inspect.none"), false);
            return 0;
        }
        candidates.sort(Comparator
                .comparing((Mob m) -> !MobCompatBridge.isCharacterActor(m))
                .thenComparingDouble(m -> m.distanceToSqr(player)));
        Mob target = candidates.get(0);
        MobCompatBridge.ProxyCharacterInfo info = MobCompatBridge.characterInfo(target).orElseThrow();
        boolean diplomatic = MobCompatBehaviorHandler.qualifiesForDiplomaticContact(player, target);

        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.inspect.header",
                target.getDisplayName()), false);
        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.inspect.details",
                info.adapter().isEmpty() ? "-" : info.adapter(),
                info.actorType().isEmpty() ? "-" : info.actorType(),
                info.archetype().id(),
                info.subRole().isEmpty() ? "-" : info.subRole(),
                info.standing(),
                info.lifecycle()), false);
        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.inspect.diplomacy",
                yesNo(info.isActiveOutlaw()),
                yesNo(MobCompatBridge.isSpeciesExclusive(target)),
                yesNo(diplomatic)), false);
        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.inspect.surrender",
                info.surrenderStage(),
                yesNo(info.redeemed())), false);
        return 1;
    }

    private static int report(CommandSourceStack source) {
        CompatProvider provider = CompatRegistry.get().provider(MobCompatBridge.MOD_ID).orElse(null);
        if (provider == null || provider.status() == CompatStatus.ABSENT) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.mobcompat.not_installed"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.status.provider",
                provider.displayName(), Component.translatable("mcaquests.command.compat.status.state."
                        + provider.status().name().toLowerCase(Locale.ROOT))), false);
        for (Component line : provider.diagnostics()) {
            source.sendSuccess(() -> line, false);
        }
        for (CompatCapability cap : provider.capabilities()) {
            source.sendSuccess(() -> Component.translatable("mcaquests.command.compat.status.capability",
                    cap.id(),
                    Component.translatable(cap.present()
                            ? "mcaquests.command.compat.status.present"
                            : "mcaquests.command.compat.status.absent"),
                    cap.evidence().name().toLowerCase(Locale.ROOT)), false);
        }
        return 1;
    }

    private static Component yesNo(boolean flag) {
        return Component.translatable(flag
                ? "mcaquests.command.compat.status.present"
                : "mcaquests.command.compat.status.absent");
    }
}
