package dev.aggressivespawners;

import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionEventListener;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;
import static dev.aggressivespawners.AggressiveSpawners.Option.*;

@Mod(value = AggressiveSpawners.ID, dist = Dist.CLIENT)
public final class Client {
    public Client(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
            (IConfigScreenFactory) (mod, parent) -> settings(parent));
    }

    private static Component label(String key, Object... args) {
        if (key.equals("default")) {
            return Component.translatable("editGamerule.default", args).withStyle(ChatFormatting.GOLD);
        }
        return Component.translatable("aggressive_spawners." + key, args);
    }

    private static Option<Boolean> toggle(String key, ModConfigSpec.BooleanValue entry) {
        return Option.<Boolean>createBuilder().name(label(key))
            .description(OptionDescription.of(label("default",
                Component.translatable(entry.getDefault() ? "options.on" : "options.off")),
                Component.empty(), label(key + ".help")))
            .binding(entry.getDefault(), entry::get, entry::set)
            .controller(o -> BooleanControllerBuilder.create(o).coloured(true).onOffFormatter())
            .build();
    }

    private static Option<Integer> slider(AggressiveSpawners.Option setting) {
        String key = setting.name().toLowerCase(java.util.Locale.ROOT);
        boolean time = setting == MIN_DELAY || setting == MAX_DELAY;
        boolean distance = setting == ACTIVATION || setting == RANGE;
        Component initial = time ? label("seconds", setting.baseline / 20)
            : distance ? label("blocks", setting.baseline)
            : setting == LIMIT ? label("per_attempt")
            : Component.literal(Integer.toString(setting.baseline));
        // A reset must restore per-spawner values, including custom dungeon NBT.
        return Option.<Integer>createBuilder().name(label(key))
            .description(OptionDescription.of(label("default", initial), Component.empty(), label(key + ".help")))
            .binding(setting.baseline, () -> setting.resolve(setting.baseline),
                value -> setting.entry.set(value == setting.baseline ? -1 : value))
            .controller(o -> IntegerSliderControllerBuilder.create(o)
                .range(setting.min, setting.max).step(time ? 20 : 1)
                .formatValue(value -> {
                    if (time) return label("seconds", value / 20);
                    if (distance) return label("blocks", value);
                    if (setting == LIMIT && value == setting.baseline) return label("per_attempt");
                    return Component.literal(value.toString());
                })).build();
    }

    private static Screen settings(Screen parent) {
        var min = slider(MIN_DELAY);
        var max = slider(MAX_DELAY);
        if (Boolean.getBoolean("aggressive_spawners.traceConfig")) {
            for (var option : java.util.List.of(min, max)) {
                option.addEventListener((o, event) -> {
                    if (event == OptionEventListener.Event.STATE_CHANGE)
                        com.mojang.logging.LogUtils.getLogger().info("Pending delays in ticks: min={}, max={}",
                            min.pendingValue(), max.pendingValue());
                });
            }
        }
        min.addEventListener((o, event) -> {
            if (event == OptionEventListener.Event.STATE_CHANGE && o.pendingValue() > max.pendingValue())
                max.requestSet(o.pendingValue());
        });
        max.addEventListener((o, event) -> {
            if (event == OptionEventListener.Event.STATE_CHANGE && o.pendingValue() < min.pendingValue())
                min.requestSet(o.pendingValue());
        });

        var spawners = ConfigCategory.createBuilder().name(label("spawners"))
            .group(OptionGroup.createBuilder().name(label("spawn"))
                .option(slider(ACTIVATION))
                .option(slider(RANGE))
                .option(slider(ATTEMPTS))
                .build())
            .group(OptionGroup.createBuilder().name(label("timing"))
                .option(min)
                .option(max)
                .build())
            .group(OptionGroup.createBuilder().name(label("lighting"))
                .option(toggle("dark", AggressiveSpawners.IGNORE_LIGHT))
                .option(slider(LIGHT))
                .build())
            .group(OptionGroup.createBuilder().name(label("protection"))
                .option(toggle("hard", AggressiveSpawners.HARD))
                .option(toggle("explode", AggressiveSpawners.EXPLODE))
                .build())
            .build();
        var mobs = ConfigCategory.createBuilder().name(label("mobs"))
            .group(OptionGroup.createBuilder().name(label("behaviour"))
                .option(toggle("alert", AggressiveSpawners.ALERT))
                .build())
            .group(OptionGroup.createBuilder().name(label("limits"))
                .option(slider(LIMIT))
                .option(slider(NEARBY))
                .option(toggle("cap", AggressiveSpawners.IGNORE_CAP))
                .build())
            .build();
        return YetAnotherConfigLib.createBuilder().title(Component.literal("Aggressive Spawners"))
            .category(spawners).category(mobs)
            .save(() -> {
                boolean trace = Boolean.getBoolean("aggressive_spawners.traceConfig");
                if (trace) com.mojang.logging.LogUtils.getLogger().info("Saving Aggressive Spawners config");
                AggressiveSpawners.SPEC.save();
                if (trace) com.mojang.logging.LogUtils.getLogger().info("Aggressive Spawners config saved");
            }).build().generateScreen(parent);
    }
}
