package com.rieno.gadgetsandgizmos.lib.network;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

// Send Graph Sound
@net.neoforged.fml.common.EventBusSubscriber(modid = "gadgetsngizmos", bus = net.neoforged.fml.common.EventBusSubscriber.Bus.MOD)
public record SpatialSoundPayload(String playbackId, String soundId, double x, double y, double z,
                                float volume, float pitch, boolean loop, boolean stop,
                                @Nullable UUID subLevelId, double localX, double localY, double localZ, boolean updateOnly)
        implements CustomPacketPayload {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static final Type<SpatialSoundPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "graph_sound"));
    public static final net.minecraft.network.codec.StreamCodec<RegistryFriendlyByteBuf, SpatialSoundPayload> STREAM_CODEC =
            net.minecraft.network.codec.StreamCodec.of(SpatialSoundPayload::encode, SpatialSoundPayload::decode);

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Keep callers which supply a fixed world position compatible
    public SpatialSoundPayload(String playbackId, String soundId, double x, double y, double z,
            float volume, float pitch, boolean loop, boolean stop, @Nullable UUID subLevelId,
            double localX, double localY, double localZ){
        this(playbackId, soundId, x, y, z, volume, pitch, loop, stop, subLevelId, localX, localY, localZ, false);
    }

    public SpatialSoundPayload(String playbackId, String soundId, double x, double y, double z,
            float volume, float pitch, boolean loop, boolean stop){
        this(playbackId, soundId, x, y, z, volume, pitch, loop, stop, null, x, y, z);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void register(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent evt){
        evt.registrar("1").playToClient(TYPE, STREAM_CODEC, SpatialSoundPayload::handle);
    }

    // Get the type
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                              MAIN
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Handle the graph sound
    public static void handle(SpatialSoundPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            try {
                Class<?> client = Class.forName(
                        "com.rieno.gadgetsandgizmos.lib.client.sound.SpatialSoundClient");
                client.getMethod("handle", SpatialSoundPayload.class).invoke(null, payload);
            } catch (ReflectiveOperationException ignored) {
            }
        });
    }

    // Encode the graph sound
    private static void encode(RegistryFriendlyByteBuf buffer, SpatialSoundPayload payload) {
        buffer.writeUtf(payload.playbackId(), 256);
        buffer.writeUtf(payload.soundId(), 256);
        buffer.writeDouble(payload.x());
        buffer.writeDouble(payload.y());
        buffer.writeDouble(payload.z());
        buffer.writeFloat(payload.volume());
        buffer.writeFloat(payload.pitch());
        buffer.writeBoolean(payload.loop());
        buffer.writeBoolean(payload.stop());
        buffer.writeBoolean(payload.subLevelId() != null);
        if(payload.subLevelId() != null){
            buffer.writeUUID(payload.subLevelId());
            buffer.writeDouble(payload.localX());
            buffer.writeDouble(payload.localY());
            buffer.writeDouble(payload.localZ());
        }
        buffer.writeBoolean(payload.updateOnly());
    }

    // Decode the graph sound
    private static SpatialSoundPayload decode(RegistryFriendlyByteBuf buffer) {
        SpatialSoundPayload fixed = new SpatialSoundPayload(
                buffer.readUtf(256), buffer.readUtf(256),
                buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readBoolean());
        UUID subLevel = buffer.readBoolean() ? buffer.readUUID() : null;
        double localX = subLevel == null ? fixed.x() : buffer.readDouble();
        double localY = subLevel == null ? fixed.y() : buffer.readDouble();
        double localZ = subLevel == null ? fixed.z() : buffer.readDouble();
        return new SpatialSoundPayload(fixed.playbackId(), fixed.soundId(), fixed.x(), fixed.y(), fixed.z(),
                fixed.volume(), fixed.pitch(), fixed.loop(), fixed.stop(), subLevel, localX, localY, localZ,
                buffer.isReadable() && buffer.readBoolean());
    }
}
