package dev.urinth.sunflare;

/**
 * What the "URinth" page of the video settings offers: the names, the choices of every row and the text that explains it. Pure
 * logic (no Minecraft or Sodium classes) so it is unit tested; {@link UrinthPage} turns it into Sodium's rows. The choices are the
 * ones {@link FlareConfig} already has, in the same order, so a row can never show a value the mod does not understand.
 */
public final class PageChoices {
    /** The name of the page in the list on the left of the video settings. */
    public static final String PAGE_NAME = "URinth";

    public static final String FLARE_NAME = "Sun Flare";
    public static final String FLARE_TIP = "Bright glare around the sun when you look at it. Subtle is the cheapest, Strong is the most "
        + "visible. It costs a little GPU time.";

    public static final String BEAMS_NAME = "Sun Beams";
    public static final String BEAMS_TIP = "Light shafts that stream from the sun through the air. The higher levels are smoother but "
        + "cost more FPS. Perf Guard turns them down by itself when the frame rate gets too low.";

    public static final String STYLE_NAME = "Flare Style";
    public static final String STYLE_TIP = "Real is a soft, camera-like glare. Pack is the colourful look of the original shader pack.";

    public static final String LEAVES_NAME = "Fancy Leaves";
    public static final String LEAVES_TIP = "Does not draw the leaf faces that are buried inside a tree, so the game has less to draw. "
        + "Light skips the most, Safe skips the least and is the safest. The world is rebuilt when you change it.";

    public static final String CLOUDS_NAME = "Cloud Fix";
    public static final String CLOUDS_TIP = "Below render distance 4 the game draws no clouds at all, whatever Clouds says, and it cuts off "
        + "everything beyond 4 times the render distance. This keeps your Clouds choice (Fast or Fancy) working at a short render distance. "
        + "Fast costs the least.";

    public static final String HELPERS_NAME = "Chunk Helpers";
    public static final String HELPERS_TIP = "How many background helpers build the blocks of the world. More helpers show new chunks "
        + "sooner but use more CPU while you move. Auto is Sodium's number, or 3 on phones with 6+ cores. Reloads the world.";

    public static final String UPDATES_NAME = "Block Updates";
    public static final String UPDATES_TIP = "How fast blocks you place or break change on screen. Instant shows them in the same frame "
        + "(that frame waits a few ms). Smooth is Sodium's way. Auto is instant while your FPS is good.";

    public static final String SKY_NAME = "Sky Colors";
    public static final String SKY_TIP = "The sky of the MakeUp Ultra Fast shader pack: deep blue overhead that turns pale at the horizon, "
        + "warm sunsets and dark blue nights. The fog and the edge of the world take the colour of the horizon. It costs almost nothing.";

    public static final String SUN_ANGLE_NAME = "Sun Angle";
    public static final String SUN_ANGLE_TIP = "Tilts the path of the sun, the moon and the stars as the shader pack does (25 degrees). At noon "
        + "the sun stands lower in the south instead of straight overhead. Day and night last as long as before. Off is the game's own path.";

    public static final String FOG_NAME = "Soft Fog";
    public static final String FOG_TIP = "The world fades into the sky over a longer stretch, as in the shader pack, instead of ending in a "
        + "hard edge. It does not change how far the game draws, so it costs nothing. The fog comes closer in rain and at sunset.";

    public static final String REAL_CLOUDS_NAME = "Realistic Clouds";
    public static final String REAL_CLOUDS_TIP = "Soft volumetric clouds like the shader pack's: flat undersides, billowing tops, a bright rim "
        + "near the sun, grey in rain, drifting with the wind. They replace the blocky clouds and follow the Clouds video setting (Off hides "
        + "them). They are worked out on a background thread and drawn as one picture, which costs far less than the pack's own shader.";

    public static final String CLOUD_QUALITY_NAME = "Cloud Quality";
    public static final String CLOUD_QUALITY_TIP = "How finely the realistic clouds are worked out. Best is the smoothest and sharpest, Fast is the "
        + "lightest. The work is done on a background thread a few times a second, not by the game's own thread, so the frame rate stays "
        + "steady, and Fast and Balanced use less of the processor than Best. Clouds are shown only while the Clouds video setting is not Off.";

    public static final String GUARD_NAME = "Perf Guard";
    public static final String GUARD_TIP = "Keeps the sun effects from pulling your FPS below the number you pick: when the frame rate "
        + "gets lower, they become cheaper or pause. Off lets them cost any amount.";

    public static final String LOG_NAME = "Stutter Log";
    public static final String LOG_TIP = "Writes slow frames to logs/urinth-perf.log, with the memory cleanup and CPU numbers next to "
        + "them, so the cause of a stutter can be found. It costs nothing while the game runs smoothly.";

    private PageChoices() {}

    /** A choice that has a name to show on its row. */
    public interface Labeled {
        String label();
    }

    private static int clamp(int value, int length) {
        return Math.max(0, Math.min(length - 1, value));
    }

