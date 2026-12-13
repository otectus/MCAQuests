package dev.otectus.mcaquests.compat.runic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Purely reflection-isolated bridge for {@code runicskills} ({@code Runic Skills}).
 */
public final class RunicSkillsCompat implements CompatProvider, ProfessionSkillProvider {

    public static final String MOD_ID = "runicskills";
    private static final String CAP_CLS = "com.otectus.runicskills.common.capability.SkillCapability";
    private static final String PROG_CLS = "com.otectus.runicskills.common.progression.ProgressionService";
    private static final String REG_CLS = "com.otectus.runicskills.registry.RegistrySkills";
    private static final String EVENT_LEVEL_UP = "com.otectus.runicskills.event.SkillLevelUpEvent";
    private static final String EVENT_TITLE = "com.otectus.runicskills.event.TitleEarnedEvent";

    private static volatile boolean initialized;
    private static volatile boolean loaded;
    private static volatile boolean apiBound;
    @Nullable private static volatile Method capGetMethod;
    @Nullable private static volatile Method regGetSkillMethod;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        loaded = ReflectiveEvents.isModLoaded(MOD_ID);
        if (!loaded) {
            return;
        }
        Class<?> capCls = ReflectiveEvents.classOrNull(CAP_CLS);
        Class<?> regCls = ReflectiveEvents.classOrNull(REG_CLS);
        capGetMethod = ReflectiveEvents.methodOrNull(capCls, "get", Player.class);
        regGetSkillMethod = ReflectiveEvents.methodOrNull(regCls, "getSkill", String.class);
        apiBound = capGetMethod != null && regGetSkillMethod != null;
        if (apiBound) {
            IntegrationContracts.registerSkillProvider(new RunicSkillsCompat());
            ReflectiveEvents.subscribeReflective(EVENT_LEVEL_UP, ev -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) return;
                Object pObj = ReflectiveEvents.callNoArg(ev, "getEntity");
                if (pObj == null) pObj = ReflectiveEvents.callNoArg(ev, "getPlayer");
                if (pObj instanceof ServerPlayer sp) {
                    String skill = String.valueOf(ReflectiveEvents.callNoArg(ev, "getSkill"));
                    ReflectiveEvents.publishNarrative(server,
                            NarrativeEventTypes.PROFESSION_MILESTONE.id(),
                            MOD_ID, true, sp.level().dimension().location(), OptionalInt.empty(),
                            List.of(), List.of(sp.getUUID()),
                            Map.of("skill", skill),
                            "runic_skill:" + sp.getUUID() + ":" + skill + ":" + (server.overworld().getGameTime() / 20L));
                }
            });
            ReflectiveEvents.subscribeReflective(EVENT_TITLE, ev -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) return;
                Object pObj = ReflectiveEvents.callNoArg(ev, "getEntity");
                if (pObj == null) pObj = ReflectiveEvents.callNoArg(ev, "getPlayer");
                if (pObj instanceof ServerPlayer sp) {
                    ReflectiveEvents.publishNarrative(server,
                            NarrativeEventTypes.PROFESSION_MILESTONE.id(),
                            MOD_ID, true, sp.level().dimension().location(), OptionalInt.empty(),
                            List.of(), List.of(sp.getUUID()),
                            Map.of("title", String.valueOf(ReflectiveEvents.callNoArg(ev, "getTitle"))),
                            "runic_title:" + sp.getUUID() + ":" + (server.overworld().getGameTime() / 20L));
                }
            });
            McaQuests.LOGGER.info("[MCA: Quests] Bound Runic Skills reflection bridge.");
        }
    }

    @Override
    public String providerId() {
        return MOD_ID;
    }

    @Override
    public OptionalInt getSkillLevel(ServerPlayer player, String skillId) {
        if (!loaded || !apiBound || player == null || skillId == null || skillId.isBlank()) {
            return OptionalInt.empty();
        }
        try {
            Object skill = regGetSkillMethod.invoke(null, skillId);
            Object capOpt = capGetMethod.invoke(null, player);
            Object cap = capOpt;
            if (capOpt instanceof Optional<?> opt) {
                cap = opt.orElse(null);
            } else if (capOpt != null) {
                Method resolve = ReflectiveEvents.methodOrNull(capOpt.getClass(), "resolve");
                if (resolve != null) {
                    Object res = resolve.invoke(capOpt);
                    if (res instanceof Optional<?> opt) cap = opt.orElse(null);
                }
            }
            if (cap != null) {
                if (skill != null) {
                    Method getLevel = ReflectiveEvents.methodOrNull(cap.getClass(), "getSkillLevel", skill.getClass());
                    if (getLevel == null) {
                        for (Method m : cap.getClass().getMethods()) {
                            if (("getSkillLevel".equals(m.getName()) || "getLevel".equals(m.getName()))
                                    && m.getParameterCount() == 1
                                    && m.getParameterTypes()[0].isAssignableFrom(skill.getClass())) {
                                getLevel = m;
                                break;
                            }
                        }
                    }
                    if (getLevel != null) {
                        Object lvl = getLevel.invoke(cap, skill);
                        if (lvl instanceof Number n) {
                            return OptionalInt.of(n.intValue());
                        }
                    }
                }
                Method byString = ReflectiveEvents.methodOrNull(cap.getClass(), "getSkillLevel", String.class);
                if (byString != null) {
                    Object lvl = byString.invoke(cap, skillId);
                    if (lvl instanceof Number n) {
                        return OptionalInt.of(n.intValue());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return OptionalInt.empty();
    }

    @Override
    public boolean grantSkillXpOrLevels(ServerPlayer player, String skillId, int delta) {
        if (!loaded || !apiBound || player == null || delta <= 0 || skillId == null || skillId.startsWith("divine_favor:")) {
            return false;
        }
        try {
            Object skill = regGetSkillMethod.invoke(null, skillId);
            Class<?> progCls = ReflectiveEvents.classOrNull(PROG_CLS);
            if (skill == null || progCls == null) return false;
            for (Method m : progCls.getMethods()) {
                if ("addSkillLevels".equals(m.getName()) && m.getParameterCount() >= 3) {
                    Object[] args = new Object[m.getParameterCount()];
                    args[0] = player;
                    args[1] = skill;
                    args[2] = delta;
                    if (m.getParameterCount() == 4) {
                        Class<?> causeCls = m.getParameterTypes()[3];
                        Object[] constants = causeCls.getEnumConstants();
                        if (constants != null && constants.length > 0) {
                            Object picked = constants[0];
                            for (Object c : constants) {
                                if ("COMMAND".equals(String.valueOf(c)) || "API".equals(String.valueOf(c))) {
                                    picked = c;
                                    break;
                                }
                            }
                            args[3] = picked;
                        }
                    }
                    m.invoke(null, args);
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.runicskills.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of(MOD_ID);
    }

    @Override
    public CompatStatus status() {
        if (!ReflectiveEvents.isModLoaded(MOD_ID)) return CompatStatus.ABSENT;
        return apiBound ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        boolean present = ReflectiveEvents.isModLoaded(MOD_ID);
        return List.of(new CompatCapability("skills", present && apiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED, "SkillCapability + ProgressionService"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
        loaded = ReflectiveEvents.isModLoaded(MOD_ID);
    }
}
