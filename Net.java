package com.chaosweaver;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class Net {
    public record Cast(int spell) implements CustomPacketPayload {
        public static final Type<Cast> TYPE = new Type<>(ChaosWeaver.rl("cast"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cast> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Cast::spell, Cast::new);
        @Override public Type<Cast> type() { return TYPE; }
    }

    public record Color(int rgb) implements CustomPacketPayload {
        public static final Type<Color> TYPE = new Type<>(ChaosWeaver.rl("color"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Color> CODEC =
                StreamCodec.composite(ByteBufCodecs.INT, Color::rgb, Color::new);
        @Override public Type<Color> type() { return TYPE; }
    }

    public record State(int mana, int color, int readyMask) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ChaosWeaver.rl("state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, State::mana,
                ByteBufCodecs.INT, State::color,
                ByteBufCodecs.VAR_INT, State::readyMask,
                State::new);
        @Override public Type<State> type() { return TYPE; }
    }

    /** Последнее состояние, присланное сервером (читает только клиент). */
    public static volatile State last = new State(100, 0xE0102A, 0xFFFF);

    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Cast.TYPE, Cast.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) Magic.cast(sp, p.spell());
        }));
        r.playToServer(Color.TYPE, Color.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) Magic.setColor(sp, p.rgb());
        }));
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> last = p));
    }
}
