package com.rieno.gadgetsandgizmos.lib.seat;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.graph.PlayerGraphValue;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Expose whether a seat is occupied and who sits in it as typed data ports
public final class SeatData{
    public static final String SEATED_PORT = "seated";
    public static final String PLAYER_PORT = "player";
    private static final List<TagKey<Block>> SEAT_TAGS = List.of(seatTag("c", "seats"), seatTag("neoforge", "seats"));
    private static final Set<String> SEAT_WORDS = Set.of("seat", "seats", "chair", "chairs", "armchair", "stool", "bench",
            "sofa", "couch", "throne", "pew");

    // Prevent construction
    private SeatData(){}

    // Check for a registered or tagged seat, a block named as a seat, or a block an entity seat is mounted on
    public static boolean isSeat(@Nullable Level level, @Nullable BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity blockEntity){
        if(level == null || pos == null || state == null || state.isAir()) return false;
        if(MountedSeatRegistry.isSeat(level, pos, state, blockEntity) || SEAT_TAGS.stream().anyMatch(state::is)) return true;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(Arrays.stream(id.getPath().split("[_/]")).anyMatch(SEAT_WORDS::contains)) return true;
        return seatMount(level, pos) != null;
    }

    // Get the readable seat ports, empty when the block is not a seat
    public static Map<String, String> readableData(@Nullable Level level, @Nullable BlockPos pos, @Nullable BlockState state,
                                                   @Nullable BlockEntity blockEntity){
        if(!isSeat(level, pos, state, blockEntity)) return Map.of();
        Map<String, String> ports = new LinkedHashMap<>();
        ports.put(SEATED_PORT, "boolean");
        ports.put(PLAYER_PORT, PlayerGraphValue.TYPE);
        return Collections.unmodifiableMap(ports);
    }

    // Read one seat port, or null when the port or block is not a seat's
    public static @Nullable GraphValue read(@Nullable Level level, @Nullable BlockPos pos, @Nullable BlockState state,
                                            @Nullable BlockEntity blockEntity, String port){
        if(!SEATED_PORT.equals(port) && !PLAYER_PORT.equals(port)) return null;
        if(!isSeat(level, pos, state, blockEntity)) return null;
        LivingEntity occupant = occupant(level, pos);
        if(SEATED_PORT.equals(port)) return GraphValue.bool(occupant != null);
        return occupant == null ? PlayerGraphValue.reference(null) : PlayerGraphValue.capture(occupant);
    }

    // Get the player or living entity sitting at a seat, preferring players
    public static @Nullable LivingEntity occupant(@Nullable Level level, @Nullable BlockPos pos){
        if(level == null || pos == null) return null;
        for(Player player : level.players()){
            if(!player.isAlive() || player.isSpectator()) continue;
            for(Entity vehicle = player.getVehicle(); vehicle != null; vehicle = vehicle.getVehicle()){
                if(MountedSeatRegistry.isMountedAt(level, pos, vehicle)) return player;
            }
        }
        Entity mount = seatMount(level, pos);
        if(mount == null) return null;
        for(Entity passenger : mount.getPassengers()){
            if(passenger instanceof LivingEntity living && living.isAlive()) return living;
        }
        return null;
    }

    // Find the seat entity carrying passengers at a block, in plot or world coordinates
    public static @Nullable Entity seatMount(@Nullable Level level, @Nullable BlockPos pos){
        if(level == null || pos == null) return null;
        AABB bounds = new AABB(pos).inflate(0.25D);
        Entity mount = seatMountIn(level, pos, bounds);
        if(mount != null) return mount;
        SubLevel body = SableLevelApi.containing(level, pos);
        Vec3 world = body == null ? null : SableTransformApi.toWorldPosition(body, Vec3.atCenterOf(pos));
        return world == null ? null : seatMountIn(level, pos, new AABB(world, world).inflate(1.0D));
    }

    private static @Nullable Entity seatMountIn(Level level, BlockPos pos, AABB bounds){
        for(Entity entity : level.getEntities((Entity) null, bounds, entity -> !entity.getPassengers().isEmpty()
                && !(entity instanceof LivingEntity) && !(entity instanceof VehicleEntity))){
            if(MountedSeatRegistry.isMountedAt(level, pos, entity)) return entity;
        }
        return null;
    }

    // Create one conventional seat block tag
    private static TagKey<Block> seatTag(String namespace, String path){
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }
}
