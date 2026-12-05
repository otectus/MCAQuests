package dev.otectus.mcaquests.support;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The quests this mod actually ships, read from the repository through the real quest codec (1.8.0).
 *
 * <p>For the tests that must exercise the shipped file rather than a copy of it: a test that pastes a
 * corrected definition into itself proves the paste, not the release.
 */
public final class BundledQuests {

    /** The ordinary bundled pack's quest directory. */
    public static final Path QUESTS = TestPaths.of("src/main/resources/data/mcaquests/mcaquests/quests");

    private BundledQuests() {
    }

    /** A file under {@link #QUESTS}, e.g. {@code unemployed/egg_hunt.json}, decoded as the loader decodes it. */
    public static QuestDefinition load(String relative) {
        return parse(QUESTS.resolve(relative), json(QUESTS.resolve(relative)));
    }

    /** A quest file anywhere in the repository, by repository-relative path. */
    public static QuestDefinition loadPath(String repositoryRelative) {
        Path file = TestPaths.of(repositoryRelative);
        return parse(file, json(file));
    }

    public static QuestDefinition parse(Path file, JsonElement json) {
        DataResult<QuestDefinition> result = QuestDefinition.CODEC.parse(JsonOps.INSTANCE, json);
        return result.result().orElseThrow(() -> new AssertionError(file + " did not parse: "
                + result.error().map(error -> error.message()).orElse("?")));
    }

    public static JsonObject json(Path file) {
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + file, e);
        }
    }

    /**
     * A server player with nothing but a real inventory. No world is reached by a consumed delivery,
     * so the turn-in transaction and the objectives' carried counts can run against it.
     */
    public static ServerPlayer inventoryOnlyPlayer() {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field access = unsafeType.getDeclaredField("theUnsafe");
            access.setAccessible(true);
            ServerPlayer player = (ServerPlayer) unsafeType.getMethod("allocateInstance", Class.class)
                    .invoke(access.get(null), ServerPlayer.class);
            Field inventory = Player.class.getDeclaredField("inventory");
            inventory.setAccessible(true);
            inventory.set(player, new Inventory(player));
            return player;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not build a test player", e);
        }
    }
}
