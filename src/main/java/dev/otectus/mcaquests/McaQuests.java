package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.logging.LogUtils;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.project.objective.ProjectObjectiveTypes;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.reward.RewardTypes;
import dev.otectus.mcaquests.quest.situation.SituationTriggerTypes;
import dev.otectus.mcaquests.state.QuestAttachments;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * Main entrypoint for MCA: Quests.
 *
 * <p>A server-authoritative, datapack-driven RPG quest system for Minecraft Comes Alive: Reborn
 * villagers. This add-on isolates every MCA Reborn call behind
 * {@code dev.otectus.mcaquests.compat.McaCompat} so that MCA internal API changes only ever
 * require edits in one place.
 */
@Mod(McaQuests.MOD_ID)
public final class McaQuests {

    public static final String MOD_ID = "mcaquests";
    public static final Logger LOGGER = LogUtils.getLogger();

    public McaQuests(IEventBus modBus, ModContainer container) {
        // Migrate legacy mcaquests-common.toml layouts ([rewards.rewards.*] / [rewards.rewards.compat.compat.*])
        // into canonical top-level sections before NeoForge loads and corrects the file.
        McaQuestsConfigMigration.migrateCommon(FMLPaths.CONFIGDIR.get()
                .resolve(MOD_ID + "-" + ModConfig.Type.COMMON.extension() + ".toml"));
        container.registerConfig(ModConfig.Type.COMMON, McaQuestsConfig.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, McaQuestsConfig.CLIENT_SPEC);

        // The compat registry must exist before anything can ask it a question: a provider registered
        // late would answer "absent" to every check made in the meantime, which is the one wrong answer
        // a capability gate can give. Registration only stores three objects; nothing is probed here.
        dev.otectus.mcaquests.compat.CompatRegistry.bootstrap();

        // Listen for Bountiful bounty completions from here on. The listener list is owned by
        // BountifulCompat rather than by whichever bridge is current, so registering once is enough:
        // it survives every re-probe, and on an installation without Bountiful nothing ever calls it.
        dev.otectus.mcaquests.compat.bountiful.BountifulProgressEvents.init();

        // Optional FTB Quests integration (spec §10.4). ordering="AFTER" in the mod metadata sorts our
        // constructor after FTB Quests' own, so its built-in TaskTypes/RewardTypes already exist.
        // This fully-qualified call is the ONLY reference to compat.ftbq outside that package
        // (enforced by NoFtbqClassloadTest); no always-loaded class may import from it.
        if (ModList.get().isLoaded("ftbquests")) {
            try {
                dev.otectus.mcaquests.compat.ftbq.FtbqBootstrap.init();
            } catch (Throwable t) {   // binary drift in a future FTBQ build must not kill the game
                McaQuests.LOGGER.error("[MCA: Quests] FTB Quests detected but integration failed to start; "
                        + "it will be disabled. Report this with your FTB Quests version.", t);
            }
        }

        modBus.addListener(this::onCommonSetup);
        dev.otectus.mcaquests.block.ModBlocks.register(modBus);
        dev.otectus.mcaquests.sound.ModSounds.register(modBus);
        modBus.addListener(this::onConfigLoading);
        modBus.addListener(this::onConfigReloading);
        // Payloads register from the mod-bus event itself; deferring them to common-setup work is not
        // allowed on NeoForge and throws (spec §11.4).
        modBus.addListener(QuestNetwork::onRegisterPayloads);
        // The player-state attachment type must exist before any gameplay code reads it (spec §11.3).
        QuestAttachments.REGISTER.register(modBus);

        LOGGER.info("MCA: Quests initialising (mod id '{}')", MOD_ID);
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        // Force the built-in objective/reward type registries to populate before any datapack parse.
        ObjectiveTypes.bootstrap();
        RewardTypes.bootstrap();
        ConditionTypes.bootstrap();
        ProjectObjectiveTypes.bootstrap();
        SituationTriggerTypes.bootstrap();
        dev.otectus.mcaquests.narrative.event.NarrativeEventTypes.bootstrap();
        event.enqueueWork(dev.otectus.mcaquests.narrative.opportunity.OpportunityManager::bootstrap);
        event.enqueueWork(dev.otectus.mcaquests.narrative.graph.QuestGraphEngine::bootstrap);
        event.enqueueWork(dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine::bootstrap);
        event.enqueueWork(dev.otectus.mcaquests.narrative.npc.NpcMotivationEngine::bootstrap);
        event.enqueueWork(dev.otectus.mcaquests.narrative.history.WorldHistoryService::bootstrap);
        event.enqueueWork(dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueComposer::bootstrap);
        // Choose the reputation backend once every mod has loaded, so ModList is authoritative. This
        // is the only place the optional MCA: Reputation integration is ever switched on; without the
        // call Quests simply uses its own per-player standing store (spec 29.1).
        event.enqueueWork(dev.otectus.mcaquests.compat.ReputationBridge::init);
        // MCA: Crime, on the same terms (1.7.1): by name, after the presence check, never a direct reference.
        event.enqueueWork(dev.otectus.mcaquests.compat.CrimeBridge::init);
        // Report which MCA package layout we bound to, once, now that every mod is constructed and the
        // classloader is authoritative. Resolution itself already happened lazily and cannot fail; this
        // only surfaces the outcome so a bug report can say which root matched (spec §35.1).
        event.enqueueWork(dev.otectus.mcaquests.compat.mca.McaBinding::init);
        // Bind the optional Townstead integration LAST: its village-spirit capability reaches MCA's
        // Village object through McaHandles, so MCA must already be resolved. Absent Townstead this is
        // one ModList check and nothing else (Townstead spec 3.2).
        event.enqueueWork(dev.otectus.mcaquests.compat.TownsteadCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.HarvestAndChopCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.kingdoms.KingdomNarrativeBridge::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.runic.RunicSkillsCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.runic.RunicClassesCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.runic.RunicRacesCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.runic.RunicGodsCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.runic.RpgLoreCompat::init);
        event.enqueueWork(dev.otectus.mcaquests.compat.immersive.ImmersiveCraftingCompat::init);
    }

    private void onConfigLoading(ModConfigEvent.Loading event) {
        canonicalizeEnums(event.getConfig());
        resetCurrencyCacheOnCommon(event.getConfig());
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        canonicalizeEnums(event.getConfig());
        resetCurrencyCacheOnCommon(event.getConfig());
    }

    private static void resetCurrencyCacheOnCommon(ModConfig config) {
        if (config != null && MOD_ID.equals(config.getModId()) && config.getType() == ModConfig.Type.COMMON) {
            dev.otectus.mcaquests.quest.reward.CurrencyProvider.resetCache();
        }
    }

    private static void canonicalizeEnums(ModConfig config) {
        if (config == null || !MOD_ID.equals(config.getModId())) {
            return;
        }
        if (!(config.getSpec() instanceof ModConfigSpec spec)) {
            return;
        }
        try {
            IConfigSpec.ILoadedConfig loaded = config.getLoadedConfig();
            CommentedConfig data = loaded == null ? null : loaded.config();
            if (data == null) {
                return;
            }
            int rewritten = McaQuestsConfig.canonicalizeEnumValues(spec.getSpec(), data);
            if (rewritten > 0) {
                LOGGER.debug("[MCA: Quests] Normalised {} enum value(s) in {} to their constant names",
                        rewritten, config.getFileName());
            }
        } catch (Throwable t) {
            LOGGER.warn("[MCA: Quests] Could not normalise enum values in {}; "
                    + "settings still apply, though a config editor may warn until restart",
                    config.getFileName(), t);
        }
    }
}
