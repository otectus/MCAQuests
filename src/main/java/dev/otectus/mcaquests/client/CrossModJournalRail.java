package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import net.minecraft.client.Minecraft;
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

    private static final String[] CONVERSATIONS_SCREENS = {
            "dev.otectus.mcaconversations.client.journal.SocialJournalScreen"
    };

    private CrossModJournalRail() {
    }

    public static boolean hasCompanionJournal() {
        return ModList.get().isLoaded("mcaconversations") && resolveConversationsScreenClass() != null;
    }

    /** Adds the cross-mod Social Journal switcher button next to the 4 Quest Book tabs when available. */
    public static void attachSwitcherIfPresent(McaQuestsScreen screen, int x, int y) {
        if (screen == null || !hasCompanionJournal()) {
            return;
        }
        Component label = Component.translatable("mcaquests.ui.rail.social_journal");
        int width = Math.min(104, Math.max(64, Minecraft.getInstance().font.width(label) + 22));
        if (GuiTheme.isCinematic()) {
            CinematicButton btn = CinematicButton.create(label, b -> tryOpenCompanionJournal(true))
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CONVERSATIONS)
                    .bounds(x, y, width, 18)
                    .tooltip(Component.translatable("mcaquests.ui.rail.switch_tooltip"))
                    .build();
            screen.addRailButton(btn);
            return;
        }
        McaButton btn = McaButton.create(label, b -> tryOpenCompanionJournal(true))
                .style(McaButton.Style.COMPACT)
                .bounds(x, y, width, 16)
                .tooltip(Component.translatable("mcaquests.ui.rail.switch_tooltip"))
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
