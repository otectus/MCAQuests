package dev.otectus.mcaquests.compat.townstead.v1;

import com.aetherianartificer.townstead.api.v1.SettingsApi;
import com.aetherianartificer.townstead.api.v1.TownsteadApiV1;
import com.aetherianartificer.townstead.api.v1.model.AuthorityDecision;
import com.aetherianartificer.townstead.api.v1.model.BuildingSnapshot;
import com.aetherianartificer.townstead.api.v1.model.CareerSnapshot;
import com.aetherianartificer.townstead.api.v1.model.FactionSnapshot;
import com.aetherianartificer.townstead.api.v1.model.GovernanceSnapshot;
import com.aetherianartificer.townstead.api.v1.model.HangoutVisitSnapshot;
import com.aetherianartificer.townstead.api.v1.model.NeedsSnapshot;
import com.aetherianartificer.townstead.api.v1.model.OrderSnapshot;
import com.aetherianartificer.townstead.api.v1.model.ProfessionProgressSnapshot;
import com.aetherianartificer.townstead.api.v1.model.ProfessionSnapshot;
import com.aetherianartificer.townstead.api.v1.model.ProgressionTrackSnapshot;
import com.aetherianartificer.townstead.api.v1.model.VillageId;
import com.aetherianartificer.townstead.api.v1.model.WorksiteSnapshot;
import dev.otectus.mcaquests.compat.TownsteadAuthorityView;
import dev.otectus.mcaquests.compat.TownsteadCareerProgressView;
import dev.otectus.mcaquests.compat.TownsteadCareerView;
import dev.otectus.mcaquests.compat.TownsteadFactionView;
import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import dev.otectus.mcaquests.compat.TownsteadNeedLevelView;
import dev.otectus.mcaquests.compat.TownsteadOrderView;
import dev.otectus.mcaquests.compat.TownsteadProfessionDefView;
import dev.otectus.mcaquests.compat.TownsteadProfessionTrackView;
import dev.otectus.mcaquests.compat.TownsteadSettingsView;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.compat.TownsteadWorksiteView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Conversions for the parts of {@code api.v1} that are new in Townstead 0.8.0 (1.8.2): settings, careers,
 * structured needs, work, hangouts and politics.
 *
 * <p>Kept out of {@link ApiTownsteadBridge} so that the only code naming those newer types is code that runs
 * after {@link ApiCapabilityProbe} has said they exist. Every method here is called through the bridge's
 * {@code guarded} wrapper, which turns a {@link LinkageError} into the member's drift report.
 */
final class ApiReads {

    /**
     * The per-need switches, by the last segment of their setting key. Matched by suffix against the keys the
     * installed Townstead reports, so a Townstead that nests its config differently still finds them.
     */
    private static final Map<String, String> NEED_SWITCHES = Map.of(
            "enableVillagerHunger", TownsteadNeedLevelView.HUNGER,
            "enableVillagerThirst", TownsteadNeedLevelView.THIRST,
            "enableVillagerFatigue", TownsteadNeedLevelView.ENERGY,
            "enableVillagerTemperature", TownsteadNeedLevelView.TEMPERATURE);

    private ApiReads() {
    }

    // --- settings --------------------------------------------------------------------------------

    static Optional<TownsteadSettingsView> settings(TownsteadApiV1 api) {
        SettingsApi settings = api.settings();
        if (settings == null || settings == SettingsApi.EMPTY) {
            return Optional.empty();
        }
        List<String> systems = List.copyOf(settings.systems());
        if (systems.isEmpty()) {
            return Optional.empty();
        }
        Set<String> disabled = new LinkedHashSet<>();
        for (String system : systems) {
            if (!settings.systemEnabled(system)) {
                disabled.add(system);
            }
        }
        Map<String, Boolean> needs = new LinkedHashMap<>();
        for (String key : settings.keys()) {
            int dot = key.lastIndexOf('.');
            String need = NEED_SWITCHES.get(dot < 0 ? key : key.substring(dot + 1));
            if (need != null && !needs.containsKey(need)) {
                needs.put(need, settings.flag(key, true));
            }
        }
        return Optional.of(new TownsteadSettingsView(systems, disabled, needs));
    }

