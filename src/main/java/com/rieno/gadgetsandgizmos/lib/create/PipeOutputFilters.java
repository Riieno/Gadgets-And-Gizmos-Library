package com.rieno.gadgetsandgizmos.lib.create;

import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.SmartFluidPipeBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Let a pipe drawing from multi-fluid storage choose a fluid that a smart pipe further down its line will let through
public final class PipeOutputFilters{
    private static final int MAX_PIPES = 512;
    private static final Map<Level, Frame> FRAMES = new WeakHashMap<>();
    private PipeOutputFilters(){}

    private record Key(BlockPos pos, Direction source){}
    // Ungated means some output can be reached without passing a smart pipe
    private record Outputs(boolean ungated, List<FilteringBehaviour> gates){}
    private static final class Frame{
        private long tick = Long.MIN_VALUE;
        private final Map<Key, Outputs> outputs = new HashMap<>();
    }

    // Check whether a fluid pulled into this pipe from the source side can reach at least one output
    public static boolean accepts(FluidTransportBehaviour pipe, FluidStack fluid, Direction source){
        if(pipe == null || fluid == null || fluid.isEmpty() || source == null) return true;
        Level level = pipe.getWorld();
        if(level == null || level.isClientSide) return true;
        BlockPos sourcePos = pipe.getPos().relative(source);
        if(!level.isLoaded(sourcePos)) return true;
        // Create and addon pumps already carry a selected fluid between pipes. Only choose at a storage inlet.
        if(FluidPropagator.getPipe(level, sourcePos) != null) return true;
        var storage = level.getCapability(Capabilities.FluidHandler.BLOCK, sourcePos, source.getOpposite());
        if(storage == null || storage.getTanks() <= 1) return true;
        Outputs outputs = outputs(level, pipe.getPos(), source);
        if(outputs.ungated() || outputs.gates().isEmpty()) return true;
        for(var gate : outputs.gates()) if(gate.test(fluid)) return true;
        return false;
    }

    private static Outputs outputs(Level level, BlockPos start, Direction source){
        Frame frame;
        synchronized(FRAMES){
            frame = FRAMES.computeIfAbsent(level, key -> new Frame());
            long tick = level.getGameTime();
            if(frame.tick != tick){
                frame.tick = tick;
                frame.outputs.clear();
            }
            var cached = frame.outputs.get(new Key(start.immutable(), source));
            if(cached != null) return cached;
        }
        var res = walk(level, start, source);
        synchronized(FRAMES){ frame.outputs.put(new Key(start.immutable(), source), res); }
        return res;
    }

    // Follow connected pipes and pumps away from the source; smart pipes gate their branch
    private static Outputs walk(Level level, BlockPos start, Direction source){
        List<FilteringBehaviour> gates = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start.immutable());
        queue.add(start.immutable());
        while(!queue.isEmpty() && visited.size() <= MAX_PIPES){
            BlockPos pos = queue.removeFirst();
            if(!level.isLoaded(pos)) continue;
            var behaviour = FluidPropagator.getPipe(level, pos);
            if(behaviour == null) continue;
            if(!pos.equals(start) && behaviour.blockEntity instanceof SmartFluidPipeBlockEntity smart){
                var filter = BlockEntityBehaviour.get(smart, FilteringBehaviour.TYPE);
                if(filter == null) return new Outputs(true, List.of());
                gates.add(filter);
                continue;
            }
            for(Direction dir : FluidPropagator.getPipeConnections(level.getBlockState(pos), behaviour)){
                if(pos.equals(start) && dir == source) continue;
                BlockPos next = pos.relative(dir);
                if(!level.isLoaded(next)) continue;
                if(FluidPropagator.getPipe(level, next) != null){
                    if(visited.add(next.immutable())) queue.add(next.immutable());
                }else if(FluidPropagator.hasFluidCapability(level, next, dir.getOpposite())
                        || FluidPropagator.isOpenEnd(level, pos, dir)){
                    return new Outputs(true, List.of());
                }
            }
        }
        return new Outputs(false, List.copyOf(gates));
    }
}
