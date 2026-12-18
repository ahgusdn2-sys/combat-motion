package com.combatmotion.client;

import com.combatmotion.CombatMotion;
import com.combatmotion.item.CombatItems;
import com.combatmotion.network.InputPayload;
import com.combatmotion.network.PlayMovePayload;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.FirstPersonOffsetModifier;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Mod(value = CombatMotion.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = CombatMotion.MODID, value = Dist.CLIENT)
public final class CombatMotionClient {
    /** Animation layer for combat motions. 1500+ is the range PAL reserves for gameplay animations. */
    private static final Identifier LAYER = CombatMotion.id("combat");
    private static final int FLOATS_PER_SLASH = 12;

    /** The attack button went down on a combat weapon and the server has not heard it come up yet. */
    private static boolean pressSent;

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
        event.register(PlayMovePayload.TYPE, (payload, context) -> play(payload));
    }

    /**
     * Left click with a combat weapon goes to the server as a press instead of the vanilla attack;
     * the release is sent from the tick handler. Mining blocks stays vanilla.
     */
    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) return;
        if (!mc.player.getMainHandItem().is(CombatItems.COMBAT_WEAPONS)) return;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) return;

        event.setCanceled(true);
        event.setSwingHand(false);
        ClientPacketDistributor.sendToServer(new InputPayload(true));
        pressSent = true;
    }

    private static void play(PlayMovePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(payload.entityId());
        if (!(entity instanceof Avatar avatar)) return;

        if (PlayerAnimationAccess.getPlayerAnimationLayer(avatar, LAYER) instanceof PlayerAnimationController controller) {
            if (payload.animation().equals(PlayMovePayload.STOP)) {
                controller.stop();
            } else {
                // A hold_on_last_frame motion (charging) leaves the controller paused.
                controller.unpause();
                controller.replaceAnimationWithFade(
                        AbstractFadeModifier.standardFadeIn(2, EasingType.EASE_IN_OUT_SINE), payload.animation());
            }
        }
        List<Float> fx = payload.slashes();
        for (int i = 0; i + FLOATS_PER_SLASH <= fx.size(); i += FLOATS_PER_SLASH) {
            float[] slash = new float[FLOATS_PER_SLASH];
            for (int j = 0; j < FLOATS_PER_SLASH; j++) slash[j] = fx.get(i + j);
            PENDING_SLASHES.add(new PendingSlash(payload.entityId(), (int) slash[1], slash));
        }
    }

    /** Slash effects wait for the tick the blade connects. */
    private static final class PendingSlash {
        final int entityId;
        int ticksLeft;
        final float[] data;

        PendingSlash(int entityId, int ticksLeft, float[] data) {
            this.entityId = entityId;
            this.ticksLeft = ticksLeft;
            this.data = data;
        }
    }

    private static final List<PendingSlash> PENDING_SLASHES = new ArrayList<>();

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (pressSent && (mc.player == null || !mc.options.keyAttack.isDown())) {
            ClientPacketDistributor.sendToServer(new InputPayload(false));
            pressSent = false;
        }
        if (mc.level == null) {
            PENDING_SLASHES.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Iterator<PendingSlash> it = PENDING_SLASHES.iterator(); it.hasNext(); ) {
            PendingSlash p = it.next();
            if (--p.ticksLeft > 0) continue;
            it.remove();
            Entity entity = mc.level.getEntity(p.entityId);
            if (entity != null && entity.isAlive()) spawnSlash(entity, p.data);
        }
    }

    /** data: {type, tick, a[3], b[3], c[3], size}, vectors as [right, up, forward] (see Moveset.Slash). */
    private static void spawnSlash(Entity entity, float[] d) {
        float yaw = entity.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 a = local(right, up, forward, d[2], d[3], d[4]);
        Vec3 b = local(right, up, forward, d[5], d[6], d[7]);
        Vec3 c = local(right, up, forward, d[8], d[9], d[10]);
        Vec3 base = entity.position();
        if (d[0] > 0.5f) {
            SlashParticle.spawnArc(base.add(a), b, c, d[11]);
        } else {
            SlashParticle.spawn(base.add(a), b.normalize(), c.normalize(), d[11]);
        }
    }

    private static Vec3 local(Vec3 right, Vec3 up, Vec3 forward, float r, float u, float f) {
        return right.scale(r).add(up.scale(u)).add(forward.scale(f));
    }
}
