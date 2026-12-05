package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadCareerProgressView;
import dev.otectus.mcaquests.compat.TownsteadCareerView;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadProfessionDefView;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;

/**
 * One way to answer "which career is this, and how far along is somebody in it" (1.8.2), shared by offer
 * validation, acceptance, polling, rewards and diagnostics so they can never disagree.
 *
 * <h2>Identity</h2>
 *
 * <p>Townstead resolves a career by its canonical id, by an alias, or -- for a bare path -- by any registered
 * career whose path matches, which would merge {@code othermod:farmer} into {@code minecraft:farmer}. So a
 * name is accepted here only when Townstead's answer actually answers to it: a namespaced id must be the
 * career's own id or one of its aliases; a bare path must be the {@code minecraft:} career of that name or the
 * one registered career with that path. Anything else is unresolved and said so, never guessed.
 *
 * <h2>Progress</h2>
 *
 * <p>With {@code READ_CAREERS} (Townstead 0.8) a named career's own stored progress is read whether or not it
 * is practised now. Without it (Townstead 0.7.x) only the career practised now can be read, so a reading for
 * any other career is "unavailable", never a zero.
 */
public final class TownsteadCareers {

    private TownsteadCareers() {
    }

    /** One career's standing for one subject, and whether it is the career they practise now. */
    public record Reading(String careerId, int xp, int tier, int maxTier, boolean practised) {
    }

    private static TownsteadBridge bridge() {
        return TownsteadBridge.Holder.get();
    }

    /** True when named careers can be read on their own (Townstead 0.8's career profiles). */
    public static boolean careersReadable() {
        return bridge().has(TownsteadCapability.READ_CAREERS);
    }

    /**
     * The registered career a declared name means, when Townstead agrees it is that career. Empty when careers
     * cannot be read, when the name is unknown, and when a bare path is ambiguous.
     */
    public static Optional<TownsteadProfessionDefView> definition(@Nullable String declared) {
        if (declared == null || declared.isBlank() || !careersReadable()) {
            return Optional.empty();
        }
        String wanted = declared.trim().toLowerCase(Locale.ROOT);
        Optional<TownsteadProfessionDefView> found = bridge().professionDefinition(wanted);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        TownsteadProfessionDefView def = found.get();
        if (wanted.indexOf(':') >= 0) {
            return def.answersTo(wanted) ? found : Optional.empty();
        }
        if (def.answersTo("minecraft:" + wanted)) {
            return found;
        }
        // A bare path names a career only when exactly one registered career carries it.
        long sharing = bridge().professionIds().stream()
                .filter(id -> id.substring(id.indexOf(':') + 1).equals(wanted))
                .count();
        return sharing == 1 && def.id().substring(def.id().indexOf(':') + 1).equals(wanted) ? found : Optional.empty();
    }

    /**
     * The id progress is stored under: the canonical career when Townstead can say, otherwise the declared
     * name normalised the way this mod compared professions before 1.8.2 ({@code farmer} and
     * {@code minecraft:farmer} agree), so a 0.7.x install keeps working exactly as it did.
     */
    public static String canonical(@Nullable String declared) {
        if (declared == null || declared.isBlank()) {
            return "";
        }
        return definition(declared).map(TownsteadProfessionDefView::id).orElseGet(() -> normalise(declared));
    }

    /** {@code farmer} becomes {@code minecraft:farmer}; anything namespaced is kept, lowercased. */
    static String normalise(String id) {
        String lower = id.trim().toLowerCase(Locale.ROOT);
        return lower.indexOf(':') >= 0 ? lower : "minecraft:" + lower;
    }

    /** True when two career names mean the same career. */
    public static boolean same(@Nullable String a, @Nullable String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) {
            return false;
        }
        return canonical(a).equals(canonical(b));
    }

    /** The career this subject practises now, canonical; empty for the jobless and the unreadable. */
    public static Optional<String> current(@Nullable Entity subject, @Nullable TownsteadEvaluation evaluation) {
        if (subject == null) {
            return Optional.empty();
        }
        TownsteadEvaluation reads = evaluation == null ? new TownsteadEvaluation() : evaluation;
        Optional<TownsteadVillagerView> view = reads.villager(subject);
        if (view.isPresent()) {
            String trade = trade(view.get().professionId());
            return trade.isEmpty() ? Optional.empty() : Optional.of(trade);
        }
        // A player has no MCA profession; their practised vocation is their career profile's.
        return bridge().career(subject).flatMap(TownsteadCareerView::primaryVocation).map(TownsteadCareers::trade)
                .filter(trade -> !trade.isEmpty());
    }

    /**
     * A profession id read as the trade it is, canonical: empty for the jobless. Townstead 0.8 reports a villager
     * with no trade as vanilla's {@code minecraft:none} rather than as no id, and that is no career.
     */
    public static String trade(@Nullable String professionId) {
        String career = canonical(professionId);
        return NO_TRADE.equals(career) ? "" : career;
    }

    /** Vanilla's profession for a villager with no trade. */
    private static final String NO_TRADE = "minecraft:none";

    /**
     * How far {@code subject} has come in {@code careerId}. With career profiles this is the career's own
     * stored progress, practised now or not; without them it is the villager snapshot's, and only when they
     * practise that career now.
     */
    public static Optional<Reading> read(@Nullable Entity subject, String careerId,
                                         @Nullable TownsteadEvaluation evaluation) {
        if (subject == null || careerId == null || careerId.isBlank()) {
            return Optional.empty();
        }
        TownsteadEvaluation reads = evaluation == null ? new TownsteadEvaluation() : evaluation;
        Optional<String> current = current(subject, reads);
        boolean practised = current.map(careerId::equals).orElse(false);
        if (careersReadable()) {
            Optional<TownsteadCareerProgressView> progress = bridge().careerProgress(subject, careerId);
            if (progress.isPresent()) {
                TownsteadCareerProgressView p = progress.get();
                return Optional.of(new Reading(careerId, p.xp(), p.tier(), p.maxTier(), practised));
            }
            // A career with no stored progress yet still has a starting point when it is practised now.
            if (!practised) {
                return Optional.empty();
            }
        }
        if (!practised) {
            return Optional.empty();
        }
        return reads.villager(subject).map(view -> new Reading(careerId, view.professionXp(), view.professionLevel(),
                reads.professionTrack(careerId).maxTier(), true));
    }

    /** A career's name for a sentence: Townstead's display name when it has one, else this mod's own naming. */
    public static Component name(String careerId) {
        return definition(careerId).map(TownsteadProfessionDefView::displayName)
                .filter(name -> !name.getString().isBlank())
                .orElseGet(() -> TownsteadNames.profession(careerId));
    }

    /**
     * A rank's name for a sentence (1.8.2): the career's own rank name when Townstead's registry has one, with
     * the number beside it so it still means something in another language; otherwise the number alone with
     * Townstead's default ladder word. Townstead 0.8 hands rank names over already resolved in the server's
     * language, which is why the number is always kept.
     */
    public static Component rank(@Nullable String careerId, int tier) {
        Optional<String> named = careerId == null || careerId.isBlank() ? Optional.empty()
                : definition(careerId).flatMap(def -> def.rankName(tier));
        return named.<Component>map(text -> Component.translatable("mcaquests.townstead.rank.named", tier, text))
                .orElseGet(() -> Component.translatable("mcaquests.townstead.rank.default", tier,
                        Component.translatable("townstead.profession.level." + tier)));
    }
}
