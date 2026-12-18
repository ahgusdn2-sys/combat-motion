package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the player clicked attack while holding a sword. Carries no data the server must trust. */
public record AttackRequestPayload() implements CustomPacketPayload {
    public static final AttackRequestPayload INSTANCE = new AttackRequestPayload();
    public static final Type<AttackRequestPayload> TYPE = new Type<>(CombatMotion.id("attack_request"));
    public static final StreamCodec<ByteBuf, AttackRequestPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
