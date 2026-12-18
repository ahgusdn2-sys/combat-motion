package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> clients: play combo hit {@code hit} (0-2) on the player with this entity id. */
public record PlayComboPayload(int entityId, int hit) implements CustomPacketPayload {
    public static final Type<PlayComboPayload> TYPE = new Type<>(CombatMotion.id("play_combo"));
    public static final StreamCodec<ByteBuf, PlayComboPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayComboPayload::entityId,
            ByteBufCodecs.VAR_INT, PlayComboPayload::hit,
            PlayComboPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
