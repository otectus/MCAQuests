package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.data.BuiltinPack;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.data.ProjectRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.dialogue.VoicePools;
import dev.otectus.mcaquests.quest.reputation.ReputationTiers;
import dev.otectus.mcaquests.quest.situation.SituationDefinition;
import dev.otectus.mcaquests.quest.situation.SituationRegistry;
import dev.otectus.mcaquests.quest.title.Titles;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code enableDefaultQuestPack} on a real server (1.8.0; phase {@code builtin}). Never shipped.
 *
 * <p>At start: what the six registries hold with the switch as the config file left it, and a built-in quest
 * put on a player. Then the switch is flipped and the datapacks reloaded, exactly what {@code /reload}
 * runs, and the registries are read again. One boot therefore checks both settings, from the file at start
 * and from a change at reload; the row boots the same world twice with the file set each way.
 *
 * <p>With the switch off, nothing in the {@code mcaquests} namespace may remain except a world datapack's
 * override of a built-in quest, and the fixture's own {@code mcaqrt} content and any other mod's must stay.
 * With it on, every kind of built-in content is back.
 */
final class BuiltinPackRows {

    private static final ResourceLocation HELD = ResourceLocation.fromNamespaceAndPath("mcaquests", "unemployed_egg_hunt");
    private static final ResourceLocation OVERRIDE = ResourceLocation.fromNamespaceAndPath("mcaquests", "unemployed_kindling");
    private static final String OVERRIDE_PACK = "file/kindling-override";

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Consumer<String> sink;
    private boolean startValue;
    private int generationBeforeReload;
    private Snapshot before;
    private FakePlayer holder;
    private ActiveQuest held;
    /** A quest from the Capitals compat pack, held too when that pack is mounted. */
    private ActiveQuest heldCompat;

    BuiltinPackRows(MinecraftServer server, Consumer<String> sink) {
        this.server = server;
        this.level = server.overworld();
        this.sink = sink;
    }

