package dev.urinth.sunflare;

import com.google.common.collect.ImmutableList;
import java.util.List;
import net.caffeinemc.mods.sodium.client.gui.options.OptionFlag;
import net.caffeinemc.mods.sodium.client.gui.options.OptionGroup;
import net.caffeinemc.mods.sodium.client.gui.options.OptionImpact;
import net.caffeinemc.mods.sodium.client.gui.options.OptionImpl;
import net.caffeinemc.mods.sodium.client.gui.options.OptionPage;
import net.caffeinemc.mods.sodium.client.gui.options.control.CyclingControl;
import net.caffeinemc.mods.sodium.client.gui.options.control.TickBoxControl;
import net.caffeinemc.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.network.chat.Component;

/**
 * The "URinth" page of Sodium's video settings: one category that holds every setting of this mod, as Sodium's own rows, so it has
 * the same look, width and tooltips as the other pages (and as Reese's Sodium Options, which draws the same pages in a list).
 * This is the only class that uses Sodium's option classes; it is loaded the first time Sodium makes its screen, never when Sodium
 * is not installed. What each row offers is in {@link PageChoices}.
 */
public final class UrinthPage {
    private UrinthPage() {}

    /** Makes the page for this mod's settings. Changes are written to the settings file when the player presses Apply. */
    public static OptionPage build(FlareConfig config) {
        OptionStorage<FlareConfig> storage = new OptionStorage<>() {
            @Override
            public FlareConfig getData() {
                return config;
            }

            @Override
            public void save() {
                config.save();
            }
        };

        OptionImpl<FlareConfig, PageChoices.Flare> flare = OptionImpl.createBuilder(PageChoices.Flare.class, storage)
            .setName(Component.literal(PageChoices.FLARE_NAME))
            .setTooltip(Component.literal(PageChoices.FLARE_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Flare.class, names(PageChoices.Flare.values())))
            .setBinding((c, v) -> c.setMode(v.ordinal()), c -> PageChoices.Flare.of(c.mode()))
            .setImpact(OptionImpact.LOW)
            .build();

        OptionImpl<FlareConfig, PageChoices.Beams> beams = OptionImpl.createBuilder(PageChoices.Beams.class, storage)
            .setName(Component.literal(PageChoices.BEAMS_NAME))
            .setTooltip(Component.literal(PageChoices.BEAMS_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Beams.class, names(PageChoices.Beams.values())))
            .setBinding((c, v) -> c.setBeams(v.ordinal()), c -> PageChoices.Beams.of(c.beams()))
            .setImpact(OptionImpact.VARIES)
            .build();

        OptionImpl<FlareConfig, PageChoices.Style> style = OptionImpl.createBuilder(PageChoices.Style.class, storage)
            .setName(Component.literal(PageChoices.STYLE_NAME))
            .setTooltip(Component.literal(PageChoices.STYLE_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Style.class, names(PageChoices.Style.values())))
            .setBinding((c, v) -> c.setRealStyle(v.isReal()), c -> PageChoices.Style.of(c.realStyle()))
            .build();

        OptionImpl<FlareConfig, PageChoices.Leaves> leaves = OptionImpl.createBuilder(PageChoices.Leaves.class, storage)
            .setName(Component.literal(PageChoices.LEAVES_NAME))
            .setTooltip(Component.literal(PageChoices.LEAVES_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Leaves.class, names(PageChoices.Leaves.values())))
            .setBinding((c, v) -> {
                c.setLeaves(v.ordinal());
                LeafCull.setDepth(c.leaves());
            }, c -> PageChoices.Leaves.of(c.leaves()))
            .setImpact(OptionImpact.LOW)
            // the chunks are built with the old level until Sodium reloads them
            .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
            .build();

        OptionImpl<FlareConfig, Boolean> clouds = OptionImpl.createBuilder(boolean.class, storage)
            .setName(Component.literal(PageChoices.CLOUDS_NAME))
            .setTooltip(Component.literal(PageChoices.CLOUDS_TIP))
            .setControl(TickBoxControl::new)
            .setBinding((c, v) -> {
                c.setCloudFix(v);
                c.applyRenderSettings();
            }, FlareConfig::cloudFix)
            .setImpact(OptionImpact.LOW)
            .build();

        OptionImpl<FlareConfig, PageChoices.Helpers> helpers = OptionImpl.createBuilder(PageChoices.Helpers.class, storage)
            .setName(Component.literal(PageChoices.HELPERS_NAME))
            .setTooltip(Component.literal(PageChoices.HELPERS_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Helpers.class, names(PageChoices.Helpers.values())))
            .setBinding((c, v) -> {
                c.setChunkHelpers(v.count());
                c.applyRenderSettings();
            }, c -> PageChoices.Helpers.nearest(c.chunkHelpers()))
            .setImpact(OptionImpact.VARIES)
            // Sodium starts its helper threads when it makes the chunk builder, so the world renderer has to be made again
            .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
            .build();

        OptionImpl<FlareConfig, PageChoices.Updates> updates = OptionImpl.createBuilder(PageChoices.Updates.class, storage)
            .setName(Component.literal(PageChoices.UPDATES_NAME))
            .setTooltip(Component.literal(PageChoices.UPDATES_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Updates.class, names(PageChoices.Updates.values())))
            .setBinding((c, v) -> {
                c.setBlockUpdates(v.ordinal());
                c.applyRenderSettings();
            }, c -> PageChoices.Updates.of(c.blockUpdates()))
            .build();

        OptionImpl<FlareConfig, Boolean> sky = OptionImpl.createBuilder(boolean.class, storage)
            .setName(Component.literal(PageChoices.SKY_NAME))
            .setTooltip(Component.literal(PageChoices.SKY_TIP))
            .setControl(TickBoxControl::new)
            .setBinding((c, v) -> {
                c.setSkyColors(v);
                c.applyRenderSettings();
            }, FlareConfig::skyColors)
            .setImpact(OptionImpact.LOW)
            .build();

        OptionImpl<FlareConfig, PageChoices.Angle> angle = OptionImpl.createBuilder(PageChoices.Angle.class, storage)
            .setName(Component.literal(PageChoices.SUN_ANGLE_NAME))
            .setTooltip(Component.literal(PageChoices.SUN_ANGLE_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Angle.class, names(PageChoices.Angle.values())))
            .setBinding((c, v) -> {
                c.setSunAngle(v.degrees());
                c.applyRenderSettings();
            }, c -> PageChoices.Angle.nearest(c.sunAngle()))
            .build();

        OptionImpl<FlareConfig, Boolean> fog = OptionImpl.createBuilder(boolean.class, storage)
            .setName(Component.literal(PageChoices.FOG_NAME))
            .setTooltip(Component.literal(PageChoices.FOG_TIP))
            .setControl(TickBoxControl::new)
            .setBinding((c, v) -> {
                c.setSoftFog(v);
                c.applyRenderSettings();
            }, FlareConfig::softFog)
            .setImpact(OptionImpact.LOW)
            .build();

        OptionImpl<FlareConfig, Boolean> realClouds = OptionImpl.createBuilder(boolean.class, storage)
            .setName(Component.literal(PageChoices.REAL_CLOUDS_NAME))
            .setTooltip(Component.literal(PageChoices.REAL_CLOUDS_TIP))
            .setControl(TickBoxControl::new)
            .setBinding((c, v) -> {
                c.setRealClouds(v);
                c.applyRenderSettings();
            }, FlareConfig::realClouds)
            .setImpact(OptionImpact.VARIES)
            .build();

        OptionImpl<FlareConfig, PageChoices.Quality> quality = OptionImpl.createBuilder(PageChoices.Quality.class, storage)
            .setName(Component.literal(PageChoices.CLOUD_QUALITY_NAME))
            .setTooltip(Component.literal(PageChoices.CLOUD_QUALITY_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Quality.class, names(PageChoices.Quality.values())))
            .setBinding((c, v) -> {
                c.setCloudQuality(v.level());
                c.applyRenderSettings();
            }, c -> PageChoices.Quality.nearest(c.cloudQuality()))
            .setImpact(OptionImpact.VARIES)
            .build();

        OptionImpl<FlareConfig, PageChoices.Guard> guard = OptionImpl.createBuilder(PageChoices.Guard.class, storage)
            .setName(Component.literal(PageChoices.GUARD_NAME))
            .setTooltip(Component.literal(PageChoices.GUARD_TIP))
            .setControl(option -> new CyclingControl<>(option, PageChoices.Guard.class, names(PageChoices.Guard.values())))
            .setBinding((c, v) -> c.setTargetFps(v.fps()), c -> PageChoices.Guard.nearest(c.targetFps()))
            .build();

        OptionImpl<FlareConfig, Boolean> log = OptionImpl.createBuilder(boolean.class, storage)
            .setName(Component.literal(PageChoices.LOG_NAME))
            .setTooltip(Component.literal(PageChoices.LOG_TIP))
            .setControl(TickBoxControl::new)
            .setBinding((c, v) -> c.setPerfLog(v), FlareConfig::perfLog)
            .build();

        List<OptionGroup> groups = List.of(
            OptionGroup.createBuilder().add(flare).add(beams).add(style).build(),
            OptionGroup.createBuilder().add(sky).add(angle).add(fog).add(realClouds).add(quality).build(),
            OptionGroup.createBuilder().add(clouds).add(leaves).build(),
            OptionGroup.createBuilder().add(helpers).add(updates).build(),
            OptionGroup.createBuilder().add(guard).add(log).build());
        return new OptionPage(Component.literal(PageChoices.PAGE_NAME), ImmutableList.copyOf(groups));
    }

    private static Component[] names(PageChoices.Labeled[] choices) {
        Component[] names = new Component[choices.length];
        for (int i = 0; i < choices.length; i++) names[i] = Component.literal(choices[i].label());
        return names;
    }
}
