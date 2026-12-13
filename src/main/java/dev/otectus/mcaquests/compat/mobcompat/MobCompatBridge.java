package dev.otectus.mcaquests.compat.mobcompat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Purely reflection- and tag-isolated integration for {@code mcamobcompat} ({@code MCA: Mob Compatibility}).
 * Recognizes friendly quest-giver proxies without creating static bytecode dependencies.
 */
public final class MobCompatBridge implements CompatProvider {

    public static final String MOD_ID = "mcamobcompat";
    private static final String API_CLASS = "dev.otectus.mcamobcompat.api.MobCompatibilityAPI";
    private static volatile boolean loaded;
    private static volatile boolean apiBound;
    @Nullable
    private static volatile Method characterInfoMethod;

    public record ProxyCharacterInfo(boolean questGiver, boolean civilian, String standing) {
    }

    public static synchronized void init() {
        loaded = ReflectiveEvents.isModLoaded(MOD_ID);
        if (!loaded) {
            return;
        }
        Class<?> apiCls = ReflectiveEvents.classOrNull(API_CLASS);
        characterInfoMethod = ReflectiveEvents.methodOrNull(apiCls, "characterInfo", Entity.class);
        apiBound = characterInfoMethod != null;
        if (apiBound) {
            McaQuests.LOGGER.info("[MCA: Quests] Bound MCA: Mob Compatibility API.");
        }
    }

    public static boolean isProxyEntity(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getTags().contains("mcamobcompat_proxy")) {
            return true;
        }
        return entity.getPersistentData().getBoolean("mcamobcompat:proxy");
    }

    public static boolean isHostileProxy(@Nullable Entity entity) {
        return entity != null && entity.getTags().contains("mcamobcompat_hostile");
    }

    public static Optional<ProxyCharacterInfo> characterInfo(@Nullable Entity entity) {
        if (entity == null || !loaded) {
            return Optional.empty();
        }
        if (characterInfoMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, characterInfoMethod, entity);
            if (raw instanceof Optional<?> opt) {
                raw = opt.orElse(null);
            }
            if (raw != null) {
                boolean qg = ReflectiveEvents.boolProp(raw, "questGiver", false);
                boolean civ = ReflectiveEvents.boolProp(raw, "civilian", true);
                String st = ReflectiveEvents.stringProp(raw, "standing");
                return Optional.of(new ProxyCharacterInfo(qg, civ, st == null ? "neutral" : st));
            }
        }
        if (isProxyEntity(entity)) {
            return Optional.of(new ProxyCharacterInfo(true, !isHostileProxy(entity),
                    isHostileProxy(entity) ? "hostile" : "friendly"));
        }
        return Optional.empty();
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.mcamobcompat.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of(MOD_ID);
    }

    @Override
    public CompatStatus status() {
        if (!loaded && !ReflectiveEvents.isModLoaded(MOD_ID)) {
            return CompatStatus.ABSENT;
        }
        return apiBound ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        boolean present = ReflectiveEvents.isModLoaded(MOD_ID);
        return List.of(
                new CompatCapability("proxy_tags", present, CapabilityEvidence.ADAPTER_CONFIRMED, "proxy entity tags"),
                new CompatCapability("character_api", present && apiBound, CapabilityEvidence.ADAPTER_CONFIRMED,
                        "MobCompatibilityAPI.characterInfo"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
        init();
    }
}
