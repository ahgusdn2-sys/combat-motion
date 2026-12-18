package com.combatmotion.client;

import com.combatmotion.CombatMotion;
import com.combatmotion.ComboMoves;
import com.combatmotion.network.AttackRequestPayload;
import com.combatmotion.network.PlayComboPayload;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.zigythebird.playeranimcore.animation.layered.modifier.FirstPersonOffsetModifier;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

@Mod(value = CombatMotion.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = CombatMotion.MODID, value = Dist.CLIENT)
public final class CombatMotionClient {
    /** Animation layer for combat motions. 1500+ is the range PAL reserves for gameplay animations. */
    private static final Identifier LAYER = CombatMotion.id("combat");
    private static final Identifier[] SWORD_COMBO = {
            CombatMotion.id("sword_combo_1"),
            CombatMotion.id("sword_combo_2"),
            CombatMotion.id("sword_combo_3"),
    };

    public CombatMotionClient() {}

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1600, avatar -> {
            PlayerAnimationController controller =
                    new PlayerAnimationController(avatar, (c, state, animSetter) -> PlayState.STOP);
            // First person: draw both arms and the held items from the animated model, kept in front of the camera.
            controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
            controller.setFirstPersonConfiguration(new FirstPersonConfiguration()
                    .setShowRightArm(true).setShowLeftArm(true)
                    .setShowRightItem(true).setShowLeftItem(true));
            controller.setFirstPersonFollowsCamera(true);
            controller.addModifierLast(new FirstPersonOffsetModifier());
            return controller;
        }));
    }

    @SubscribeEvent
    static void registerHandlers(RegisterClientPayloadHandlersEvent event) {
        event.register(PlayComboPayload.TYPE, (payload, context) -> play(payload));
    }

    /** Left click with a sword starts or continues the combo instead of the vanilla attack. Mining blocks stays vanilla. */
    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) return;
        if (!ComboMoves.isSword(mc.player.getMainHandItem())) return;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) return;

        event.setCanceled(true);
        event.setSwingHand(false);
        ClientPacketDistributor.sendToServer(AttackRequestPayload.INSTANCE);
    }

    private static void play(PlayComboPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(payload.entityId());
        if (!(entity instanceof Avatar avatar)) return;
        if (payload.hit() < 0 || payload.hit() >= SWORD_COMBO.length) return;

        if (PlayerAnimationAccess.getPlayerAnimationLayer(avatar, LAYER) instanceof PlayerAnimationController controller) {
            controller.replaceAnimationWithFade(
                    AbstractFadeModifier.standardFadeIn(2, EasingType.EASE_IN_OUT_SINE),
                    SWORD_COMBO[payload.hit()]);
        }
        PENDING_SLASHES.add(new int[]{payload.entityId(), payload.hit(), ComboMoves.HIT_TICK[payload.hit()]});
    }

    /** Slash effects wait for the tick the blade connects. Entries: {entityId, hit, ticksLeft}. */
    private static final List<int[]> PENDING_SLASHES = new ArrayList<>();

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            PENDING_SLASHES.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Iterator<int[]> it = PENDING_SLASHES.iterator(); it.hasNext(); ) {
            int[] p = it.next();
            if (--p[2] > 0) continue;
            it.remove();
            Entity entity = mc.level.getEntity(p[0]);
            if (entity != null && entity.isAlive()) spawnSlash(entity, p[1]);
        }
    }

    /** Lays the crescent along the swing of each hit (see SlashParticle for the axes). */
    private static void spawnSlash(Entity entity, int hit) {
        float yaw = entity.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 base = entity.position();
        switch (hit) {
            // Diagonal down slash: the blade tip circles the right shoulder from above the head
            // down to the front-left, so the crescent follows that path.
            case 0 -> SlashParticle.spawnArc(
                    base.add(right.scale(0.35)).add(0, 1.4, 0),
                    up.add(right.scale(0.4)).subtract(forward.scale(0.2)),
                    forward.scale(0.8).subtract(right.scale(0.6)).subtract(up.scale(0.5)),
                    1.4);
            // Horizontal slash: travels left to right, laid flat and bulging forward.
            case 1 -> SlashParticle.spawn(base.add(forward.scale(0.6)).add(0, 1.1, 0),
                    right, forward, 1.4f);
            // Jump smash: travels top to bottom in front, bulging forward.
            default -> SlashParticle.spawn(base.add(forward.scale(1.1)).add(0, 1.0, 0),
                    up.scale(-1), forward, 1.3f);
        }
    }

}
