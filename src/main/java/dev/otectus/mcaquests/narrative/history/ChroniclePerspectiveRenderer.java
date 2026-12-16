package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.civic.BlockPermissionGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Renders one canonical {@link HistoricalRecord} across all five {@link ChroniclePerspective}s
 * while enforcing:
 * <ul>
 *   <li>No false player attribution in {@link ChroniclePerspective#BARDIC_SONG} when NPCs acted alone;</li>
 *   <li>Virtual chronicle plaque fallback when {@link BlockPermissionGuard} denies physical plaque placement;</li>
 *   <li>Localized base-template fallback if a contributing optional mod has been removed since recording.</li>
 * </ul>
 */
public final class ChroniclePerspectiveRenderer {

    public record RenderedSurface(
            ChroniclePerspective perspective,
            Component text,
            boolean includesPlayerCredit,
            boolean virtualPlaqueFallback,
            boolean modRemovedFallback) {
    }

    private ChroniclePerspectiveRenderer() {
    }

    public static RenderedSurface render(
            HistoricalRecord record,
            ChroniclePerspective perspective,
            @Nullable ServerPlayer actor,
            @Nullable UUID settlementOwner,
            @Nullable BlockPos plaquePos) {
        return renderWithModChecker(record, perspective, actor, settlementOwner, plaquePos,
                modId -> isModActive(modId));
    }

    public static RenderedSurface renderWithModChecker(
            HistoricalRecord record,
            ChroniclePerspective perspective,
            @Nullable ServerPlayer actor,
            @Nullable UUID settlementOwner,
            @Nullable BlockPos plaquePos,
            Predicate<String> modPresent) {
        if (record == null) {
            return new RenderedSurface(perspective, Component.empty(), false, false, false);
        }
        boolean modRemoved = false;
        Set<String> mods = record.contributingModIds();
        if (mods != null) {
            for (String m : mods) {
                if (m != null && !m.isBlank() && !McaQuests.MOD_ID.equals(m) && !modPresent.test(m)) {
                    modRemoved = true;
                    break;
                }
            }
        }
        if (modRemoved) {
            Component fallback = Component.translatable("mcaquests.chronicle.fallback.mod_removed",
                    Component.translatable(record.summaryKey()), record.category());
            return new RenderedSurface(perspective, fallback, !record.playerIds().isEmpty(),
                    perspective == ChroniclePerspective.LANDMARK_PLAQUE, true);
        }

        boolean hasPlayer = record.playerIds() != null && !record.playerIds().isEmpty();
        boolean virtualFallback = false;
        Component baseSummary = Component.translatable(record.summaryKey());
        Component rendered = switch (perspective) {
            case LEDGER_NOTE -> Component.translatable("mcaquests.chronicle.perspective.ledger_note",
                    record.settlementId().isPresent() ? String.valueOf(record.settlementId().getAsInt()) : "-",
                    record.citedCauseId() == null || record.citedCauseId().isBlank() ? record.category() : record.citedCauseId(),
                    baseSummary);
            case TOWN_CHRONICLE -> Component.translatable("mcaquests.chronicle.perspective.town_chronicle",
                    baseSummary, record.reliability().serializedName());
            case BARDIC_SONG -> hasPlayer
                    ? Component.translatable("mcaquests.chronicle.perspective.bardic_song.player", baseSummary)
                    : Component.translatable("mcaquests.chronicle.perspective.bardic_song.npc_only", baseSummary);
            case LANDMARK_PLAQUE -> {
                if (plaquePos != null) {
                    var perm = BlockPermissionGuard.evaluateBlockPlacement(
                            actor, settlementOwner, record.dimension(), plaquePos, "landmark_plaque");
                    if (!perm.physicalBlockAllowed()) {
                        virtualFallback = true;
                    }
                }
                yield Component.translatable(virtualFallback
                        ? "mcaquests.chronicle.perspective.landmark_plaque.virtual"
                        : "mcaquests.chronicle.perspective.landmark_plaque", baseSummary);
            }
            case PERSONAL_DIARY -> hasPlayer
                    ? Component.translatable("mcaquests.chronicle.perspective.personal_diary.participant", baseSummary)
                    : Component.translatable("mcaquests.chronicle.perspective.personal_diary.observer", baseSummary);
        };

        boolean credited = perspective == ChroniclePerspective.BARDIC_SONG ? hasPlayer : hasPlayer;
        return new RenderedSurface(perspective, rendered, credited, virtualFallback, false);
    }

    private static boolean isModActive(String modId) {
        if (modId == null || modId.isBlank() || McaQuests.MOD_ID.equals(modId) || "minecraft".equals(modId)) {
            return true;
        }
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(modId);
    }
}
