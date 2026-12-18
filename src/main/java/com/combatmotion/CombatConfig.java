package com.combatmotion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-side combat numbers. Edit serverconfig/combat_motion-server.toml in the world folder. */
public final class CombatConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue[] DAMAGE = new ModConfigSpec.DoubleValue[3];
    public static final ModConfigSpec.DoubleValue[] RANGE = new ModConfigSpec.DoubleValue[3];
    public static final ModConfigSpec.DoubleValue[] ARC = new ModConfigSpec.DoubleValue[3];
    public static final ModConfigSpec.DoubleValue[] KNOCKBACK = new ModConfigSpec.DoubleValue[3];
    public static final ModConfigSpec.DoubleValue MOVE_SLOW;
    public static final ModConfigSpec.IntValue COMBO_GRACE_TICKS;

    private static final double[] DEF_DAMAGE = {1.0, 1.1, 1.6};
    private static final double[] DEF_RANGE = {3.0, 3.0, 2.5};
    private static final double[] DEF_ARC = {90, 150, 360};
    private static final double[] DEF_KNOCKBACK = {0.4, 0.4, 1.0};

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        for (int i = 0; i < 3; i++) {
            b.push("hit" + (i + 1));
            DAMAGE[i] = b.comment("Damage multiplier applied to the sword's attack damage")
                    .defineInRange("damageMultiplier", DEF_DAMAGE[i], 0.0, 20.0);
            RANGE[i] = b.comment(i == 2
                            ? "Radius in blocks of the smash, centred 1.5 blocks in front of the player"
                            : "Reach in blocks")
                    .defineInRange("range", DEF_RANGE[i], 0.5, 8.0);
            ARC[i] = b.comment("Width of the hit cone in degrees (360 = all around the centre)")
                    .defineInRange("arcDegrees", DEF_ARC[i], 10.0, 360.0);
            KNOCKBACK[i] = b.comment("Knockback strength")
                    .defineInRange("knockback", DEF_KNOCKBACK[i], 0.0, 5.0);
            b.pop();
        }
        b.push("general");
        MOVE_SLOW = b.comment("How much walking speed is reduced while swinging (0.5 = half speed)")
                .defineInRange("moveSlow", 0.5, 0.0, 1.0);
        COMBO_GRACE_TICKS = b.comment("Ticks after a swing ends during which a click still continues the combo")
                .defineInRange("comboGraceTicks", 6, 0, 40);
        b.pop();
        SPEC = b.build();
    }

    private CombatConfig() {}
}
