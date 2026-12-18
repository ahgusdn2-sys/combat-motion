package com.combatmotion.network;

import com.combatmotion.CombatMotion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Server -> clients: player {@code entityId} starts a move. {@code animation} is the player animation
 * ({@link #STOP} stops the current one). {@code slashes} holds packed slash effects, 12 floats each
 * (see Moveset.Slash#pack).
 */
public record PlayMovePayload(int entityId, Identifier animation, List<Float> slashes) implements CustomPacketPayload {
    public static final Identifier STOP = CombatMotion.id("stop");
    public static final Type<PlayMovePayload> TYPE = new Type<>(CombatMotion.id("play_move"));
    public static final StreamCodec<ByteBuf, PlayMovePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayMovePayload::entityId,
            Identifier.STREAM_CODEC, PlayMovePayload::animation,
            ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list(64 * 12)), PlayMovePayload::slashes,
            PlayMovePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
