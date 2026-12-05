package dev.otectus.mcaquests.compat.townstead.v1;

import com.aetherianartificer.townstead.api.v1.ChroniclesApi;
import com.aetherianartificer.townstead.api.v1.HangoutsApi;
import com.aetherianartificer.townstead.api.v1.PoliticsApi;
import com.aetherianartificer.townstead.api.v1.ProfessionsApi;
import com.aetherianartificer.townstead.api.v1.SettingsApi;
import com.aetherianartificer.townstead.api.v1.SocialApi;
import com.aetherianartificer.townstead.api.v1.TownsteadApiV1;
import com.aetherianartificer.townstead.api.v1.VillagersApi;
import com.aetherianartificer.townstead.api.v1.VillagesApi;
import com.aetherianartificer.townstead.api.v1.WorkApi;
import com.aetherianartificer.townstead.api.v1.CalendarApi;
import com.aetherianartificer.townstead.api.v1.event.ConversationHeldEvent;
import com.aetherianartificer.townstead.api.v1.event.HangoutEndedEvent;
import com.aetherianartificer.townstead.api.v1.event.WorkCompletedEvent;
import com.aetherianartificer.townstead.api.v1.model.VillageId;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which {@code api.v1} members each {@link TownsteadCapability} stands on, and whether the installed
 * Townstead actually has them (1.8.2).
 *
 * <p>Before 1.8.2 the typed bridge reported every capability bound whenever the API generation was 1, and a
 * call that later raised a {@link LinkageError} was logged but left its capability -- and {@code FULL} --
 * standing, so content that needed it kept being offered and kept failing. Now each capability names its
 * members here, explicitly: a member is probed against the <em>installed</em> interfaces once at bind time, a
 * capability binds only when all of its members are present, and a member that later drifts takes down
 * exactly the capabilities listed beside it and nothing else.
 *
 * <p><b>Revision numbers are not consulted.</b> Townstead's prerelease reported API revision 4 and the
 * 0.8.0 release reports revision 2, with most consumed interfaces unchanged between them; a
 * {@code revision >= n} gate would have refused the release. A method either exists with the signature this
 * build calls or it does not, and that is what is asked.
 *
 * <p><b>Default methods are not evidence.</b> {@code api.v1} adds methods with permissive default bodies --
 * {@code settings()} returns a settings API that says every system is on. Such a member counts only when the
 * installed implementation overrides it; otherwise the capability is left unbound rather than trusted.
 *
 * <p>Every class literal sits inside a lambda, so a facade an older Townstead does not ship is only resolved
 * when its probe runs, where the {@link LinkageError} it raises is caught and counted as "absent".
 */
final class ApiCapabilityProbe {

    /** One member of {@code api.v1} and the capabilities that cannot work without it. */
    record Member(String name, Set<TownsteadCapability> capabilities, Probe probe) {
    }

    @FunctionalInterface
    interface Probe {
        boolean present(TownsteadApiV1 api) throws Throwable;
    }

    /** What a probe found: the capabilities that bound, and the members that did not. */
    record Result(Set<TownsteadCapability> bound, List<String> missing) {
    }

