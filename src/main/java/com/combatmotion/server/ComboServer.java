package com.combatmotion.server;

import com.combatmotion.CombatConfig;
import com.combatmotion.CombatMotion;
import com.combatmotion.ComboMoves;
import com.combatmotion.network.PlayComboPayload;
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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the combo on the server: which hit is playing, when the blade connects, and who it hits.
 * Clients only ask to attack; everything they see comes from {@link PlayComboPayload}.
 */
@EventBusSubscriber(modid = CombatMotion.MODID)
public final class ComboServer {
    private static final Identifier SLOW_ID = CombatMotion.id("combo_slow");

    private static final class State {
        int hit = -1;        // playing hit (0-2), -1 = idle
        int tick;            // ticks since the hit started
        boolean queued;      // a click arrived while swinging
        int lastHit = -1;    // the hit that finished last
        int idleTicks;       // ticks since lastHit finished
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    public static void onAttackRequest(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive() || !ComboMoves.isSword(player.getMainHandItem())) {
            return;
        }
        State s = STATES.computeIfAbsent(player.getUUID(), id -> new State());
        if (s.hit >= 0) {
            s.queued = true;
            return;
        }
        boolean continues = s.lastHit >= 0 && s.lastHit < ComboMoves.COUNT - 1
                && s.idleTicks <= CombatConfig.COMBO_GRACE_TICKS.get();
        start(player, s, continues ? s.lastHit + 1 : 0);
    }

    private static void start(ServerPlayer player, State s, int hit) {
        s.hit = hit;
        s.tick = 0;
        s.queued = false;
        setSlow(player, true);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new PlayComboPayload(player.getId(), hit));
    }

    private static void finish(ServerPlayer player, State s) {
        s.lastHit = s.hit;
        s.hit = -1;
        s.idleTicks = 0;
        s.queued = false;
        setSlow(player, false);
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State s = STATES.get(player.getUUID());
        if (s == null) return;

        if (s.hit < 0) {
            s.idleTicks++;
            return;
        }
        // Switching away from the sword, dying or spectating cancels the combo.
        if (!player.isAlive() || player.isSpectator() || !ComboMoves.isSword(player.getMainHandItem())) {
            finish(player, s);
            s.lastHit = -1;
            return;
        }

        s.tick++;
        int hit = s.hit;
        if (s.tick == ComboMoves.HIT_TICK[hit]) {
            strike(player, hit);
        }
        boolean last = hit == ComboMoves.COUNT - 1;
        if (s.queued && !last && s.tick >= ComboMoves.CHAIN_TICK[hit]) {
            start(player, s, hit + 1);
        } else if (s.tick >= ComboMoves.LENGTH[hit]) {
            boolean queuedRestart = s.queued && last;
            finish(player, s);
            if (queuedRestart) start(player, s, 0);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    private static void setSlow(ServerPlayer player, boolean on) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(SLOW_ID);
        double slow = CombatConfig.MOVE_SLOW.get();
        if (on && slow > 0) {
            speed.addTransientModifier(new AttributeModifier(SLOW_ID, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** The blade connects: damage everything inside this hit's area. */
    private static void strike(ServerPlayer player, int hit) {
        ServerLevel level = (ServerLevel) player.level();
        ItemStack weapon = player.getMainHandItem();
        double range = CombatConfig.RANGE[hit].get();
        double halfArc = Math.toRadians(CombatConfig.ARC[hit].get()) / 2.0;
        float multiplier = CombatConfig.DAMAGE[hit].get().floatValue();
        double knockback = CombatConfig.KNOCKBACK[hit].get();

        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0, Mth.cos(yawRad));
        // The smash (last hit) is a circle in front of the player; the slashes are cones from the player.
        boolean smash = hit == ComboMoves.COUNT - 1;
        Vec3 centre = smash ? player.position().add(forward.scale(1.5)) : player.position();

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
                Vec3 push = smash ? toTarget : forward;
                if (knockback > 0 && push.lengthSqr() > 1.0e-4) {
                    target.knockback(knockback, -push.x, -push.z, source, damage);
                }
                EnchantmentHelper.doPostAttackEffects(level, target, source);
            }
        }

        if (any && !player.isCreative()) {
            weapon.hurtAndBreak(1, player, InteractionHand.MAIN_HAND.asEquipmentSlot());
        }

        // The slash crescent is drawn by each client (SlashParticle); the server only adds the smash impact.
        if (smash) {
            Vec3 fx = player.position().add(forward.scale(1.5)).add(0, 0.2, 0);
            level.sendParticles(ParticleTypes.EXPLOSION, fx.x, fx.y, fx.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                any ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1.0f, smash ? 0.8f : 1.0f + hit * 0.1f);
    }

    private ComboServer() {}
}
