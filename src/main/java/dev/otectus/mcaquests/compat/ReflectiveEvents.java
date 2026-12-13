package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Shared dotted-name reflection helper and Forge EventBus adapter used by all optional 2.0.0
 * companion bridges so zero unvendored mod types ever enter class bytecode.
 */
public final class ReflectiveEvents {

    private static final Map<String, Class<?>> CLASS_CACHE = new ConcurrentHashMap<>();

    private ReflectiveEvents() {
    }

    public static boolean isModLoaded(String modId) {
        if (modId == null || modId.isBlank()) {
            return false;
        }
        net.minecraftforge.fml.ModList list = net.minecraftforge.fml.ModList.get();
        return list != null && list.isLoaded(modId);
    }

    @Nullable
    public static Class<?> classOrNull(String dottedName) {
        if (dottedName == null || dottedName.isBlank()) {
            return null;
        }
        Class<?> cached = CLASS_CACHE.get(dottedName);
        if (cached != null) {
            return cached;
        }
        try {
            Class<?> resolved = Class.forName(dottedName, false, ReflectiveEvents.class.getClassLoader());
            CLASS_CACHE.put(dottedName, resolved);
            return resolved;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static Method methodOrNull(@Nullable Class<?> owner, String name, Class<?>... paramTypes) {
        if (owner == null || name == null) {
            return null;
        }
        try {
            Method m = owner.getMethod(name, paramTypes);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static Method noArgMethodOrNull(@Nullable Object target, String name) {
        return target == null ? null : methodOrNull(target.getClass(), name);
    }

    @Nullable
    public static Object invoke(@Nullable Object target, @Nullable Method method, Object... args) {
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(target, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static Object callNoArg(@Nullable Object target, String methodName) {
        if (target == null) {
            return null;
        }
        Method m = methodOrNull(target.getClass(), methodName);
        return invoke(target, m);
    }

    @Nullable
    public static String stringProp(@Nullable Object target, String methodName) {
        Object val = callNoArg(target, methodName);
        return val != null ? val.toString() : null;
    }

    @Nullable
    public static UUID uuidProp(@Nullable Object target, String methodName) {
        Object val = callNoArg(target, methodName);
        if (val instanceof UUID u) {
            return u;
        }
        if (val instanceof java.util.Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID u) {
            return u;
        }
        return null;
    }

    public static int intProp(@Nullable Object target, String methodName, int fallback) {
        Object val = callNoArg(target, methodName);
        if (val instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }

    public static boolean boolProp(@Nullable Object target, String methodName, boolean fallback) {
        Object val = callNoArg(target, methodName);
        if (val instanceof Boolean b) {
            return b;
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    public static <T extends Event> boolean subscribeReflective(String dottedEventClass, Consumer<Object> handler) {
        Class<?> raw = classOrNull(dottedEventClass);
        if (raw == null || !Event.class.isAssignableFrom(raw)) {
            return false;
        }
        try {
            Class<T> eventClass = (Class<T>) raw.asSubclass(Event.class);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, eventClass, handler::accept);
            return true;
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Could not subscribe reflectively to {}", dottedEventClass, t);
            return false;
        }
    }

    public static void publishNarrative(@Nullable MinecraftServer server,
                                        ResourceLocation typeId,
                                        String sourceModId,
                                        boolean authoritative,
                                        @Nullable ResourceLocation dimension,
                                        OptionalInt settlementId,
                                        List<UUID> actorNpcs,
                                        List<UUID> subjectPlayers,
                                        Map<String, String> payload,
                                        String dedupeKey) {
        if (server == null) {
            return;
        }
        ResourceLocation dim = dimension != null ? dimension : Level.OVERWORLD.location();
        long now = server.overworld().getGameTime();
        NarrativeEvent.Builder b = NarrativeEvent.builder(typeId)
                .sourceModId(sourceModId)
                .authoritative(authoritative)
                .gameTime(now)
                .dimension(dim)
                .settlementId(settlementId)
                .dedupeKey(dedupeKey);
        if (actorNpcs != null) {
            actorNpcs.forEach(b::addNpc);
        }
        if (subjectPlayers != null) {
            subjectPlayers.forEach(b::addPlayer);
        }
        if (payload != null) {
            payload.forEach(b::put);
        }
        NarrativeEventBus.publish(server, b.build());
    }
}
