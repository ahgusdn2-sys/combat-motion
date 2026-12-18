package com.combatmotion;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Global combat settings. Per-move numbers (damage, range, timing) live in the moveset files,
 * data/&lt;namespace&gt;/movesets/*.json. The server's file wins and is synced to players who join.
 */
public final class CombatConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue DAMAGE_SCALE;
    public static final ModConfigSpec.IntValue COMBO_GRACE_TICKS;
    public static final ModConfigSpec.IntValue HOLD_TICKS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("general");
        DAMAGE_SCALE = b.comment("Multiplies the damage of every combat move")
                .defineInRange("damageScale", 1.0, 0.0, 10.0);
        COMBO_GRACE_TICKS = b.comment("Ticks after a move ends during which a click still continues the combo")
                .defineInRange("comboGraceTicks", 6, 0, 40);
        HOLD_TICKS = b.comment("How long the attack button must stay down to count as a hold (charge) instead of a tap")
                .defineInRange("holdTicks", 5, 2, 20);
        b.pop();
        SPEC = b.build();
    }

    private CombatConfig() {}
}
