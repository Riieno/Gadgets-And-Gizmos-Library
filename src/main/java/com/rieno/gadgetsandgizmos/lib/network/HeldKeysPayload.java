package com.rieno.gadgetsandgizmos.lib.network;

import com.rieno.gadgetsandgizmos.lib.control.PlayerHeldKeys;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.LinkedHashSet;
import java.util.Set;

@EventBusSubscriber(modid = "gadgetsngizmos", bus = EventBusSubscriber.Bus.MOD)
public record HeldKeysPayload(Set<String> keys) implements CustomPacketPayload{
    public static final int MAX_KEYS = 128;
    public static final Type<HeldKeysPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "held_keys"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HeldKeysPayload> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> { buf.writeVarInt(msg.keys.size()); msg.keys.forEach(key -> buf.writeUtf(key, 64)); }, buf -> {
                int size = buf.readVarInt();
                if(size < 0 || size > MAX_KEYS) throw new DecoderException("Too many held keys");
                Set<String> keys = new LinkedHashSet<>();
                for(int idx = 0; idx < size; idx++){
                    String key = buf.readUtf(64);
                    if(!key.matches("key\\.keyboard\\.[a-z0-9._]+")) throw new DecoderException("Invalid key name");
                    keys.add(key);
                }
                return new HeldKeysPayload(keys);
            });
    public HeldKeysPayload{ keys = Set.copyOf(keys); if(keys.size() > MAX_KEYS) throw new IllegalArgumentException("Too many keys"); }
    @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent evt){
        evt.registrar("1").playToServer(TYPE, STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> PlayerHeldKeys.update(ctx.player(), msg.keys)));
    }
}
