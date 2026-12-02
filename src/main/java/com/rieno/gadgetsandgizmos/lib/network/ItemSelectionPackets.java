package com.rieno.gadgetsandgizmos.lib.network;

import com.rieno.gadgetsandgizmos.lib.item.ItemSelectionConfig;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

// Share bounded item selection edits without loading client screens on a dedicated server
@EventBusSubscriber(modid = "gadgetsngizmos", bus = EventBusSubscriber.Bus.MOD)
public final class ItemSelectionPackets{
    private static Consumer<Opened> clientHandler = opened -> {};
    private ItemSelectionPackets(){}
    public static void clientHandler(Consumer<Opened> handler){ clientHandler = Objects.requireNonNull(handler); }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event){
        var registrar = event.registrar("1");
        registrar.playToServer(Begin.TYPE, Begin.STREAM_CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if(!(ctx.player() instanceof ServerPlayer player)) return;
            var edit = ItemSelectionConfig.begin(player, request.id, request.slot, request.token);
            if(edit != null) PacketDistributor.sendToPlayer(player, new Opened(edit.id(), edit.token(), edit.selected()));
        }));
        registrar.playToClient(Opened.TYPE, Opened.STREAM_CODEC, (opened, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(opened)));
        registrar.playToServer(Save.TYPE, Save.STREAM_CODEC, (save, ctx) -> ctx.enqueueWork(() -> {
            if(ctx.player() instanceof ServerPlayer player) ItemSelectionConfig.apply(player, save.token, save.selected);
        }));
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path){
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", path));
    }
    private static void writeIds(RegistryFriendlyByteBuf buf, List<ResourceLocation> ids){
        if(ids.size() > ItemSelectionConfig.MAX_OPTIONS) throw new IllegalArgumentException("Too many item selections");
        buf.writeVarInt(ids.size()); ids.forEach(buf::writeResourceLocation);
    }
    private static List<ResourceLocation> readIds(RegistryFriendlyByteBuf buf){
        int size = buf.readVarInt();
        if(size < 0 || size > ItemSelectionConfig.MAX_OPTIONS) throw new DecoderException("Too many item selections");
        var ids = new ArrayList<ResourceLocation>(size);
        for(int index = 0; index < size; index++) ids.add(buf.readResourceLocation());
        return ids;
    }

    public record Begin(ResourceLocation id, int slot, UUID token) implements CustomPacketPayload{
        public static final Type<Begin> TYPE = ItemSelectionPackets.type("item_selection_begin");
        public static final StreamCodec<RegistryFriendlyByteBuf, Begin> STREAM_CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeResourceLocation(packet.id); buf.writeVarInt(packet.slot); buf.writeUUID(packet.token); },
                buf -> new Begin(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID()));
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    public record Opened(ResourceLocation id, UUID token, List<ResourceLocation> selected) implements CustomPacketPayload{
        public static final Type<Opened> TYPE = ItemSelectionPackets.type("item_selection_opened");
        public static final StreamCodec<RegistryFriendlyByteBuf, Opened> STREAM_CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeResourceLocation(packet.id); buf.writeUUID(packet.token); writeIds(buf, packet.selected); },
                buf -> new Opened(buf.readResourceLocation(), buf.readUUID(), readIds(buf)));
        public Opened{ selected = List.copyOf(selected); }
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
    public record Save(UUID token, List<ResourceLocation> selected) implements CustomPacketPayload{
        public static final Type<Save> TYPE = ItemSelectionPackets.type("item_selection_save");
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> STREAM_CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeUUID(packet.token); writeIds(buf, packet.selected); },
                buf -> new Save(buf.readUUID(), readIds(buf)));
        public Save{ selected = List.copyOf(selected); }
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }
}
