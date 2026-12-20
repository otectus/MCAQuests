package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.OpenQuestMenuC2SPacket;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure reflection seam integrating {@code MCA: Quests} with {@code MCA: Conversations} when both are
 * installed, without creating any compile-time or bytecode dependency.
 */
public final class ConversationsUiBridge {

    private static final String MOD_ID = "mcaconversations";
    private static final String API_CLASS = "dev.otectus.mcaconversations.api.v1.McaConversationsApi";
    private static final String SPI_CLASS = "dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi";
    private static final String HEADER_SPEC_CLASS =
            "dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec";
    private static final String CHOICE_MESSAGES_CLASS =
            "dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages";

    private static final String CHOICE_CONTROLLER_CLASS =
            "dev.otectus.mcaconversations.client.dialogue.ClientChoiceController";
    private static final String QUEST_CINEMATIC_BRIDGE_CLASS =
            "dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge";
    private static final ResourceLocation EXT_ID =
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "cinematic_bridge");
    private static final ResourceLocation HEADER_OPEN_QUESTS =
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "open_quests");

    private static boolean registered;
    private static WeakReference<Screen> capturedScreen = new WeakReference<>(null);
    @Nullable
    private static UUID capturedVillagerId;

    private ConversationsUiBridge() {
    }

    public static boolean isConversationsLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    /** Registers our header shortcut with {@code MCA: Conversations}'s CINEMATIC extension SPI. */
    public static synchronized void register() {
        if (registered || !isConversationsLoaded()) {
            return;
        }
        registered = true;
        try {
            ClassLoader cl = ConversationsUiBridge.class.getClassLoader();
            Class<?> apiCls = Class.forName(API_CLASS, false, cl);
            Class<?> spiCls = Class.forName(SPI_CLASS, false, cl);
            Class<?> headerSpecCls = Class.forName(HEADER_SPEC_CLASS, false, cl);
            Constructor<?> sizedCtor = findHeaderSpecCtor(headerSpecCls,
                    ResourceLocation.class, Component.class, ResourceLocation.class,
                    int.class, int.class, int.class, int.class, int.class, int.class, boolean.class, int.class);
            Constructor<?> legacyCtor = findHeaderSpecCtor(headerSpecCls,
                    ResourceLocation.class, Component.class, ResourceLocation.class,
                    int.class, int.class, int.class, int.class, boolean.class, int.class);
            if (sizedCtor == null && legacyCtor == null) {
                return;
            }

            Object registry = apiCls.getMethod("extensions").invoke(null);
            if (registry == null) {
                return;
            }
            Object provider = Proxy.newProxyInstance(cl, new Class<?>[]{spiCls}, (proxy, method, args) ->
                    handleSpiInvocation(proxy, method.getName(), args, sizedCtor, legacyCtor));
            registry.getClass().getMethod("registerCinematicGuiExtension", spiCls).invoke(registry, provider);
        } catch (Throwable t) {
            dev.otectus.mcaquests.compat.CompatRegistry.get().reportFailureOnce(
                    MOD_ID, dev.otectus.mcaquests.compat.CompatRegistry.loadedModVersion(MOD_ID),
                    "optional MCA: Conversations UI bridge inactive: " + t.getClass().getSimpleName(), t);
        }
    }

    @Nullable
    private static Constructor<?> findHeaderSpecCtor(Class<?> cls, Class<?>... params) {
        try {
            return cls.getConstructor(params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Object handleSpiInvocation(Object proxy, String name, @Nullable Object[] args,
                                              @Nullable Constructor<?> sizedCtor,
                                              @Nullable Constructor<?> legacyCtor)
            throws Exception {
        return switch (name) {
            case "id" -> EXT_ID;
            case "categories", "options", "notifications" -> List.of();
            case "supplementalPanelLines" -> Optional.empty();
            case "invokeOption" -> false;
            case "headerActions" -> buildHeaderActions(
                    args != null && args.length > 0 ? args[0] : null, sizedCtor, legacyCtor);
            case "invokeHeaderAction" -> args != null && args.length >= 2
                    && invokeHeaderAction(args[0], args[1]);
            case "equals" -> args != null && args.length == 1 && proxy == args[0];
            case "hashCode" -> EXT_ID.hashCode();
            case "toString" -> "McaQuestsCinematicExtension[" + EXT_ID + "]";
            default -> null;
        };
    }

    private static List<Object> buildHeaderActions(@Nullable Object ctx,
                                                   @Nullable Constructor<?> sizedCtor,
                                                   @Nullable Constructor<?> legacyCtor) {
        UUID villagerId = extractVillagerId(ctx);
        if (villagerId == null) {
            return List.of();
        }
        boolean hasReady = false;
        boolean hasActive = false;
        for (QuestLogEntry entry : ClientQuestData.active()) {
            if (villagerId.equals(entry.villagerUuid())) {
                hasActive = true;
                if (entry.ready()) {
                    hasReady = true;
                    break;
                }
            }
        }
        String tooltipKey = hasReady
                ? "mcaquests.gui.cinematic.conversations.subtitle_ready"
                : hasActive
                ? "mcaquests.gui.cinematic.conversations.subtitle_active"
                : "mcaquests.gui.cinematic.conversations.view_quests";
        try {
            Object spec;
            if (sizedCtor != null) {
                spec = sizedCtor.newInstance(
                        HEADER_OPEN_QUESTS,
                        Component.translatable(tooltipKey),
                        CinematicTextures.TEX_ICONS,
                        0, 0,
                        CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE,
                        hasReady || hasActive,
                        20);
            } else if (legacyCtor != null) {
                int virtualAtlasSize = CinematicTextures.ICON_ATLAS_SIZE * 16 / CinematicTextures.ICON_SIZE;
                spec = legacyCtor.newInstance(
                        HEADER_OPEN_QUESTS,
                        Component.translatable(tooltipKey),
                        CinematicTextures.TEX_ICONS,
                        0, 0,
                        virtualAtlasSize, virtualAtlasSize,
                        hasReady || hasActive,
                        20);
            } else {
                return List.of();
            }
            return List.of(spec);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static boolean invokeHeaderAction(@Nullable Object actionId, @Nullable Object ctx) {
        if (!HEADER_OPEN_QUESTS.equals(actionId)) {
            return false;
        }
        UUID villagerId = extractVillagerId(ctx);
        if (villagerId == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        captureReturnScreen(mc.screen, villagerId);
        cancelPendingQuestCapture(villagerId);
        PacketDistributor.sendToServer(new OpenQuestMenuC2SPacket(villagerId));
        return true;
    }

    @Nullable
    private static UUID extractVillagerId(@Nullable Object ctx) {
        if (ctx == null) {
            return null;
        }
        try {
            Object res = ctx.getClass().getMethod("villagerId").invoke(ctx);
            return res instanceof UUID uuid ? uuid : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Returns true when {@code screen} is currently an active MCA: Conversations dialogue screen. */
    public static boolean isConversationsScreen(@Nullable Screen screen) {
        if (screen == null || !isConversationsLoaded()) {
            return false;
        }
        try {
            Class<?> cls = Class.forName(CHOICE_MESSAGES_CLASS, false,
                    ConversationsUiBridge.class.getClassLoader());
            Method check = cls.getMethod("isOwnedDialogueScreen", Object.class);
            Object res = check.invoke(null, screen);
            return Boolean.TRUE.equals(res);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Remembers the caller's MCA / Conversations screen so closing Quests can return cleanly. */
    public static void captureReturnScreen(@Nullable Screen screen, @Nullable UUID villagerId) {
        if (screen == null || villagerId == null || !GuiTheme.returnToConversation()) {
            return;
        }
        if (McaScreenButtons.isMcaInteractScreen(screen) || isConversationsScreen(screen)) {
            capturedScreen = new WeakReference<>(screen);
            capturedVillagerId = villagerId;
        }
    }

    /**
     * Returns and clears the remembered conversation screen for {@code villagerId} if configuration
     * allows returning and the villager is still live nearby.
     */
    @Nullable
    public static Screen consumeReturnScreen(@Nullable UUID villagerId) {
        Screen remembered = capturedScreen.get();
        UUID target = capturedVillagerId;
        capturedScreen.clear();
        capturedVillagerId = null;
        if (!shouldRestoreReturnScreen(remembered, target, villagerId,
                GuiTheme.returnToConversation(), isVillagerLive(villagerId))) {
            return null;
        }
        return remembered;
    }

    /** Pure return-screen validation so closed, GC'd, or mismatched screens are never restored. */
    public static boolean shouldRestoreReturnScreen(@Nullable Object rememberedScreen,
                                                    @Nullable UUID rememberedVillager,
                                                    @Nullable UUID requestedVillager,
                                                    boolean returnEnabled,
                                                    boolean villagerLive) {
        return rememberedScreen != null && rememberedVillager != null
                && rememberedVillager.equals(requestedVillager)
                && returnEnabled && villagerLive;
    }

    public static void clearReturnScreen() {
        capturedScreen.clear();
        capturedVillagerId = null;
    }

    public static boolean isVillagerLive(@Nullable UUID villagerId) {
        if (villagerId == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (villagerId.equals(entity.getUUID()) && entity.isAlive()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Re-claims dialogue ownership ONLY after {@code mc.setScreen(parent)} has restored the MCA /
     * Conversations screen. Never invoke {@code screenOpened} with {@code QuestMenuScreen}.
     */
    public static void reclaimDialogueScreen(@Nullable Screen restoredParent, @Nullable UUID villagerId) {
        if (restoredParent == null || villagerId == null || !isConversationsLoaded()) {
            return;
        }
        try {
            Class<?> cls = Class.forName(CHOICE_MESSAGES_CLASS, false,
                    ConversationsUiBridge.class.getClassLoader());
            cls.getMethod("screenOpened", Object.class, UUID.class).invoke(null, restoredParent, villagerId);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed to reclaim dialogue ownership on return", t);
        }
    }

    /**
     * Registers a Quests child screen as parked over an active MCA: Conversations dialogue so the
     * presence heartbeat stays alive while browsing quests or projects. No-op when absent.
     */
    public static void registerChildScreen(@Nullable Screen child, @Nullable UUID villagerId) {
        if (child == null || villagerId == null || !isConversationsLoaded()) {
            return;
        }
        try {
            Class<?> cls = Class.forName(CHOICE_MESSAGES_CLASS, false,
                    ConversationsUiBridge.class.getClassLoader());
            cls.getMethod("registerChildScreen", Object.class, UUID.class).invoke(null, child, villagerId);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed to register child screen", t);
        }
    }

    /** Clears a previously registered Quests child screen from MCA: Conversations. */
    public static void unregisterChildScreen(@Nullable Screen child) {
        if (!isConversationsLoaded()) {
            return;
        }
        try {
            Class<?> cls = Class.forName(CHOICE_MESSAGES_CLASS, false,
                    ConversationsUiBridge.class.getClassLoader());
            cls.getMethod("unregisterChildScreen", Object.class).invoke(null, child);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed to unregister child screen", t);
        }
    }

    /** Clears any discarded cinematic quest-capture guard before an explicit Quests menu request. */
    public static void cancelPendingQuestCapture(@Nullable UUID villagerId) {
        if (!isConversationsLoaded()) {
            return;
        }
        try {
            Class<?> cls = Class.forName(QUEST_CINEMATIC_BRIDGE_CLASS, false,
                    ConversationsUiBridge.class.getClassLoader());
            cls.getMethod("cancelPendingCapture", UUID.class).invoke(null, villagerId);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed to cancel pending quest capture", t);
        }
    }

    /** Closes an active conversation that is no longer being returned to (e.g., return-to-talk off). */
    public static void closeParkedConversation(@Nullable Screen parkedParent) {
        if (!isConversationsLoaded()) {
            return;
        }
        try {
            ClassLoader cl = ConversationsUiBridge.class.getClassLoader();
            Class<?> ctrl = Class.forName(CHOICE_CONTROLLER_CLASS, false, cl);
            ctrl.getMethod("closeConversation").invoke(null);
            if (parkedParent != null) {
                Class<?> msgs = Class.forName(CHOICE_MESSAGES_CLASS, false, cl);
                msgs.getMethod("screenClosed", Object.class).invoke(null, parkedParent);
            }
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed to close parked conversation", t);
        }
    }
}
