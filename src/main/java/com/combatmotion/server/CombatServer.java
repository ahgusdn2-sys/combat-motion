package com.combatmotion.server;

import com.combatmotion.CombatConfig;
import com.combatmotion.CombatMotion;
import com.combatmotion.data.Moveset;
import com.combatmotion.data.MovesetLoader;
import com.combatmotion.network.PlayMovePayload;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs every combat move on the server: reads tap/hold input, steps through the moveset,
 * charges, and applies hits. Clients only send button presses and play what they are told.
 */
@EventBusSubscriber(modid = CombatMotion.MODID)
public final class CombatServer {
    private static final Identifier SLOW_ID = CombatMotion.id("move_slow");

    private static final class State {
        Moveset set;
        Moveset.Move move;          // playing move, null = idle
        int tick;                   // ticks since the move started
        int level;                  // charge level reached (charge moves) or used (release moves)
        Moveset.Move lastMove;      // move that ended last, for the combo grace
        int idleTicks;
        boolean held;               // attack button is down
        boolean pending;            // a press is waiting to be turned into tap or hold
        int pressTicks;             // ticks the pending press has been held
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    public static void onInput(ServerPlayer player, boolean pressed) {
        Moveset set = MovesetLoader.forItem(player.getMainHandItem());
        State s = STATES.computeIfAbsent(player.getUUID(), id -> new State());
        s.held = pressed;
        if (!pressed) return;
        if (set == null || player.isSpectator() || !player.isAlive()) return;
        if (s.set != set) reset(player, s, set);
        s.pending = true;
        s.pressTicks = 0;
        resolveInput(player, s);
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State s = STATES.get(player.getUUID());
        if (s == null) return;

        Moveset set = MovesetLoader.forItem(player.getMainHandItem());
        if (set != s.set || !player.isAlive() || player.isSpectator()) {
            // Switching weapons, dying or spectating cancels whatever was playing.
            if (s.move != null) stop(player, s, true);
            s.set = set;
            s.pending = false;
            s.lastMove = null;
            return;
        }

        if (s.move == null) {
            s.idleTicks++;
        } else {
            s.tick++;
            Moveset.Move move = s.move;
            for (Moveset.Hit hit : move.hits()) {
                if (hit.tick() == s.tick) strike(player, hit, s.level);
            }
            if (move.charge() != null) {
                int level = move.charge().level(s.tick);
                if (level != s.level) chargeEffect(player, level, level < s.level);
                s.level = level;
                if (!s.held) {
                    s.pending = false; // the release ends the charge; it is not a new tap
                    start(player, s, set.move(move.charge().release()), level);
                    return;
                }
            } else if (s.tick >= move.length()) {
                stop(player, s, false);
            }
        }
        if (s.pending) {
            if (s.held) s.pressTicks++;
            resolveInput(player, s);
        }
    }

    /** Turns a pending press into a tap or hold move once the current move allows the next input. */
    private static void resolveInput(ServerPlayer player, State s) {
        Map<String, String> options = options(s);
        if (options == null) return; // still busy; keep the press queued
        String hold = options.get(Moveset.HOLD);
        String tap = options.get(Moveset.TAP);
        if (hold != null && s.held && s.pressTicks >= CombatConfig.HOLD_TICKS.get()) {
            s.pending = false;
            start(player, s, s.set.move(hold), 0);
        } else if (tap != null && (!s.held || hold == null)) {
            // Released quickly, or nothing to charge into: act at once.
            s.pending = false;
            start(player, s, s.set.move(tap), 0);
        } else if (tap == null && !s.held && s.move == null) {
            s.pending = false; // a tap where only a hold is possible, even from the start: drop it
        }
        // Otherwise the button is still down and a hold is possible: wait.
    }

    /** Inputs accepted right now, or null while the current move cannot be interrupted. */
    private static Map<String, String> options(State s) {
        if (s.set == null) return null;
        if (s.move != null) {
            if (s.move.charge() != null || s.tick < s.move.chain()) return null;
            return s.move.next().isEmpty() ? null : s.move.next();
        }
        if (s.lastMove != null && !s.lastMove.next().isEmpty()
                && s.idleTicks <= CombatConfig.COMBO_GRACE_TICKS.get()) {
            // Combo follow-ups win; inputs they do not cover start from the beginning.
            Map<String, String> merged = new HashMap<>(s.set.start());
            merged.putAll(s.lastMove.next());
            return merged;
        }
        return s.set.start();
    }

