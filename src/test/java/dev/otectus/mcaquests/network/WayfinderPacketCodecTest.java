package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.quest.guidance.ActionLens;
import dev.otectus.mcaquests.quest.guidance.GuideDetail;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import dev.otectus.mcaquests.support.TestBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Every packet the Wayfinder update (1.9.0) added or reshaped survives a round trip, and the lists a client
 * or a server reads from the other side are bounded on decode. The NeoForge port checks the same in
 * {@code PayloadRoundTripTest}.
 */
class WayfinderPacketCodecTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final UUID VILLAGER = UUID.fromString("d81ba1b0-0000-4000-8000-00000000f00d");
    private static final ResourceLocation QUEST = new ResourceLocation("mcaquests", "well_repair");

    private static <T> T roundTrip(T message, BiConsumer<T, FriendlyByteBuf> encode,
                                   Function<FriendlyByteBuf, T> decode) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        encode.accept(message, buf);
        T decoded = decode.apply(buf);
        assertEquals(0, buf.readableBytes(), "the decoder must read exactly what the encoder wrote");
        return decoded;
    }

    private static GuidanceTarget target() {
        return new GuidanceTarget(GuidanceKind.WORKSTATION, OptionalInt.of(9182), new BlockPos(-1400, 63, 2200),
                Level.NETHER, Component.literal("A workstation"), 5, true, true, 1.95F);
    }

    private static TaskGuide task() {
        return TaskGuide.state(TaskGuide.Kind.QUEST, "quest-instance", QUEST, VILLAGER, Component.literal("Well repair"),
                GuideVerb.DELIVER, ExecutionStatus.ACTIONABLE, LocationState.LIVE, Component.literal("Deliver 3 Bread"),
                Optional.of(Component.literal("Carrying 1")), Optional.of(target()), false);
    }

    @Test
    @DisplayName("the track request round-trips every guidance choice, and none() means Auto")
    void track() {
        for (QuestTrackC2SPacket request : List.of(QuestTrackC2SPacket.of(VILLAGER, QUEST),
                QuestTrackC2SPacket.focus(VILLAGER, QUEST), QuestTrackC2SPacket.objective(VILLAGER, QUEST, "find_them"),
                QuestTrackC2SPacket.project("project-instance", "walls"), QuestTrackC2SPacket.auto(),
                QuestTrackC2SPacket.off(), QuestTrackC2SPacket.preference(false))) {
            assertEquals(request, roundTrip(request, QuestTrackC2SPacket::encode, QuestTrackC2SPacket::decode));
        }
        QuestTrackC2SPacket none = roundTrip(QuestTrackC2SPacket.none(), QuestTrackC2SPacket::encode,
                QuestTrackC2SPacket::decode);
        assertEquals(GuidanceMode.AUTO, none.mode(), "none() returns to recommendations; it never meant off");
        assertEquals(Optional.empty(), none.questId());
    }

    @Test
    @DisplayName("the detail request and the detail page round-trip")
    void detail() {
        GuideDetailRequestC2SPacket request = new GuideDetailRequestC2SPacket("quest-instance");
        assertEquals(request, roundTrip(request, GuideDetailRequestC2SPacket::encode, GuideDetailRequestC2SPacket::decode));

        ObjectiveGuide objective = ObjectiveGuide.builder("find_them", 0).verb(GuideVerb.FIND)
                .summary(Component.literal("Find them")).instruction(Component.literal("Look near the well"))
                .progress(1, 3).counts(Component.literal("Each villager counts once"))
                .blocker(Component.literal("Nobody is loaded nearby")).target(target())
                .location(LocationState.LIVE).after(Component.literal("Then return")).build();
        GuideDetail detail = new GuideDetail(task(), List.of(objective), List.of(Component.literal("Counted: 1 / 3")),
                List.of(Component.literal("Shared with the village")));
        GuideDetailS2CPacket packet = new GuideDetailS2CPacket(detail);
        assertEquals(detail, roundTrip(packet, GuideDetailS2CPacket::encode, GuideDetailS2CPacket::decode).detail());
    }

    @Test
    @DisplayName("acknowledgements, the Action Lens and villager directions round-trip")
    void feedbackLensAndHints() {
        ProgressAckS2CPacket ack = new ProgressAckS2CPacket(List.of(Component.literal("2 / 3 people")));
        assertEquals(ack, roundTrip(ack, ProgressAckS2CPacket::encode, ProgressAckS2CPacket::decode));

        InspectTargetC2SPacket entity = InspectTargetC2SPacket.entity(7, 9182);
        assertEquals(entity, roundTrip(entity, InspectTargetC2SPacket::encode, InspectTargetC2SPacket::decode));
        InspectTargetC2SPacket block = InspectTargetC2SPacket.block(8, new BlockPos(1, 64, -3), Direction.NORTH);
        assertEquals(block, roundTrip(block, InspectTargetC2SPacket::encode, InspectTargetC2SPacket::decode));

        InspectResultS2CPacket result = new InspectResultS2CPacket(8, new ActionLens.Result(ActionLens.Verdict.UNRELATED,
                Component.literal("Not part of any task"), List.of(Component.literal("Talk to a cartographer instead"))));
        assertEquals(result, roundTrip(result, InspectResultS2CPacket::encode, InspectResultS2CPacket::decode));

        QuestHintC2SPacket hint = new QuestHintC2SPacket(VILLAGER, "quest-instance", HintQuestion.WHERE);
        assertEquals(hint, roundTrip(hint, QuestHintC2SPacket::encode, QuestHintC2SPacket::decode));
    }

    @Test
    @DisplayName("a lens answer longer than the client draws is refused on decode")
    void lensLinesAreBounded() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(1);
        buf.writeVarInt(ActionLens.Verdict.UNRELATED.ordinal());
        buf.writeComponent(Component.literal("headline"));
        buf.writeVarInt(4);
        for (int i = 0; i < 4; i++) {
            buf.writeComponent(Component.literal("line " + i));
        }
        assertThrows(DecoderException.class, () -> InspectResultS2CPacket.decode(buf));
    }

    @Test
    @DisplayName("an acknowledgement keeps at most the lines a guide carries")
    void acknowledgementIsCapped() {
        List<Component> many = new ArrayList<>();
        for (int i = 0; i < ObjectiveGuide.MAX_LINES + 5; i++) {
            many.add(Component.literal("line " + i));
        }
        ProgressAckS2CPacket ack = new ProgressAckS2CPacket(many);
        assertEquals(ObjectiveGuide.MAX_LINES, roundTrip(ack, ProgressAckS2CPacket::encode,
                ProgressAckS2CPacket::decode).lines().size());
    }
}
