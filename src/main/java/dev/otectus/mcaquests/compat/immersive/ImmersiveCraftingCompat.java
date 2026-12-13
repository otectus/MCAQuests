package dev.otectus.mcaquests.compat.immersive;

import dev.otectus.mcaquests.McaQuests;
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
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Reflection-isolated integration for the Immersive crafting ecosystem
 * ({@code immersive_smithing}, {@code immersive_tanning}, {@code immersive_jewelry},
 * {@code immersive_enchanting}, {@code immersive_brewing}, {@code immersive_wool}).
 */
public final class ImmersiveCraftingCompat implements CompatProvider {

    public static final String GROUP_ID = "immersive_crafting";
    private static volatile boolean initialized;
    private static volatile int boundEvents;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        int count = 0;

        if (ReflectiveEvents.isModLoaded("immersive_smithing")) {
            if (subscribeProfessionCraft("immersive_smithing",
                    "com.otectus.immersivesmithing.api.event.ItemSmithedEvent", "smithing")) count++;
        }
        if (ReflectiveEvents.isModLoaded("immersive_tanning")) {
            if (subscribeProfessionCraft("immersive_tanning",
                    "com.otectus.immersivetanning.api.event.HideFleshedEvent", "tanning_hide")) count++;
            if (subscribeProfessionCraft("immersive_tanning",
                    "com.otectus.immersivetanning.api.event.LeatherworkStitchedEvent", "tanning_stitch")) count++;
        }
        if (ReflectiveEvents.isModLoaded("immersive_jewelry")) {
            if (subscribeProfessionCraft("immersive_jewelry",
                    "com.otectus.immersivejewelry.api.event.GemCutEvent", "gem_cutting")) count++;
            if (subscribeProfessionCraft("immersive_jewelry",
                    "com.otectus.immersivejewelry.api.event.JewelryCraftedEvent", "jewelry_craft")) count++;
            if (subscribeProfessionCraft("immersive_jewelry",
                    "com.otectus.immersivejewelry.api.event.JewelryReworkedEvent", "jewelry_rework")) count++;
        }
        if (ReflectiveEvents.isModLoaded("immersive_enchanting")) {
            if (subscribeProfessionCraft("immersive_enchanting",
                    "com.otectus.immersiveenchanting.api.event.RitualResultEvent$Post", "enchant_ritual")) count++;
        }
        if (ReflectiveEvents.isModLoaded("immersive_brewing")) {
            if (subscribeProfessionCraft("immersive_brewing",
                    "com.otectus.immersivebrewing.api.event.BrewResultEvent$Post", "brewing")) count++;
            if (subscribeProfessionCraft("immersive_brewing",
                    "com.otectus.immersivebrewing.api.event.BatchRefinedEvent", "brewing_refine")) count++;
        }
        if (ReflectiveEvents.isModLoaded("immersive_wool")) {
            if (subscribeProfessionCraft("immersive_wool",
                    "com.otectus.immersivewool.api.WoolSpunEvent", "wool_spun")) count++;
            if (subscribeProfessionCraft("immersive_wool",
                    "com.otectus.immersivewool.api.TextileWovenEvent", "textile_woven")) count++;
        }

        boundEvents = count;
        if (count > 0) {
            McaQuests.LOGGER.info("[MCA: Quests] Wired {} Immersive crafting reflection listeners.", count);
        }
    }

    private static boolean subscribeProfessionCraft(String modId, String dottedEventCls, String craftTag) {
        return ReflectiveEvents.subscribeReflective(dottedEventCls, ev -> {
            // Skip practice crafts (e.g. Immersive Wool practice runs) so quests/stories cannot be cheesed.
            if (ReflectiveEvents.boolProp(ev, "practice", false)
                    || ReflectiveEvents.boolProp(ev, "isPractice", false)) {
                return;
            }
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) return;
            Object playerObj = ReflectiveEvents.callNoArg(ev, "getEntity");
            if (playerObj == null) playerObj = ReflectiveEvents.callNoArg(ev, "getPlayer");
            if (playerObj == null) playerObj = ReflectiveEvents.callNoArg(ev, "player");
            if (playerObj instanceof ServerPlayer sp) {
                ReflectiveEvents.publishNarrative(server,
                        NarrativeEventTypes.PROFESSION_MILESTONE.id(),
                        modId, true, sp.level().dimension().location(), OptionalInt.empty(),
                        List.of(), List.of(sp.getUUID()),
                        Map.of("craft", craftTag),
                        modId + ":" + craftTag + ":" + sp.getUUID() + ":" + (server.overworld().getGameTime() / 20L));
                return;
            }
            UUID actorUuid = ReflectiveEvents.uuidProp(ev, "finisher");
            if (actorUuid == null) actorUuid = ReflectiveEvents.uuidProp(ev, "starter");
            if (actorUuid != null) {
                ServerPlayer online = server.getPlayerList().getPlayer(actorUuid);
                var dim = online != null ? online.level().dimension().location() : Level.OVERWORLD.location();
                ReflectiveEvents.publishNarrative(server,
                        NarrativeEventTypes.PROFESSION_MILESTONE.id(),
                        modId, true, dim, OptionalInt.empty(),
                        List.of(), List.of(actorUuid),
                        Map.of("craft", craftTag),
                        modId + ":" + craftTag + ":" + actorUuid + ":" + (server.overworld().getGameTime() / 20L));
            }
        });
    }

    @Override
    public String id() {
        return GROUP_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.immersive_crafting.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of("immersive_smithing", "immersive_tanning", "immersive_jewelry",
                "immersive_enchanting", "immersive_brewing", "immersive_wool");
    }

    @Override
    public CompatStatus status() {
        boolean anyLoaded = namespaces().stream().anyMatch(ReflectiveEvents::isModLoaded);
        if (!anyLoaded) return CompatStatus.ABSENT;
        return boundEvents > 0 ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        return List.of(
                new CompatCapability("smithing", ReflectiveEvents.isModLoaded("immersive_smithing"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_smithing NBT & events"),
                new CompatCapability("tanning", ReflectiveEvents.isModLoaded("immersive_tanning"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_tanning NBT & events"),
                new CompatCapability("jewelry", ReflectiveEvents.isModLoaded("immersive_jewelry"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_jewelry NBT & events"),
                new CompatCapability("enchantment", ReflectiveEvents.isModLoaded("immersive_enchanting"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_enchanting RitualResultEvent"),
                new CompatCapability("brewing", ReflectiveEvents.isModLoaded("immersive_brewing"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_brewing NBT & events"),
                new CompatCapability("wool", ReflectiveEvents.isModLoaded("immersive_wool"),
                        CapabilityEvidence.ADAPTER_CONFIRMED, "immersive_wool NBT & events"));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }
}
