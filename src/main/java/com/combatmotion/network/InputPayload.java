package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the attack button went down ({@code pressed}) or up while holding a combat weapon. */
public record InputPayload(boolean pressed) implements CustomPacketPayload {
    public static final Type<InputPayload> TYPE = new Type<>(CombatMotion.id("input"));
    public static final StreamCodec<ByteBuf, InputPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(InputPayload::new, InputPayload::pressed);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
