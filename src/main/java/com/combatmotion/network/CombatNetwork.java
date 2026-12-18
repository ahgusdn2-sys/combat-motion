package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import com.combatmotion.server.CombatServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = CombatMotion.MODID)
public final class CombatNetwork {
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
        registrar.playToServer(InputPayload.TYPE, InputPayload.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                CombatServer.onInput(player, payload.pressed());
            }
        });
        // The client handler is registered in CombatMotionClient.
        registrar.playToClient(PlayMovePayload.TYPE, PlayMovePayload.STREAM_CODEC);
    }

    private CombatNetwork() {}
}