    /** Tick 100: read the registries, hold a built-in quest if one is loaded, flip the switch, reload. */
    void start() {
        startValue = McaQuestsConfig.COMMON.enableDefaultQuestPack.get();
        before = snapshot();
        sink.accept("builtin at start: " + before);
        verdict(before, startValue, "start");
        QuestDefinition def = QuestRegistry.get(HELD).orElse(null);
        if (def != null) {
            holder = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-0000000b1171"),
                    "RTBuiltin"));
            PlayerQuestData data = QuestCapabilities.get(holder).orElseThrow();
            new ArrayList<>(data.active()).forEach(data::remove);
            held = ActiveQuest.create(HELD, UUID.randomUUID(), Component.literal("giver"),
                    ResourceLocation.withDefaultNamespace("none"), level.dimension().location(), level.getGameTime(),
                    OptionalLong.of(level.getDayTime()), OptionalInt.empty(), def.objectives().size(), null, null);
            QuestDrift.capture(held, held.resolve(def));
            data.add(held);
            // A compat pack's quest is the case whose log line used to blame its mod even with the mod installed.
            QuestDefinition compat = QuestRegistry.all().stream()
                    .filter(q -> q.id().getPath().startsWith("compat/capitals/"))
                    .min(java.util.Comparator.comparing(q -> q.id().toString())).orElse(null);
            if (compat != null) {
                heldCompat = ActiveQuest.create(compat.id(), UUID.randomUUID(), Component.literal("giver"),
                        ResourceLocation.withDefaultNamespace("none"), level.dimension().location(), level.getGameTime(),
                        OptionalLong.of(level.getDayTime()), OptionalInt.empty(), compat.objectives().size(), null, null);
                QuestDrift.capture(heldCompat, heldCompat.resolve(compat));
                data.add(heldCompat);
            }
        }
        McaQuestsConfig.COMMON.enableDefaultQuestPack.set(!startValue);
        generationBeforeReload = QuestRegistry.generation();
        server.reloadResources(server.getPackRepository().getSelectedIds()).exceptionally(t -> {
            sink.accept("builtin reload failed: " + t);
            return null;
        });
        sink.accept("builtin: enableDefaultQuestPack set to " + !startValue + " and a datapack reload started");
    }

    /** Tick 400: read the registries again, and see what became of the quest that was held. */
    void finish() {
        boolean reloaded = QuestRegistry.generation() != generationBeforeReload;
        Snapshot after = snapshot();
        sink.accept("builtin after reload (" + (reloaded ? "finished" : "NOT FINISHED") + "): " + after);
        verdict(after, !startValue, "reload");
        if (holder != null && held != null) {
            PlayerQuestData data = QuestCapabilities.get(holder).orElseThrow();
            boolean stillHeld = data.active().contains(held);
            boolean definitionLoaded = QuestRegistry.get(HELD).isPresent();
            String sync;
            try {
                QuestManager.syncLog(holder);
                sync = "ok";
            } catch (RuntimeException failure) {
                sync = String.valueOf(failure);
            }
            boolean switchedOff = QuestRegistry.isSwitchedOff(HELD);
            boolean abandoned = QuestManager.abandon(holder, held, null, data);
            boolean expectLoaded = !startValue;
            sink.accept("HELD-BUILTIN " + (reloaded && stillHeld && definitionLoaded == expectLoaded && "ok".equals(sync)
                    && switchedOff == startValue && abandoned && !data.active().contains(held) ? "PASS" : "FAIL")
                    + " stillHeld=" + stillHeld + " definitionLoaded=" + definitionLoaded + " switchedOff=" + switchedOff
                    + " logSync=" + sync + " abandoned=" + abandoned + " expected: a built-in quest a player holds is"
                    + " kept when the switch turns its definition off, recorded as switched off, the log still syncs,"
                    + " and it can still be abandoned");
            if (heldCompat != null) {
                ResourceLocation id = heldCompat.questId();
                boolean compatHeld = data.active().contains(heldCompat);
                boolean compatOff = QuestRegistry.isSwitchedOff(id);
                java.util.Optional<Component> blamed = QuestManager.compatSuspensionSubject(id);
                boolean compatAbandoned = QuestManager.abandon(holder, heldCompat, null, data);
                sink.accept("HELD-COMPAT " + (compatHeld && compatOff == startValue && (startValue ? blamed.isEmpty() : true)
                        && compatAbandoned ? "PASS" : "FAIL") + " quest=" + id + " switchedOff=" + compatOff
                        + " blamedMod=" + blamed.map(Component::getString).orElse("none") + " abandoned=" + compatAbandoned
                        + " expected: a held compat-pack quest turned off by the switch is not blamed on its (installed)"
                        + " mod, and can still be abandoned");
            }
        }
        McaQuestsConfig.COMMON.enableDefaultQuestPack.set(startValue);
    }

    private void verdict(Snapshot snapshot, boolean switchOn, String when) {
        if (switchOn) {
            boolean pass = snapshot.questsBuiltin > 0 && snapshot.projectsBuiltin > 0 && snapshot.situationsBuiltin > 0
                    && snapshot.titlesBuiltin > 0 && snapshot.tiersBuiltin > 0 && snapshot.voicesBuiltin > 0
                    && snapshot.fixtureQuests > 0
                    && (!capitalsMounted() || (snapshot.compatQuests > 0 && snapshot.compatSituations > 0));
            sink.accept("BUILTIN-ON(" + when + ") " + (pass ? "PASS" : "FAIL") + " expected: every kind of built-in"
                    + " content loaded" + (capitalsMounted() ? ", the Capitals pack's quests and situations included" : "")
                    + ", beside the fixture's own");
        } else {
            boolean overrideExpected = server.getPackRepository().getSelectedIds().contains(OVERRIDE_PACK);
            // Checked two ways: by the source the loader recorded, and by namespace, so a quest whose source went
            // unrecorded cannot slip through. The only mcaquests quest allowed is the datapack's override.
            int namespaced = snapshot.questsNamespaced - (snapshot.overrideLoaded ? 1 : 0);
            boolean pass = snapshot.questsBuiltin == 0 && namespaced == 0
                    && snapshot.projectsBuiltin == 0 && snapshot.situationsBuiltin == 0
                    && snapshot.titlesBuiltin == 0 && snapshot.tiersBuiltin == 0 && snapshot.voicesBuiltin == 0
                    && snapshot.compatQuests == 0 && snapshot.compatSituations == 0
                    && snapshot.overrideLoaded == overrideExpected && snapshot.fixtureQuests > 0 && snapshot.fixtureProjects > 0;
            sink.accept("BUILTIN-OFF(" + when + ") " + (pass ? "PASS" : "FAIL") + " expected: no built-in quest,"
                    + " project, situation, title, tier ladder or voice pool, compat packs included;"
                    + (overrideExpected ? " the world datapack's Kindling override kept;" : "")
                    + " the fixture's own content kept");
        }
    }

    private boolean capitalsMounted() {
        return server.getPackRepository().getSelectedIds().contains("mcaquests/capitals_court");
    }

    private record Snapshot(int quests, int questsBuiltin, int questsNamespaced, int compatQuests, boolean overrideLoaded, int fixtureQuests,
                            int projects, int projectsBuiltin, int fixtureProjects, int situations, int situationsBuiltin,
                            int compatSituations, int titles, int titlesBuiltin, int tiers, int tiersBuiltin,
                            int voices, int voicesBuiltin) {
        @Override
        public String toString() {
            return "quests=" + quests + " (built-in " + questsBuiltin + ", mcaquests namespace " + questsNamespaced
                    + ", compat " + compatQuests + ", Kindling override "
                    + overrideLoaded + ", fixture " + fixtureQuests + ") projects=" + projects + " (built-in "
                    + projectsBuiltin + ", fixture " + fixtureProjects + ") situations=" + situations + " (built-in "
                    + situationsBuiltin + ", compat " + compatSituations + ") titles=" + titles + " (built-in "
                    + titlesBuiltin + ") tiers=" + tiers + " (built-in " + tiersBuiltin + ") voices=" + voices
                    + " (built-in " + voicesBuiltin + ")";
        }
    }

    private Snapshot snapshot() {
        // BuiltinPack deliberately keeps the external contract template even when offers are off.
        if (QuestRegistry.get(ResourceLocation.tryParse("mcaquests:external/contract")).isEmpty())
            throw new AssertionError("Missing external contract template");
        List<ResourceLocation> quests = QuestRegistry.all().stream().map(QuestDefinition::id)
                .filter(id -> !dev.otectus.mcaquests.quest.external.ExternalContracts.isExternalDefinition(id))
                .toList();
        // A built-in quest is one whose winning file came out of this mod; an override is the datapack's.
        int questsBuiltin = (int) quests.stream()
                .filter(id -> BuiltinPack.isBundledSource(QuestRegistry.sourceOf(id).orElse(null))).count();
        boolean overrideLoaded = QuestRegistry.get(OVERRIDE).isPresent()
                && !BuiltinPack.isBundledSource(QuestRegistry.sourceOf(OVERRIDE).orElse(null));
        List<ResourceLocation> projects = ProjectRegistry.all().stream().map(ProjectDefinition::id).toList();
        List<ResourceLocation> situations = SituationRegistry.all().stream().map(SituationDefinition::id).toList();
        // The Capitals pack's quests have path-based ids (compat/capitals/...); its two situations declare
        // their own (mcaquests:capitals_*), so they are counted by that prefix.
        int compatSituations = (int) situations.stream()
                .filter(id -> id.getNamespace().equals("mcaquests") && id.getPath().startsWith("capitals_")).count();
        return new Snapshot(quests.size(), questsBuiltin, namespace(quests, "mcaquests"), compat(quests), overrideLoaded,
                namespace(quests, "mcaqrt"),
                projects.size(), namespace(projects, "mcaquests"), namespace(projects, "mcaqrt"),
                situations.size(), namespace(situations, "mcaquests"), compatSituations,
                Titles.ids().size(), namespace(Titles.ids(), "mcaquests"),
                ReputationTiers.ids().size(), namespace(ReputationTiers.ids(), "mcaquests"),
                VoicePools.ids().size(), namespace(VoicePools.ids(), "mcaquests"));
    }

    private static int namespace(Collection<ResourceLocation> ids, String namespace) {
        return (int) ids.stream().filter(id -> id.getNamespace().equals(namespace)).count();
    }

    private static int compat(Collection<ResourceLocation> ids) {
        return (int) ids.stream().filter(id -> id.getNamespace().equals("mcaquests") && id.getPath().startsWith("compat/"))
                .count();
    }
}
