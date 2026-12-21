package dev.aggressivespawners;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

@Mod(AggressiveSpawners.ID)
public final class AggressiveSpawners {
    public static final String ID = "aggressive_spawners";
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue IGNORE_CAP;
    static final ModConfigSpec.BooleanValue IGNORE_LIGHT;

    static final ModConfigSpec.BooleanValue ALERT, HARD, EXPLODE;

    public static boolean ignoreCap() {
        return !SPEC.isLoaded() || IGNORE_CAP.get();
    }

    public static boolean ignoreLight() {
        return SPEC.isLoaded() && IGNORE_LIGHT.get();
    }

    public enum Option {
        ACTIVATION(1, 48, 16), RANGE(1, 12, 4), LIGHT(0, 15, 15),
        ATTEMPTS(1, 12, 4), LIMIT(1, 12, 12), NEARBY(1, 18, 6),
        MIN_DELAY(20, 600, 200), MAX_DELAY(20, 2400, 800);

        final int min, max, baseline;
        ModConfigSpec.IntValue entry;

        Option(int min, int max, int baseline) {
            this.baseline = baseline;
            this.min = min;
            this.max = max;
        }

        public int resolve(int original) {
            if (!SPEC.isLoaded()) return original;
            int value = entry.get();
            return value < 0 ? original : Math.clamp(value, min, max);
        }
    }

    static {
        var builder = new ModConfigSpec.Builder();
        IGNORE_CAP = builder.comment("Keep vanilla spawner independence from natural category caps.")
            .define("ignore_global_cap", true);
        IGNORE_LIGHT = builder.comment("Bypass monster darkness and custom spawner light rules. The light slider still applies.")
            .define("ignore_light", false);
        ALERT = builder.comment("Give each hostile mob a one-time target inside the activation radius.")
            .define("alert_on_spawn", false);
        HARD = builder.comment("Require an obsidian-capable tool and 1.5 times obsidian mining time.")
            .define("reinforced", false);
        EXPLODE = builder.comment("Mining triggers a power 10 explosion that destroys terrain.")
            .define("explode_on_break", false);
        for (Option option : Option.values()) {
            option.entry = builder.comment("-1 keeps original behavior. Override from "
                    + option.min + " to " + option.max + ".")
                .defineInRange(option.name().toLowerCase(java.util.Locale.ROOT), -1, -1, option.max);
        }
        SPEC = builder.build();
    }

    public AggressiveSpawners(ModContainer container) {
        NeoForge.EVENT_BUS.addListener(Hazards::miningSpeed);
        NeoForge.EVENT_BUS.addListener(Hazards::validateBreak);
        NeoForge.EVENT_BUS.addListener(Hazards::afterDamage);
        container.registerConfig(ModConfig.Type.COMMON, SPEC);
    }
}
