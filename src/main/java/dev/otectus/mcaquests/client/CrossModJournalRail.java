package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * Unified cross-mod top-rail switcher when companion journals (MCA: Conversations 2.0.0) are
 * resolvable on this client. Strictly reflection-only.
 */
public final class CrossModJournalRail {

    public static final int COMPACT_ICON_WIDTH = 22;

    private static final String[] CONVERSATIONS_SCREENS = {
            "dev.otectus.mcaconversations.client.journal.SocialJournalScreen"
    };

    private CrossModJournalRail() {
    }

    public static boolean hasCompanionJournal() {
        return ModList.get().isLoaded("mcaconversations") && resolveConversationsScreenClass() != null;
    }

    public static int preferredWidth(@Nullable Font font, boolean cinematic, int height) {
        Component label = Component.translatable("mcaquests.ui.rail.social_journal");
        if (cinematic) {
            return Math.max(64, CinematicButton.requiredWidth(font, label, height, true));
        }
        int textW = font == null ? 64 : font.width(label);
        return Math.max(64, textW + 14);
    }

    /** Adds the cross-mod Social Journal switcher button next to the 4 Quest Book tabs when available. */
    public static void attachSwitcherIfPresent(McaQuestsScreen screen, int x, int y) {
        if (screen == null || !hasCompanionJournal()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        boolean cinematic = GuiTheme.isCinematic();
        int height = cinematic ? 20 : 16;
        int width = preferredWidth(font, cinematic, height);
        attachSwitcherIfPresent(screen, x, y, width, height, false);
    }

    /** Adds the cross-mod switcher at exact solver-computed bounds, collapsing to icon-only only on tight viewports. */
    public static void attachSwitcherIfPresent(
            McaQuestsScreen screen, int x, int y, int width, int height, boolean iconOnly) {
        if (screen == null || !hasCompanionJournal()) {
            return;
        }
        Component label = Component.translatable("mcaquests.ui.rail.social_journal");
        Component tip = iconOnly
                ? label.copy().append(Component.literal(" — "))
                        .append(Component.translatable("mcaquests.ui.rail.switch_tooltip"))
                : Component.translatable("mcaquests.ui.rail.switch_tooltip");
        if (GuiTheme.isCinematic()) {
            CinematicButton btn = CinematicButton.create(label, b -> tryOpenCompanionJournal(true))
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CONVERSATIONS)
                    .iconOnly(iconOnly)
                    .bounds(x, y, width, height)
                    .tooltip(tip)
                    .build();
            screen.addRailButton(btn);
            return;
        }
        McaButton btn = McaButton.create(label, b -> tryOpenCompanionJournal(true))
                .style(McaButton.Style.COMPACT)
                .bounds(x, y, width, height)
                .tooltip(tip)
                .build();
        screen.addRailButton(btn);
    }

    public static boolean tryOpenCompanionJournal(boolean preferConversations) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        if (preferConversations) {
            Screen s = instantiateConversationsScreen();
            if (s != null) {
                mc.setScreen(s);
                return true;
            }
        }
        mc.player.displayClientMessage(Component.translatable("mcaquests.ui.rail.companion_unavailable"), true);
        return false;
    }

    @Nullable
    private static Class<?> resolveConversationsScreenClass() {
        for (String name : CONVERSATIONS_SCREENS) {
            try {
                Class<?> cls = Class.forName(name, false, CrossModJournalRail.class.getClassLoader());
                if (Screen.class.isAssignableFrom(cls)) {
                    return cls;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    @Nullable
    private static Screen instantiateConversationsScreen() {
        Class<?> cls = resolveConversationsScreenClass();
        if (cls == null) {
            return null;
        }
        try {
            try {
                Method open = cls.getMethod("open");
                Object res = open.invoke(null);
                if (res instanceof Screen s) {
                    return s;
                }
            } catch (NoSuchMethodException ignored) {
            }
            try {
                return (Screen) cls.getDeclaredConstructor(int.class).newInstance(0);
            } catch (NoSuchMethodException ignored) {
            }
            return (Screen) cls.getDeclaredConstructor().newInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