    private static final List<Member> MEMBERS = List.of(
            // ---- the fifteen capabilities that predate 1.8.2 --------------------------------------------
            member("villagers.snapshot", api -> declared(VillagersApi.class, "snapshot", Entity.class),
                    TownsteadCapability.READ_VILLAGER, TownsteadCapability.READ_NEEDS,
                    TownsteadCapability.READ_SCHEDULE, TownsteadCapability.READ_PROFESSION),
            member("calendar.today", api -> declared(CalendarApi.class, "today", MinecraftServer.class),
                    TownsteadCapability.READ_CALENDAR),
            member("villages.buildingAt", api -> declared(VillagesApi.class, "buildingAt", ServerLevel.class, BlockPos.class),
                    TownsteadCapability.READ_BUILDING),
            member("villages.buildings", api -> declared(VillagesApi.class, "buildings", MinecraftServer.class, VillageId.class),
                    TownsteadCapability.READ_BUILDING),
            member("social.root", api -> declared(SocialApi.class, "root", ResourceLocation.class),
                    TownsteadCapability.READ_ROOT),
            member("social.gene", api -> declared(SocialApi.class, "gene", ResourceLocation.class),
                    TownsteadCapability.READ_GENE),
            member("villages.spirit", api -> declared(VillagesApi.class, "spirit", MinecraftServer.class, VillageId.class),
                    TownsteadCapability.READ_SPIRIT),
            member("villages.isKnownSpirit", api -> declared(VillagesApi.class, "isKnownSpirit", String.class),
                    TownsteadCapability.READ_SPIRIT),
            member("professions.track", api -> declared(ProfessionsApi.class, "track", String.class),
                    TownsteadCapability.READ_PROFESSION_SPEC),
            member("professions.isKnownSkill", api -> declared(ProfessionsApi.class, "isKnownSkill", ResourceLocation.class),
                    TownsteadCapability.READ_SKILL_REGISTRY),
            member("professions.skillIds", api -> declared(ProfessionsApi.class, "skillIds"),
                    TownsteadCapability.READ_SKILL_REGISTRY),
            member("professions.learnedSkills", api -> declared(ProfessionsApi.class, "learnedSkills", Entity.class),
                    TownsteadCapability.READ_SKILL_REGISTRY),
            member("professions.hasSkill", api -> declared(ProfessionsApi.class, "hasSkill", Entity.class, ResourceLocation.class),
                    TownsteadCapability.READ_SKILL_REGISTRY),
            member("villagers.adjustNeed", api -> declared(VillagersApi.class, "adjustNeed", Entity.class, String.class,
                    int.class, ResourceLocation.class), TownsteadCapability.MUTATE_NEEDS),
            member("villagers.setNeed", api -> declared(VillagersApi.class, "setNeed", Entity.class, String.class,
                    int.class, ResourceLocation.class), TownsteadCapability.MUTATE_NEEDS),
            member("professions.awardXp", api -> declared(ProfessionsApi.class, "awardXp", Entity.class, String.class,
                    int.class, boolean.class, ResourceLocation.class), TownsteadCapability.AWARD_PROFESSION_XP),
            member("professions.learnSkill", api -> declared(ProfessionsApi.class, "learnSkill", Entity.class,
                    ResourceLocation.class, boolean.class, ResourceLocation.class), TownsteadCapability.MUTATE_SKILLS),
            member("professions.forgetSkill", api -> declared(ProfessionsApi.class, "forgetSkill", Entity.class,
                    ResourceLocation.class, boolean.class, ResourceLocation.class), TownsteadCapability.MUTATE_SKILLS),
            member("social.dispatchTaskTransition", api -> declared(SocialApi.class, "dispatchTaskTransition",
                    ServerLevel.class, LivingEntity.class, ResourceLocation.class, String.class),
                    TownsteadCapability.DISPATCH_REACTION),

            // ---- Townstead 0.8 api.v1 (1.8.2) ----------------------------------------------------------
            member("settings", ApiCapabilityProbe::settingsImplemented, TownsteadCapability.READ_SETTINGS),
            member("settings.systems", api -> declared(SettingsApi.class, "systems"), TownsteadCapability.READ_SETTINGS),
            member("settings.systemEnabled", api -> declared(SettingsApi.class, "systemEnabled", String.class),
                    TownsteadCapability.READ_SETTINGS),
            member("settings.flag", api -> declared(SettingsApi.class, "flag", String.class, boolean.class),
                    TownsteadCapability.READ_SETTINGS),
            member("settings.keys", api -> declared(SettingsApi.class, "keys"), TownsteadCapability.READ_SETTINGS),
            member("settings.contentEnabled", api -> declared(SettingsApi.class, "contentEnabled", ResourceLocation.class),
                    TownsteadCapability.READ_SETTINGS),
            member("professions.profession", api -> declared(ProfessionsApi.class, "profession", String.class),
                    TownsteadCapability.READ_CAREERS),
            member("professions.professionIds", api -> declared(ProfessionsApi.class, "professionIds"),
                    TownsteadCapability.READ_CAREERS),
            member("professions.progress", api -> declared(ProfessionsApi.class, "progress", Entity.class, String.class),
                    TownsteadCapability.READ_CAREERS),
            member("professions.career", api -> declared(ProfessionsApi.class, "career", Entity.class),
                    TownsteadCapability.READ_CAREERS),
            member("villagers.needs", api -> declared(VillagersApi.class, "needs", Entity.class),
                    TownsteadCapability.READ_NEED_LEVELS),
            member("work.worksites", api -> declared(WorkApi.class, "worksites", MinecraftServer.class, VillageId.class),
                    TownsteadCapability.READ_WORK),
            member("work.worksite", api -> declared(WorkApi.class, "worksite", MinecraftServer.class, long.class),
                    TownsteadCapability.READ_WORK),
            member("work.orders", api -> declared(WorkApi.class, "orders", MinecraftServer.class, long.class),
                    TownsteadCapability.READ_WORK),
            member("work.countItem", api -> declared(WorkApi.class, "countItem", ServerLevel.class, VillageId.class,
                    ResourceLocation.class), TownsteadCapability.READ_STOCK),
            member("work.countTag", api -> declared(WorkApi.class, "countTag", ServerLevel.class, VillageId.class,
                    ResourceLocation.class), TownsteadCapability.READ_STOCK),
            member("hangouts.visit", api -> declared(HangoutsApi.class, "visit", Entity.class),
                    TownsteadCapability.READ_HANGOUTS),
            member("hangouts.venueIds", api -> declared(HangoutsApi.class, "venueIds"), TownsteadCapability.READ_HANGOUTS),
            member("chronicles.emit", api -> declared(ChroniclesApi.class, "emit", ServerLevel.class, LivingEntity.class,
                    LivingEntity.class, String.class, float.class, Map.class), TownsteadCapability.RECORD_CHRONICLES),
            member("politics", ApiCapabilityProbe::politicsImplemented, TownsteadCapability.READ_POLITICS),
            member("politics.faction", api -> declared(PoliticsApi.class, "faction", MinecraftServer.class, VillageId.class),
                    TownsteadCapability.READ_POLITICS),
            member("politics.governance", api -> declared(PoliticsApi.class, "governance", MinecraftServer.class,
                    ResourceLocation.class), TownsteadCapability.READ_POLITICS),
            member("politics.mayAct", api -> declared(PoliticsApi.class, "mayAct", MinecraftServer.class, UUID.class,
                    ResourceLocation.class, ResourceLocation.class), TownsteadCapability.READ_POLITICS),

            // Event-fed capabilities stand on their event record existing; the subscription itself is made, and
            // its failure reported, when the bridge binds.
            member("event.WorkCompletedEvent", api -> WorkCompletedEvent.class.getRecordComponents() != null,
                    TownsteadCapability.OBSERVE_WORK),
            member("event.ConversationHeldEvent", api -> ConversationHeldEvent.class.getRecordComponents() != null,
                    TownsteadCapability.OBSERVE_CONVERSATIONS),
            member("event.HangoutEndedEvent", api -> HangoutEndedEvent.class.getRecordComponents() != null,
                    TownsteadCapability.READ_HANGOUTS),

            // ---- members whose loss degrades a feature without disabling a capability ---------------------
            member("villagers.record", api -> declared(VillagersApi.class, "record", MinecraftServer.class, UUID.class)),
            member("villages.village", api -> declared(VillagesApi.class, "village", MinecraftServer.class, VillageId.class)));

