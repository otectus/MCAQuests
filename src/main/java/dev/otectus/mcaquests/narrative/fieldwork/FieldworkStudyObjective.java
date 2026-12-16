package dev.otectus.mcaquests.narrative.fieldwork;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjectiveType;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * Multi-method fieldwork study objective ({@code mcaquests:fieldwork_study}, Runecraft §12).
 *
 * <p>Supports three completion paths so builds/loadouts never softlock:
 * <ol>
 *   <li>{@link StudyMethod#TRAINED_READING}: scholarly reading / {@code decipher} / {@code survey} verb;</li>
 *   <li>{@link StudyMethod#SPELL_ILLUMINATION}: optional spell/catalyst illumination via Ars Nouveau,
 *       Iron's Spells &amp; Spellbooks, or Ars 'n Spells (zero static bytecode linkage; friendly-fire safe);</li>
 *   <li>{@link StudyMethod#PHYSICAL_RUBBING}: non-magical parchment/charcoal/rubbing fallback.</li>
 * </ol>
 */
public record FieldworkStudyObjective(
        String discoveryId,
        Optional<LocationAnchor> location,
        PublicationChoice defaultPublication,
        String routeFromSettlement,
        String routeToSettlement,
        long revisedTravelTicks,
        boolean uniqueWorldDiscovery) implements QuestObjective {

    public enum StudyMethod {
        TRAINED_READING("trained_reading"),
        SPELL_ILLUMINATION("spell_illumination"),
        PHYSICAL_RUBBING("physical_rubbing");

        private final String serializedName;

        StudyMethod(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    public static final MapCodec<FieldworkStudyObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("discovery_id").forGetter(FieldworkStudyObjective::discoveryId),
            StrictCodecs.strictOptional(LocationAnchor.MAP_CODEC.codec(), "location")
                    .forGetter(FieldworkStudyObjective::location),
            StrictCodecs.strictOptional(PublicationChoice.CODEC, "default_publication", PublicationChoice.PUBLIC)
                    .forGetter(FieldworkStudyObjective::defaultPublication),
            StrictCodecs.strictOptional(Codec.STRING, "route_from", "").forGetter(FieldworkStudyObjective::routeFromSettlement),
            StrictCodecs.strictOptional(Codec.STRING, "route_to", "").forGetter(FieldworkStudyObjective::routeToSettlement),
            StrictCodecs.strictOptional(Codec.LONG, "revised_travel_ticks", 24000L)
                    .forGetter(FieldworkStudyObjective::revisedTravelTicks),
            StrictCodecs.strictOptional(Codec.BOOL, "unique_world_discovery", true)
                    .forGetter(FieldworkStudyObjective::uniqueWorldDiscovery)
    ).apply(instance, FieldworkStudyObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.FIELDWORK_STUDY;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.fieldwork_study", discoveryId);
    }

    @Override
    public int required() {
        return 1;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(1, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= 1;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    @Override
    public Optional<GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress) || location.isEmpty()) {
            return Optional.empty();
        }
        return ObjectiveSupport.anchorGuidance(location.get(), player, active, level, 8);
    }

    public static final String NEXT_PUBLICATION = "McaQuestsFieldworkPublication";

    public static Optional<StudyMethod> method(ItemStack held, boolean trained) {
        if (held.is(net.minecraft.world.item.Items.CHARCOAL)) return Optional.of(StudyMethod.PHYSICAL_RUBBING);
        if (held.is(net.minecraft.world.item.Items.BOOK) || (trained && held.isEmpty())) {
            return Optional.of(StudyMethod.TRAINED_READING);
        }
        return isMagicCatalystOrTooltipItem(held) ? Optional.of(StudyMethod.SPELL_ILLUMINATION) : Optional.empty();
    }

    /** An unanchored survey uses a cartography table. Anchored studies must reach the bound site. */
    public boolean studyAt(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                           net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (progress.count() >= 1 || !player.isAlive() || player.isSpectator()) return false;
        if (location.isPresent()) {
            var anchor = location.get();
            var binding = anchor.binding(player, active);
            if (!binding.isBound() || !dev.otectus.mcaquests.quest.target.ObjectiveArea
                    .of(anchor.type(), binding.location().orElseThrow(), 8)
                    .evaluateBlock(player.level().dimension().location(), pos).inside()) return false;
        } else if (!state.is(net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE)) return false;
        var data = dev.otectus.mcaquests.state.QuestCapabilities.get(player).orElse(null);
        boolean trained = data != null && (data.hasUnlockedVerb("decipher") || data.hasUnlockedVerb("survey"));
        var study = method(player.getMainHandItem(), trained);
        if (study.isEmpty()) return false;
        var prefs = player.getPersistentData();
        var choice = prefs.contains(NEXT_PUBLICATION)
                ? PublicationChoice.byName(prefs.getString(NEXT_PUBLICATION)) : defaultPublication;
        if (!completeStudy(player, progress, study.get(), choice)) return false;
        prefs.remove(NEXT_PUBLICATION);
        if (data != null) dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry.unlockVerb(data,
                dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry.InteractionVerb.SURVEY);
        return true;
    }

    /**
     * Completes this fieldwork objective via any supported method and optionally claims the unique
     * discovery lock + updates public routes if {@code choice.updatesPublicRoute()}.
     */
    public boolean completeStudy(ServerPlayer player, ObjectiveProgress progress,
                                 StudyMethod method, PublicationChoice choice) {
        if (player == null || progress == null || method == null || progress.count() >= 1) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server != null && uniqueWorldDiscovery) {
            Optional<FieldworkDiscoverySavedData.DiscoveryRecord> rec = FieldworkDiscoverySavedData.get(server)
                    .claimUniqueDiscovery(
                            server,
                            discoveryId,
                            player.getUUID(),
                            method.serializedName(),
                            choice == null ? defaultPublication : choice,
                            routeFromSettlement,
                            routeToSettlement,
                            revisedTravelTicks,
                            server.overworld().getGameTime());
            if (rec.isEmpty()) {
                // Personal study still counts for a cooperator. The first publication remains authoritative.
                if (!FieldworkDiscoverySavedData.get(server).isAlreadyDiscovered(discoveryId)) return false;
                player.sendSystemMessage(Component.translatable("mcaquests.study.already_recorded"));
            }
        } else if (server != null && (choice == null ? defaultPublication : choice).updatesPublicRoute()
                && !routeFromSettlement.isBlank() && !routeToSettlement.isBlank()) {
            dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine.get(server)
                    .registerRoute(routeFromSettlement, routeToSettlement, revisedTravelTicks, true);
        }
        progress.add(1);
        return true;
    }

    /**
     * Reflection/namespace-only recognition of optional magic catalysts (Ars Nouveau, Iron's Spells,
     * Ars 'n Spells) without static bytecode references.
     */
    public static boolean isMagicCatalystOrTooltipItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;
        String ns = id.getNamespace();
        if ("ars_nouveau".equals(ns) || "irons_spellbooks".equals(ns) || "ars_n_spells".equals(ns)
                || "ars_elemental".equals(ns)) {
            return true;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = customData != null ? customData.copyTag() : null;
        return tag != null && (tag.contains("ars_nouveau") || tag.contains("ISB_Spells"));
    }

    public static boolean isAnyMagicModLoaded() {
        ModList mods = ModList.get();
        return mods != null && (mods.isLoaded("ars_nouveau")
                || mods.isLoaded("irons_spellbooks")
                || mods.isLoaded("ars_n_spells"));
    }

    /** Friendly-fire shield for guilded/town allies during illumination spells or escort fieldwork. */
    public static boolean isFriendlyFireProtected(@Nullable LivingEntity target, @Nullable ServerPlayer caster) {
        if (target == null || caster == null) return false;
        if (target == caster) return true;
        return dev.otectus.mcaquests.compat.McaCompat.isMcaVillager(target);
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        if (discoveryId == null || discoveryId.isBlank()) {
            errors.add("Quest '" + questId + "': objective[" + index + "] field 'discovery_id' must not be blank.");
        }
        location.ifPresent(loc -> loc.validate("Quest '" + questId + "': objective[" + index + "] location", errors));
    }
}
