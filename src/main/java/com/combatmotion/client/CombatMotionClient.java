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
import net.minecraft.world.phys.HitResult;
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
        event.enqueueWork(() -> PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1600,
                avatar -> new PlayerAnimationController(avatar, (controller, state, animSetter) -> PlayState.STOP)));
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
        // Keep the first-person arm moving too: PAL draws the full motion only in third person.
        if (entity == mc.player) {
            mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        }
    }

}