    static boolean contentEnabled(TownsteadApiV1 api, ResourceLocation id) {
        SettingsApi settings = api.settings();
        return settings == null || settings.contentEnabled(id);
    }

    // --- careers ---------------------------------------------------------------------------------

    static Optional<TownsteadProfessionDefView> profession(TownsteadApiV1 api, String careerId) {
        return api.professions().profession(careerId).map(ApiReads::professionView);
    }

    static TownsteadProfessionDefView professionView(ProfessionSnapshot p) {
        Optional<TownsteadProfessionTrackView> track = p.track().map(t -> trackView(p.id(), t));
        return new TownsteadProfessionDefView(p.id(), p.displayName(), p.aliases(), p.levelNames(), p.hidden(), track);
    }

    static TownsteadProfessionTrackView trackView(String requested, ProgressionTrackSnapshot t) {
        if (t.maxTier() <= 0 || t.maxXp() <= 0) {
            return TownsteadProfessionTrackView.none(requested);
        }
        return new TownsteadProfessionTrackView(requested, t.tierThresholds(), t.maxTier(), t.maxXp(),
                Math.max(0, t.dailyXpCap()), true);
    }

    static List<String> professionIds(TownsteadApiV1 api) {
        return List.copyOf(api.professions().professionIds());
    }

    static Optional<TownsteadCareerProgressView> progress(TownsteadApiV1 api, net.minecraft.world.entity.Entity entity,
                                                          String careerId) {
        return api.professions().progress(entity, careerId).map(ApiReads::progressView);
    }

    static TownsteadCareerProgressView progressView(ProfessionProgressSnapshot p) {
        return new TownsteadCareerProgressView(p.professionId(), p.xp(), p.tier(), p.maxTier(), p.xpToday(),
                p.xpToNextTier(), p.lastTierUpTick());
    }

    static Optional<TownsteadCareerView> career(TownsteadApiV1 api, net.minecraft.world.entity.Entity entity) {
        return api.professions().career(entity).map(ApiReads::careerView);
    }

    static TownsteadCareerView careerView(CareerSnapshot c) {
        List<TownsteadCareerProgressView> progress = new ArrayList<>();
        for (ProfessionProgressSnapshot p : c.progress()) {
            progress.add(progressView(p));
        }
        return new TownsteadCareerView(c.primaryVocation(), c.careerHistory(), c.acquiredCareers(), c.learnedSkills(),
                c.lastVocationChangeDay(), progress);
    }

    // --- needs -----------------------------------------------------------------------------------

    static Map<String, TownsteadNeedLevelView> levels(NeedsSnapshot n) {
        Map<String, TownsteadNeedLevelView> out = new LinkedHashMap<>();
        n.levels().forEach((id, level) -> out.put(id, new TownsteadNeedLevelView(level.needId(), level.value(),
                level.min(), level.max(), level.neutral(), level.band(), level.crisis(), level.enabled())));
        return out;
    }

    // --- buildings -------------------------------------------------------------------------------

