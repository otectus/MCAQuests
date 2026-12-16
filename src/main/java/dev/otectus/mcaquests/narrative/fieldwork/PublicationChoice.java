package dev.otectus.mcaquests.narrative.fieldwork;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

/**
 * Four-way publication outcomes for archaeological/magical fieldwork discoveries (Runecraft §12).
 *
 * <p>Only {@link #PUBLIC} and {@link #CARRIER_LICENSE} may update {@code RegionalSimulationEngine}
 * public route travel speeds; {@link #PATRON_RESTRICTED} and {@link #HELD_PRIVATE} keep public routes
 * unchanged while still delivering distinct narrative/private rewards.
 */
public enum PublicationChoice {
    PUBLIC("public", true),
    CARRIER_LICENSE("carrier_license", true),
    PATRON_RESTRICTED("patron_restricted", false),
    HELD_PRIVATE("held_private", false);

    private final String serializedName;
    private final boolean updatesPublicRoute;

    PublicationChoice(String serializedName, boolean updatesPublicRoute) {
        this.serializedName = serializedName;
        this.updatesPublicRoute = updatesPublicRoute;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean updatesPublicRoute() {
        return updatesPublicRoute;
    }

    public static PublicationChoice byName(String name) {
        for (PublicationChoice c : values()) {
            if (c.serializedName.equalsIgnoreCase(name)) {
                return c;
            }
        }
        return HELD_PRIVATE;
    }

    public static final Codec<PublicationChoice> CODEC = Codec.STRING.flatXmap(
            raw -> {
                for (PublicationChoice c : values()) {
                    if (c.serializedName.equalsIgnoreCase(raw)) {
                        return DataResult.success(c);
                    }
                }
                return DataResult.error(() -> "Unknown publication choice '" + raw + "'");
            },
            choice -> DataResult.success(choice.serializedName));
}