    /** Sun Flare: {@link FlareConfig#NAMES}. */
    public enum Flare implements Labeled {
        OFF, SUBTLE, FULL, STRONG;

        @Override
        public String label() {
            return FlareConfig.NAMES[ordinal()];
        }

        public static Flare of(int mode) {
            return values()[clamp(mode, values().length)];
        }
    }

    /** Sun Beams: {@link FlareConfig#BEAM_NAMES}. */
    public enum Beams implements Labeled {
        OFF, LOW, MEDIUM, HIGH, EXTREME;

        @Override
        public String label() {
            return FlareConfig.BEAM_NAMES[ordinal()];
        }

        public static Beams of(int level) {
            return values()[clamp(level, values().length)];
        }
    }

    /** Flare Style: Real or Pack. */
    public enum Style implements Labeled {
        REAL("Real"), PACK("Pack");

        private final String label;

        Style(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }

        public static Style of(boolean real) {
            return real ? REAL : PACK;
        }

        public boolean isReal() {
            return this == REAL;
        }
    }

    /** Fancy Leaves: {@link FlareConfig#LEAVES_NAMES}. */
    public enum Leaves implements Labeled {
        OFF, LIGHT, BALANCED, SAFE;

        @Override
        public String label() {
            return FlareConfig.LEAVES_NAMES[ordinal()];
        }

        public static Leaves of(int level) {
            return values()[clamp(level, values().length)];
        }
    }

    /** Chunk Helpers: the settings in {@link ChunkThreads#CHOICES}, in the same order (the name of each constant says which). */
    public enum Helpers implements Labeled {
        AUTO, TWO, THREE, FOUR, SIX;

        @Override
        public String label() {
            return ChunkThreads.label(count());
        }

        /** The setting this choice stands for ({@link ChunkThreads#AUTO} = 0 for Auto). */
        public int count() {
            return ChunkThreads.CHOICES[ordinal()];
        }

        /** The choice closest to a number of helpers (a setting file may hold any number). */
        public static Helpers nearest(int count) {
            int wanted = ChunkThreads.nearest(count);
            for (Helpers h : values()) {
                if (h.count() == wanted) return h;
            }
            return AUTO;
        }
    }

    /** Block Updates: {@link BlockUpdates#NAMES}. */
    public enum Updates implements Labeled {
        SMOOTH, AUTO, INSTANT;

        @Override
        public String label() {
            return BlockUpdates.NAMES[ordinal()];
        }

        public static Updates of(int mode) {
            return values()[clamp(mode, values().length)];
        }
    }

    /** Sun Angle: the angles in {@link SunPath#ANGLES}, in the same order (the name of each constant says which). */
    public enum Angle implements Labeled {
        OFF, DEG_15, DEG_25, DEG_35, DEG_45;

        @Override
        public String label() {
            return SunPath.label(degrees());
        }

        /** The tilt this choice stands for, in degrees (0 = Off). */
        public int degrees() {
            return SunPath.ANGLES[ordinal()];
        }

        /** The choice closest to a number of degrees (a setting file may hold any number). */
        public static Angle nearest(int degrees) {
            int wanted = SunPath.nearest(degrees);
            for (Angle a : values()) {
                if (a.degrees() == wanted) return a;
            }
            return OFF;
        }
    }

    /** Cloud Quality: the levels in {@link SkySettings#CLOUD_QUALITIES}, in the same order. */
    public enum Quality implements Labeled {
        FAST, BALANCED, BEST;

        @Override
        public String label() {
            return SkySettings.CLOUD_QUALITY_NAMES[ordinal()];
        }

        /** The quality level (1..3) this choice stands for. */
        public int level() {
            return SkySettings.CLOUD_QUALITIES[ordinal()];
        }

        /** The choice closest to a quality level. */
        public static Quality nearest(int level) {
            int wanted = SkySettings.nearestQuality(level);
            for (Quality q : values()) {
                if (q.level() == wanted) return q;
            }
            return BALANCED;
        }
    }

    /** Perf Guard: the frame rates in {@link FlareConfig#FPS_CHOICES}, in the same order (the name of each constant says which). */
    public enum Guard implements Labeled {
        OFF, FPS_60, FPS_72, FPS_80, FPS_90, FPS_120, FPS_144, FPS_200, FPS_250;

        @Override
        public String label() {
            return FlareConfig.fpsName(fps());
        }

        /** The frame rate this choice stands for (0 = Off). */
        public int fps() {
            return FlareConfig.FPS_CHOICES[ordinal()];
        }

        /** The choice closest to a frame rate, which may have been set to any number with /sunflare fps. 0 is Off. */
        public static Guard nearest(int fps) {
            if (fps <= 0) return OFF;
            Guard best = FPS_60;
            int bestGap = Integer.MAX_VALUE;
            for (Guard g : values()) {
                if (g == OFF) continue;
                int gap = Math.abs(g.fps() - fps);
                if (gap < bestGap) {
                    best = g;
                    bestGap = gap;
                }
            }
            return best;
        }
    }
}
