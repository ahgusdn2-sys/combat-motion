package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import com.combatmotion.server.ComboServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = CombatMotion.MODID)
public final class CombatNetwork {
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(AttackRequestPayload.TYPE, AttackRequestPayload.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ComboServer.onAttackRequest(player);
            }
        });
        // The client handler is registered in CombatMotionClient.
        registrar.playToClient(PlayComboPayload.TYPE, PlayComboPayload.STREAM_CODEC);
    }

    private CombatNetwork() {}
}
