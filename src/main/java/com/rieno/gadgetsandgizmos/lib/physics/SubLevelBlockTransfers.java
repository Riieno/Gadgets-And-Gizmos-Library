package com.rieno.gadgetsandgizmos.lib.physics;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

// Report every block Sable moves between the world and sub-levels, so saved block references can follow it
public final class SubLevelBlockTransfers{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private SubLevelBlockTransfers(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Listen for completed block transfers on the server thread
    public static void register(Listener listener){
        LISTENERS.add(Objects.requireNonNull(listener));
    }

    // Check whether anyone needs transfer reports, so unobserved moves stay free
    static boolean observed(){
        return !LISTENERS.isEmpty();
    }

    // Record where each source block lives before Sable moves it
    static List<Origin> capture(ServerLevel level, Iterable<BlockPos> blocks){
        List<Origin> res = new ArrayList<>();
        for(BlockPos pos : blocks) res.add(new Origin(pos.immutable(), subLevelId(level, pos)));
        return res;
    }

    // Report the completed moves once every block has reached its destination
    static void publish(ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform, List<Origin> origins){
        if(origins.isEmpty() || LISTENERS.isEmpty()) return;
        ServerLevel destination = transform.getLevel() == null ? level : transform.getLevel();
        List<Move> moves = new ArrayList<>(origins.size());
        for(Origin origin : origins){
            BlockPos target = transform.apply(origin.pos()).immutable();
            moves.add(new Move(origin.subLevelId(), origin.pos(), subLevelId(destination, target), target, transform.getRotation()));
        }
        List<Move> res = List.copyOf(moves);
        for(Listener listener : LISTENERS) listener.moved(destination, res);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static @Nullable UUID subLevelId(ServerLevel level, BlockPos pos){
        SubLevel body = SableLevelApi.containing(level, pos);
        return body == null ? null : body.getUniqueId();
    }

    // Receives every completed transfer
    public interface Listener{
        void moved(ServerLevel level, List<Move> moves);
    }

    // One moved block; a null sub-level id means the block is in the world itself
    public record Move(@Nullable UUID fromSubLevelId, BlockPos from, @Nullable UUID toSubLevelId, BlockPos to, Rotation rotation){
        public Move{
            rotation = rotation == null ? Rotation.NONE : rotation;
        }
    }

    record Origin(BlockPos pos, @Nullable UUID subLevelId){}
}