    private static void start(ServerPlayer player, State s, Moveset.Move move, int level) {
        if (move == null) return;
        s.move = move;
        s.tick = 0;
        s.level = level;
        setSlow(player, move.moveSlow());
        List<Float> fx = new ArrayList<>();
        for (Moveset.Slash slash : move.slashes()) {
            for (float f : slash.pack()) fx.add(f);
        }
        Identifier animation = move.animation() != null ? move.animation() : PlayMovePayload.STOP;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new PlayMovePayload(player.getId(), animation, fx));
    }

    private static void stop(ServerPlayer player, State s, boolean cancelled) {
        s.lastMove = cancelled ? null : s.move;
        s.move = null;
        s.idleTicks = 0;
        s.level = 0;
        setSlow(player, 0);
        if (cancelled) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                    new PlayMovePayload(player.getId(), PlayMovePayload.STOP, List.of()));
        }
    }

    private static void reset(ServerPlayer player, State s, Moveset set) {
        if (s.move != null) stop(player, s, true);
        s.set = set;
        s.lastMove = null;
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    private static void setSlow(ServerPlayer player, double slow) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(SLOW_ID);
        if (slow > 0) {
            speed.addTransientModifier(new AttributeModifier(SLOW_ID, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void chargeEffect(ServerPlayer player, int chargeLevel, boolean overcharged) {
        ServerLevel level = (ServerLevel) player.level();
        if (overcharged) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.4f);
            return;
        }
        if (chargeLevel <= 0) return;
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 0.6f + chargeLevel * 0.25f);
        Vec3 at = player.position().add(0, 2.2, 0);
        level.sendParticles(chargeLevel >= 3 ? ParticleTypes.END_ROD : ParticleTypes.CRIT,
                at.x, at.y, at.z, 6 + chargeLevel * 4, 0.3, 0.3, 0.3, 0.05);
    }

    /** The blade connects: damage everything inside this hit's area. */
    private static void strike(ServerPlayer player, Moveset.Hit hit, int chargeLevel) {
        ServerLevel level = (ServerLevel) player.level();
        ItemStack weapon = player.getMainHandItem();
        double range = hit.range(chargeLevel);
        double halfArc = Math.toRadians(hit.arc(chargeLevel)) / 2.0;
        double knockback = hit.knockback(chargeLevel);
        float multiplier = hit.damage(chargeLevel) * CombatConfig.DAMAGE_SCALE.get().floatValue();

        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0, Mth.cos(yawRad));
        Vec3 centre = player.position().add(forward.scale(hit.circle() ? hit.offset() : 0));

        AABB box = new AABB(centre, centre).inflate(range + 1.0, 2.0, range + 1.0).move(0, 1.0, 0);
        DamageSource source = player.damageSources().playerAttack(player);
        float baseDamage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier;
        boolean any = false;

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (target == player || !target.isAlive() || player.isAlliedTo(target)
                    || (target instanceof ArmorStand stand && stand.isMarker())) {
                continue;
            }
            Vec3 toTarget = new Vec3(target.getX() - centre.x, 0, target.getZ() - centre.z);
            double reach = range + target.getBbWidth() / 2.0;
            if (toTarget.lengthSqr() > reach * reach) continue;
            if (Math.abs(target.getY() - player.getY()) > 2.5) continue;
            if (halfArc < Math.PI && toTarget.lengthSqr() > 1.0e-4) {
                double angle = Math.acos(Mth.clamp(toTarget.normalize().dot(forward), -1.0, 1.0));
                if (angle > halfArc) continue;
            }

            float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, baseDamage);
            // Combo hits come faster than vanilla's half-second hurt immunity.
            target.invulnerableTime = 0;
            if (target.hurtServer(level, source, damage)) {
                any = true;
                Vec3 push = hit.circle() ? toTarget : forward;
                if (knockback > 0 && push.lengthSqr() > 1.0e-4) {
                    target.knockback(knockback, -push.x, -push.z, source, damage);
                }
                EnchantmentHelper.doPostAttackEffects(level, target, source);
            }
        }

        if (any && !player.isCreative()) {
            weapon.hurtAndBreak(1, player, InteractionHand.MAIN_HAND.asEquipmentSlot());
        }
        if (hit.impact()) {
            Vec3 fx = (hit.circle() ? centre : player.position().add(forward.scale(range * 0.6))).add(0, 0.2, 0);
            level.sendParticles(ParticleTypes.EXPLOSION, fx.x, fx.y, fx.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                any ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1.0f, hit.impact() ? 0.8f : 1.0f);
    }

    private CombatServer() {}
}
