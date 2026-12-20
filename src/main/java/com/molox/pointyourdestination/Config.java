package com.molox.pointyourdestination;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

public class Config {
    public enum WaypointType implements TranslatableEnum {
        DESTINATION,
        TEMPORARY;

        @Override
        public Component getTranslatedName() {
            return switch (this) {
                case DESTINATION -> Component.translatable(
                        "point_your_destination.configuration.waypointType.destination");
                case TEMPORARY -> Component.translatable(
                        "point_your_destination.configuration.waypointType.temporary");
            };
        }
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<WaypointType> WAYPOINT_TYPE;
    public static final ModConfigSpec.DoubleValue SOUND_VOLUME;
    public static final ModConfigSpec.BooleanValue ANIMATION_ENABLED;
    public static final ModConfigSpec.BooleanValue ENTITY_MARK_ENABLED;
    public static final ModConfigSpec.BooleanValue SCROLL_ZOOM_ENABLED;
    public static final ModConfigSpec.DoubleValue SCROLL_ZOOM_MIN;
    public static final ModConfigSpec.DoubleValue SCROLL_ZOOM_MAX;

    static {
        BUILDER.comment("Waypoint Settings");
        WAYPOINT_TYPE = BUILDER
                .comment("Type of the waypoints created by this mod. DESTINATION is a normal saved destination; TEMPORARY is session-only and easier to clear in Xaero's Minimap. Default: DESTINATION")
                .defineEnum("waypointType", WaypointType.DESTINATION);

        BUILDER.comment("Sound Settings");
        SOUND_VOLUME = BUILDER
                .comment("Volume of the waypoint placement sound. Range: 0.0 to 1.0")
                .defineInRange("soundVolume", 0.5, 0.0, 1.0);

        BUILDER.comment("Animation Settings");
        ANIMATION_ENABLED = BUILDER
                .comment("Whether to play the crosshair animation when placing a waypoint")
                .define("animationEnabled", true);

        BUILDER.comment("Scroll Zoom Settings");
        SCROLL_ZOOM_ENABLED = BUILDER
                .comment("Whether to enable scroll wheel zoom adjustment while using the spyglass")
                .define("scrollZoomEnabled", true);
        SCROLL_ZOOM_MIN = BUILDER
                .comment("Minimum zoom multiplier. Must be >= 1")
                .defineInRange("scrollZoomMin", 1.0, 1.0, 64.0);
        SCROLL_ZOOM_MAX = BUILDER
                .comment("Maximum zoom multiplier. Must be >= scrollZoomMin")
                .defineInRange("scrollZoomMax", 40.0, 1.0, 64.0);
        BUILDER.comment("Entity Mark Settings");
        ENTITY_MARK_ENABLED = BUILDER
                .comment("Whether to enable entity marking (glowing effect) when marking a mob with the spyglass")
                .define("entityMarkEnabled", true);
        SPEC = BUILDER.build();
    }

    public static final ModConfigSpec SPEC;
}
