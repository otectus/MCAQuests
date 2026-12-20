package dev.otectus.mcaquests.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import javax.annotation.Nullable;

/**
 * Shared wire and datapack identifier length limits (MED-10, T3.1, T4.1).
 *
 * <p>Minecraft's {@code FriendlyByteBuf.writeUtf(str, maxLength)} / {@code ByteBufCodecs.stringUtf8(maxLength)}
 * measures {@code maxLength} in Java UTF-16 code units ({@code str.length()}) and caps UTF-8 bytes at
 * {@code maxLength * 3}. Checking {@code str.length() <= maxChars} guarantees both UTF-16 and UTF-8 wire
 * safety for all BMP and supplementary Unicode characters.
 */
public final class QuestWireLimits {

    public static final int MAX_NODE_ID_CHARS = 128;
    public static final int MAX_CHOICE_ID_CHARS = 128;
    public static final int MAX_APPROACH_ID_CHARS = 128;
    public static final int MAX_INSTANCE_KEY_CHARS = 256;
    public static final int MAX_REASON_KEY_CHARS = 128;
    public static final int MAX_CATEGORY_CHARS = 64;
    public static final int MAX_STATUS_CHARS = 32;
    public static final int MAX_OWNERSHIP_CHARS = 32;
    public static final int MAX_CHANNEL_CHARS = 32;
    public static final int MAX_SIGNIFICANCE_CHARS = 32;
    public static final int MAX_RELIABILITY_CHARS = 32;
    public static final int MAX_SOURCE_MOD_CHARS = 64;

    private QuestWireLimits() {
    }

    /** True when {@code value} is non-blank and fits within {@code maxChars} Java UTF-16 code units. */
    public static boolean isValidRequiredId(@Nullable String value, int maxChars) {
        return value != null && !value.isBlank() && value.length() <= maxChars;
    }

    /** True when {@code value} is empty/blank or fits within {@code maxChars} Java UTF-16 code units. */
    public static boolean isValidOptionalString(@Nullable String value, int maxChars) {
        return value == null || value.length() <= maxChars;
    }

    /** Codec requiring a non-blank string within {@code maxChars} Java UTF-16 code units. */
    public static Codec<String> boundedRequiredCodec(int maxChars, String fieldName) {
        return Codec.STRING.flatXmap(value -> {
            if (value == null || value.isBlank()) {
                return DataResult.error(() -> fieldName + " must not be blank");
            }
            if (value.length() > maxChars) {
                return DataResult.error(() -> fieldName + " exceeds " + maxChars
                        + " UTF-16 code units (got " + value.length() + ")");
            }
            return DataResult.success(value);
        }, DataResult::success);
    }

    /** Codec allowing an empty string or a string within {@code maxChars} Java UTF-16 code units. */
    public static Codec<String> boundedOptionalCodec(int maxChars, String fieldName) {
        return Codec.STRING.flatXmap(value -> {
            if (value != null && value.length() > maxChars) {
                return DataResult.error(() -> fieldName + " exceeds " + maxChars
                        + " UTF-16 code units (got " + value.length() + ")");
            }
            return DataResult.success(value == null ? "" : value);
        }, DataResult::success);
    }

    /** Safely trims a wire string to {@code maxChars} without splitting a UTF-16 surrogate pair. */
    public static String clampForWire(@Nullable String value, int maxChars) {
        if (value == null || value.isEmpty() || maxChars <= 0) {
            return "";
        }
        if (value.length() <= maxChars) {
            return value;
        }
        int end = maxChars;
        if (Character.isHighSurrogate(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(0, Math.max(0, end));
    }
}
