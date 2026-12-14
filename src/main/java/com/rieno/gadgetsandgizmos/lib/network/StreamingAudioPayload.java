package com.rieno.gadgetsandgizmos.lib.network;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

// Only decoded, bounded PCM crosses the network. Clients never fetch arbitrary URLs.
@EventBusSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record StreamingAudioPayload(UUID id, ResourceLocation dimension, UUID scope, Vec3 local, Vec3 world,
                                   float volume, long sequence, Action action, byte[] pcm) implements CustomPacketPayload{
    public enum Action{ DATA, END, STOP }
    public static final Type<StreamingAudioPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "streaming_audio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StreamingAudioPayload> STREAM_CODEC = StreamCodec.of(StreamingAudioPayload::encode, StreamingAudioPayload::decode);
    public StreamingAudioPayload{
        java.util.Objects.requireNonNull(id); java.util.Objects.requireNonNull(dimension); java.util.Objects.requireNonNull(action);
        if(!finite(local) || !finite(world) || !Float.isFinite(volume) || volume < 0 || volume > 16)
            throw new IllegalArgumentException("Invalid streaming audio position or gain");
        if(pcm.length > 9600 || pcm.length % 2 != 0 || action != Action.DATA && pcm.length != 0 || sequence < 0)
            throw new IllegalArgumentException("Invalid streaming audio frame");
        pcm = pcm.clone();
    }
    private static boolean finite(Vec3 value){ return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z); }
    @Override public byte[] pcm(){ return pcm.clone(); }
    @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            try{ Class.forName("com.rieno.gadgetsandgizmos.lib.client.sound.StreamingAudioClient")
                    .getMethod("handle", StreamingAudioPayload.class).invoke(null, payload); }
            catch(ReflectiveOperationException error){ throw new IllegalStateException("Cannot deliver streaming audio", error); }
        }));
    }
    private static void encode(RegistryFriendlyByteBuf buffer, StreamingAudioPayload value){
        buffer.writeUUID(value.id); buffer.writeResourceLocation(value.dimension);
        buffer.writeBoolean(value.scope != null); if(value.scope != null) buffer.writeUUID(value.scope);
        vector(buffer, value.local); vector(buffer, value.world);
        buffer.writeFloat(value.volume); buffer.writeVarLong(value.sequence);
        buffer.writeEnum(value.action); buffer.writeByteArray(value.pcm);
    }
    private static StreamingAudioPayload decode(RegistryFriendlyByteBuf buffer){
        UUID id = buffer.readUUID(); var dimension = buffer.readResourceLocation(); UUID scope = buffer.readBoolean() ? buffer.readUUID() : null;
        return new StreamingAudioPayload(id, dimension, scope, vector(buffer), vector(buffer), buffer.readFloat(),
                buffer.readVarLong(), buffer.readEnum(Action.class), buffer.readByteArray(9600));
    }
    private static void vector(RegistryFriendlyByteBuf buffer, Vec3 value){ buffer.writeDouble(value.x); buffer.writeDouble(value.y); buffer.writeDouble(value.z); }
    private static Vec3 vector(RegistryFriendlyByteBuf buffer){ return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()); }
}
