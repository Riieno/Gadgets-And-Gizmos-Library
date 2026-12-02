package com.rieno.gadgetsandgizmos.lib.create.schedule;

import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.simibubi.create.content.trains.schedule.ScheduleMenu;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

// Synchronize custom schedule destinations only for the player's open schedule menu
@OptionalSubscriber(modid = "gadgetsngizmos", bus = EventBusSubscriber.Bus.MOD)
public final class ScheduleDestinationPackets{
    public static final int MAX_DESTINATIONS = 512;
    public static final int MAX_NAME_LENGTH = 256;
    private static Consumer<Response> clientHandler = response -> {};

    private ScheduleDestinationPackets(){}

    // Install a client receiver without linking client classes into the server packet handler
    public static void clientHandler(Consumer<Response> handler){
        clientHandler = Objects.requireNonNull(handler);
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event){
        var registrar = event.registrar("1");
        registrar.playToServer(Request.TYPE, Request.STREAM_CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if(!(ctx.player() instanceof ServerPlayer player)
                    || !(player.containerMenu instanceof ScheduleMenu menu)
                    || menu.containerId != request.containerId()
                    || !(menu.contentHolder.getItem() instanceof ScheduleDestinationProvider provider)) return;
            List<ScheduleDestinationProvider.Destination> destinations = normalize(
                    provider.scheduleDestinations(player, menu.contentHolder));
            PacketDistributor.sendToPlayer(player, new Response(request.containerId(), request.token(), destinations));
        }));
        registrar.playToClient(Response.TYPE, Response.STREAM_CODEC, (response, ctx) ->
                ctx.enqueueWork(() -> clientHandler.accept(response)));
    }

    // Deduplicate names before bounding the response, retaining their nearest occurrence
    public static List<ScheduleDestinationProvider.Destination> normalize(List<ScheduleDestinationProvider.Destination> destinations){
        if(destinations == null) return List.of();
        var nearest = new LinkedHashMap<String, ScheduleDestinationProvider.Destination>();
        destinations.stream().filter(Objects::nonNull)
                .filter(destination -> destination.name() != null && !destination.name().isBlank()
                        && destination.name().length() <= MAX_NAME_LENGTH)
                .sorted(Comparator.comparingInt(ScheduleDestinationProvider.Destination::distance)
                        .thenComparing(ScheduleDestinationProvider.Destination::name))
                .forEach(destination -> nearest.putIfAbsent(destination.name(), destination));
        return nearest.values().stream().limit(MAX_DESTINATIONS).toList();
    }

    public record Request(int containerId, UUID token) implements CustomPacketPayload{
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                "gadgetsngizmos", "schedule_destinations_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.of(
                (buf, request) -> { buf.writeVarInt(request.containerId()); buf.writeUUID(request.token()); },
                buf -> new Request(buf.readVarInt(), buf.readUUID()));
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }
    }

    public record Response(int containerId, UUID token, List<ScheduleDestinationProvider.Destination> destinations)
            implements CustomPacketPayload{
        public static final Type<Response> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                "gadgetsngizmos", "schedule_destinations_response"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Response> STREAM_CODEC =
                StreamCodec.of(Response::encode, Response::decode);
        public Response{ destinations = List.copyOf(destinations); }
        @Override public Type<? extends CustomPacketPayload> type(){ return TYPE; }

        private static void encode(RegistryFriendlyByteBuf buf, Response response){
            if(response.destinations().size() > MAX_DESTINATIONS) throw new IllegalArgumentException("Too many schedule destinations");
            buf.writeVarInt(response.containerId());
            buf.writeUUID(response.token());
            buf.writeVarInt(response.destinations().size());
            for(var destination : response.destinations()){
                buf.writeUtf(destination.name(), MAX_NAME_LENGTH);
                buf.writeVarInt(destination.distance());
            }
        }

        private static Response decode(RegistryFriendlyByteBuf buf){
            int containerId = buf.readVarInt();
            UUID token = buf.readUUID();
            int count = buf.readVarInt();
            if(count < 0 || count > MAX_DESTINATIONS) throw new IllegalArgumentException("Invalid schedule destination count");
            List<ScheduleDestinationProvider.Destination> destinations = new ArrayList<>(count);
            for(int idx = 0; idx < count; idx++) destinations.add(
                    new ScheduleDestinationProvider.Destination(buf.readUtf(MAX_NAME_LENGTH), buf.readVarInt()));
            return new Response(containerId, token, destinations);
        }
    }
}
