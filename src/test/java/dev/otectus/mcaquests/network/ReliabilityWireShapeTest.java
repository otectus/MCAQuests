package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.project.scope.ScopeGeometry;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The protocol-19 shapes (1.8.1) round-trip exactly and stay bounded. */
class ReliabilityWireShapeTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static RegistryFriendlyByteBuf buffer() {
        return TestRegistries.buffer();
    }

    @Test
    @DisplayName("the protocol is 21")
    void protocol() throws java.io.IOException {
        // Read from the source: loading QuestNetwork builds a Forge channel, which needs a running game.
        String source = java.nio.file.Files.readString(dev.otectus.mcaquests.support.TestPaths.of(
                "src/main/java/dev/otectus/mcaquests/network/QuestNetwork.java"));
        assertTrue(source.contains("PROTOCOL_VERSION = \"21\""));
    }

    @Test
    @DisplayName("a horizontal area target round-trips with its flag; a point stays a point")
    void guidanceTargetHorizontal() {
        ResourceKey<net.minecraft.world.level.Level> overworld = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.withDefaultNamespace("overworld"));
        GuidanceTarget area = GuidanceTarget.ofPos(new BlockPos(-272, 0, 48), overworld, GuidanceKind.VILLAGE,
                Component.literal("the village"), 12, true).asHorizontal(new BlockPos(-272, 146, 48));
        RegistryFriendlyByteBuf buf = buffer();
        GuidanceTarget.encode(buf, area);
        GuidanceTarget decoded = GuidanceTarget.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertTrue(decoded.horizontal());
        assertTrue(decoded.approximate());
        assertEquals(new BlockPos(-272, 146, 48), decoded.pos(), "the display position, not the locator's Y 0");

        GuidanceTarget point = new GuidanceTarget(GuidanceKind.HOME, OptionalInt.empty(), new BlockPos(1, 2, 3),
                overworld, Component.literal("home"), 3, false, false, 0.0F);
        RegistryFriendlyByteBuf again = buffer();
        GuidanceTarget.encode(again, point);
        assertFalse(GuidanceTarget.decode(again).horizontal(), "the 1.7.x constructor means a point");
    }

    @Test
    @DisplayName("a log entry's rule lines and area flag round-trip, and are bounded")
    void logEntryNotes() {
        List<Component> notes = new ArrayList<>();
        for (int i = 0; i < QuestLogEntry.MAX_NOTES + 4; i++) {
            notes.add(Component.literal("rule " + i));
        }
        QuestLogEntry entry = new QuestLogEntry(ResourceLocation.fromNamespaceAndPath("mcaquests", "relations_repair_the_well"),
                UUID.randomUUID(), Component.literal("Mend the Village Well"), Component.literal("Harry"),
                Component.empty(), List.of(), false, false, true, OptionalLong.empty(), List.of(), notes, true);
        assertEquals(QuestLogEntry.MAX_NOTES, entry.notes().size());
        RegistryFriendlyByteBuf buf = buffer();
        QuestLogEntry.encode(buf, entry);
        QuestLogEntry decoded = QuestLogEntry.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertTrue(decoded.hasArea());
        assertEquals("rule 0", decoded.notes().get(0).getString());
        assertEquals(QuestLogEntry.MAX_NOTES, decoded.notes().size());
    }

    @Test
    @DisplayName("the horizontal outline round-trips as the exact shape it is")
    void horizontalOutline() {
        ScopeGeometry outline = ScopeGeometry.horizontalRadius(ResourceLocation.withDefaultNamespace("overworld"),
                new BlockPos(-272, 0, 48), 12);
        RegistryFriendlyByteBuf buf = buffer();
        outline.encode(buf);
        ScopeGeometry decoded = ScopeGeometry.decode(buf);
        assertEquals(outline, decoded);
        assertEquals(ScopeGeometry.Shape.HORIZONTAL_RADIUS, decoded.shape());
        assertTrue(decoded.exact());
    }

    @Test
    @DisplayName("the area request names a quest by giver and id, nothing else")
    void areaRequest() {
        QuestAreaRequestC2SPacket request = new QuestAreaRequestC2SPacket(UUID.randomUUID(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "guard_torch_the_dark"));
        RegistryFriendlyByteBuf buf = buffer();
        request.encode(buf);
        assertEquals(request, QuestAreaRequestC2SPacket.decode(buf));
        assertEquals(0, buf.readableBytes());
    }
}
