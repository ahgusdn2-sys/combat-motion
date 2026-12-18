package com.combatmotion;

import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.ItemTags;

/**
 * Timing of each combo hit, in ticks. These must match the motion file
 * (assets/combat_motion/player_animations/sword_combo.json), so they are not in the config.
 */
public final class ComboMoves {
    public static final int COUNT = 3;
    /** Length of each motion. */
    public static final int[] LENGTH = {15, 15, 21};
    /** Tick on which the blade connects. */
    public static final int[] HIT_TICK = {6, 6, 10};
    /** From this tick a queued click starts the next hit at once. */
    public static final int[] CHAIN_TICK = {9, 9, 21};

    public static boolean isSword(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ItemTags.SWORDS);
    }

    private ComboMoves() {}
}