    /** Empty when the village is unknown to Townstead, which is not the same answer as "no buildings". */
    static Optional<List<TownsteadVillageBuilding>> buildings(TownsteadApiV1 api, MinecraftServer server, VillageId id) {
        if (api.villages().village(server, id).isEmpty()) {
            return Optional.empty();
        }
        List<BuildingSnapshot> snapshots = api.villages().buildings(server, id);
        if (snapshots == null) {
            return Optional.empty();
        }
        List<TownsteadVillageBuilding> out = new ArrayList<>();
        for (BuildingSnapshot b : snapshots) {
            if (b == null || b.type() == null || b.type().isBlank()) {
                continue;
            }
            boolean complete = b.complete();
            out.add(new TownsteadVillageBuilding(
                    b.id(),
                    b.type(),
                    b.family(),
                    b.tier(),
                    b.size(),
                    Optional.ofNullable(b.center()),
                    Optional.of(complete),
                    complete ? TownsteadVillageBuilding.Completeness.COMPLETE
                            : TownsteadVillageBuilding.Completeness.INCOMPLETE,
                    TownsteadVillageBuilding.EvidenceSource.TOWNSTEAD_API_V1,
                    complete ? "townstead_api_v1_complete" : "townstead_api_v1_incomplete"));
        }
        return Optional.of(List.copyOf(out));
    }

    // --- work ------------------------------------------------------------------------------------

    static List<TownsteadWorksiteView> worksites(TownsteadApiV1 api, MinecraftServer server, VillageId id) {
        List<TownsteadWorksiteView> out = new ArrayList<>();
        for (WorksiteSnapshot site : api.work().worksites(server, id)) {
            out.add(worksiteView(site));
        }
        return List.copyOf(out);
    }

    static Optional<TownsteadWorksiteView> worksite(TownsteadApiV1 api, MinecraftServer server, long id) {
        return api.work().worksite(server, id).map(ApiReads::worksiteView);
    }

    static TownsteadWorksiteView worksiteView(WorksiteSnapshot w) {
        OptionalInt village = w.village().map(v -> OptionalInt.of(v.villageId())).orElseGet(OptionalInt::empty);
        return new TownsteadWorksiteView(w.id(), w.binding(), w.dimension(), w.anchor(), w.name(), village, w.driver(),
                w.orderCount());
    }

    static List<TownsteadOrderView> orders(TownsteadApiV1 api, MinecraftServer server, long worksiteId) {
        List<TownsteadOrderView> out = new ArrayList<>();
        for (OrderSnapshot o : api.work().orders(server, worksiteId)) {
            out.add(new TownsteadOrderView(o.worksiteId(), o.index(), o.output(), o.product(), o.kind(), o.mode(),
                    o.target(), o.scope(), o.paused(), o.profession(), o.minRank(), o.villager(), o.operation()));
        }
        return List.copyOf(out);
    }

    // --- hangouts --------------------------------------------------------------------------------

    static TownsteadHangoutVisitView visitView(HangoutVisitSnapshot v) {
        return new TownsteadHangoutVisitView(v.visitId(), v.visitor(), v.dimension(), v.venue(), v.buildingId(),
                v.venueAnchor(), v.phase(), v.createdAt(), v.presentAt(), v.exitReason());
    }

    // --- politics --------------------------------------------------------------------------------

    static Optional<TownsteadFactionView> faction(TownsteadApiV1 api, MinecraftServer server, VillageId id) {
        Optional<FactionSnapshot> found = api.politics().faction(server, id);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        FactionSnapshot f = found.get();
        TownsteadFactionView view = new TownsteadFactionView(f.id(), f.kind(), f.name(), f.status(), f.holdsLand(),
                f.memberCount(), f.parent(), Optional.empty(), OptionalInt.empty(), Optional.empty(), Optional.empty());
        Optional<GovernanceSnapshot> governance = api.politics().governance(server, f.id());
        if (governance.isPresent()) {
            GovernanceSnapshot g = governance.get();
            view = view.withGovernance(g.head(), g.legitimacy(), g.band(), g.provider());
        }
        return Optional.of(view);
    }

    static TownsteadAuthorityView authority(AuthorityDecision decision) {
        ResourceLocation reason = decision.reason() == null
                ? ResourceLocation.fromNamespaceAndPath("townstead", "unknown") : decision.reason();
        return new TownsteadAuthorityView(decision.allowed(), reason, decision.grantingBond());
    }
}
