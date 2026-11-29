package com.rieno.gadgetsandgizmos.lib.kinetics;

import com.rieno.gadgetsandgizmos.lib.control.FaceBoundSignalRoute;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

// Check propagation feedback and face bindings after covering their proxy cells
public final class KineticFaceChecks{
    private static int checks;

    // Exercise recursive feedback and all six original block faces
    public static void main(String[] args){
        var guard = new PropagationGuard<Object, Integer>();
        Object node = new Object();
        AtomicInteger calls = new AtomicInteger();
        Runnable[] cycle = new Runnable[1];
        cycle[0] = () -> guard.run(node, 32, () -> {
            calls.incrementAndGet();
            cycle[0].run();
        });
        cycle[0].run();
        check(calls.get() == 1, "An unchanged feedback cycle stops immediately");
        check(guard.run(node, 32, calls::incrementAndGet), "A later independent propagation can run");
        check(calls.get() == 2, "Completed branches release their state");
        guard.run(node, 32, () -> check(guard.run(node, 64, calls::incrementAndGet),
                "A rotation speed controller can propagate a changed speed"));

        Object otherFace = new Object();
        guard.run(node, 32, () -> check(guard.run(otherFace, 32, calls::incrementAndGet),
                "Different faces can contribute the same RPM"));
        Runnable[] mergedFaces = new Runnable[2];
        AtomicInteger merged = new AtomicInteger();
        mergedFaces[0] = () -> guard.run(node, 32, () -> { merged.incrementAndGet(); mergedFaces[1].run(); });
        mergedFaces[1] = () -> guard.run(otherFace, 32, () -> { merged.incrementAndGet(); mergedFaces[0].run(); });
        mergedFaces[0].run();
        check(merged.get() == 2, "Merged outputs and reciprocal belts cannot recurse back through unchanged sources");
        try{
            guard.run(node, 32, () -> { throw new IllegalStateException("check cleanup"); });
        }catch(IllegalStateException expected){
            check(guard.run(node, 32, () -> {}), "A failed propagation releases its guard");
        }

        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockPos support = new BlockPos(5, -60, -12);
        var sourcePos = support.mutable();
        var firstSlot = new KineticPropagationState(32, 1L, sourcePos, 0);
        var secondSlot = new KineticPropagationState(32, 1L, sourcePos, 1);
        check(!firstSlot.equals(secondSlot), "Equal coordinates retain independent virtual source slots");
        check(!firstSlot.equals(new KineticPropagationState(32, 2L, sourcePos, 0)), "A changed source network can propagate again");
        sourcePos.move(Direction.UP);
        check(firstSlot.source().equals(support), "Propagation keys freeze mutable source positions");
        check(new KineticPropagationState(0, null, null, -1).source() == null, "Disconnected nodes have a valid snapshot");
        for(Direction face : Direction.values()){
            BlockPos cell = support.relative(face);
            var route = new FaceBoundSignalRoute(cell, face);
            check(route.attachedPos().equals(support), "Every proxy retains its original support");
            check(route.matches(support) && !route.matches(cell), "Covering blocks are not receivers");
            for(var cover : List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.CHEST.defaultBlockState())){
                var found = route.resolveSupport(pos -> pos.equals(support) ? Blocks.STONE.defaultBlockState() : cover);
                check(support.equals(found), "Air, solids and block entities in the proxy cell cannot retarget a face");
            }
            check(route.resolveSupport(pos -> Blocks.AIR.defaultBlockState()) == null, "A removed support is unavailable");
            check(route.resolveSupport(pos -> null) == null, "An unloaded support is unavailable");
            var mutable = cell.mutable();
            var stable = new FaceBoundSignalRoute(mutable, face);
            mutable.move(face);
            check(stable.attachedPos().equals(support), "Mutable caller positions cannot move a saved binding");
        }
        System.out.println("Kinetic and face checks passed: " + checks + " assertions");
    }

    // Report the violated behaviour
    private static void check(boolean condition, String message){
        checks++;
        if(!condition) throw new AssertionError(message);
    }
}