    private static final Map<String, Set<TownsteadCapability>> BY_NAME;

    static {
        Map<String, Set<TownsteadCapability>> byName = new LinkedHashMap<>();
        for (Member member : MEMBERS) {
            byName.put(member.name(), member.capabilities());
        }
        BY_NAME = Collections.unmodifiableMap(byName);
    }

    private ApiCapabilityProbe() {
    }

    private static Member member(String name, Probe probe, TownsteadCapability... capabilities) {
        Set<TownsteadCapability> set = capabilities.length == 0
                ? Set.of() : Collections.unmodifiableSet(EnumSet.of(capabilities[0], capabilities));
        return new Member(name, set, probe);
    }

    /** Every member, in declaration order. */
    static List<Member> members() {
        return MEMBERS;
    }

    /**
     * The capabilities a member stands under. A member that is not in the table -- an event, a conversion --
     * maps to nothing: its drift is reported but takes no capability with it.
     */
    static Set<TownsteadCapability> dependents(String member) {
        return BY_NAME.getOrDefault(member, Set.of());
    }

    /**
     * Probes every member against the installed API. A capability is bound when every member listed under
     * it is present; one that no member lists cannot be bound here at all.
     */
    static Result probe(TownsteadApiV1 api) {
        EnumSet<TownsteadCapability> listed = EnumSet.noneOf(TownsteadCapability.class);
        EnumSet<TownsteadCapability> broken = EnumSet.noneOf(TownsteadCapability.class);
        List<String> missing = new ArrayList<>();
        for (Member member : MEMBERS) {
            listed.addAll(member.capabilities());
            boolean present;
            try {
                present = member.probe().present(api);
            } catch (Throwable absent) {
                if (absent instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                present = false;
            }
            if (!present) {
                missing.add(member.name());
                broken.addAll(member.capabilities());
            }
        }
        EnumSet<TownsteadCapability> bound = EnumSet.copyOf(listed);
        bound.removeAll(broken);
        return new Result(Collections.unmodifiableSet(bound), List.copyOf(missing));
    }

    /** True when {@code facade} declares {@code name} with exactly these parameter types. */
    private static boolean declared(Class<?> facade, String name, Class<?>... parameters) throws NoSuchMethodException {
        facade.getMethod(name, parameters);
        return true;
    }

    /**
     * True when the installed API implements its settings rather than inheriting the default, which answers
     * "every system is on" for any world and would make every gate below it meaningless.
     */
    private static boolean settingsImplemented(TownsteadApiV1 api) throws NoSuchMethodException {
        Method accessor = api.getClass().getMethod("settings");
        if (accessor.getDeclaringClass() == TownsteadApiV1.class) {
            return false;
        }
        SettingsApi settings = api.settings();
        if (settings == null || settings == SettingsApi.EMPTY) {
            return false;
        }
        return settings.getClass().getMethod("systems").getDeclaringClass() != SettingsApi.class;
    }

    /** As {@link #settingsImplemented}, for the politics facade, whose default answers nothing at all. */
    private static boolean politicsImplemented(TownsteadApiV1 api) throws NoSuchMethodException {
        Method accessor = api.getClass().getMethod("politics");
        if (accessor.getDeclaringClass() == TownsteadApiV1.class) {
            return false;
        }
        PoliticsApi politics = api.politics();
        return politics != null && politics != PoliticsApi.EMPTY;
    }
}
