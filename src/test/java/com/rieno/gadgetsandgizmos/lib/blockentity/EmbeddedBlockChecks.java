package com.rieno.gadgetsandgizmos.lib.blockentity;

import com.rieno.gadgetsandgizmos.lib.control.PartialBlockMount;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

// Check nested component lookup, snapshot ownership and exact mounting offsets
public final class EmbeddedBlockChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var root = new Host();
        Host middle = new MarkedHost();
        var leaf = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        root.child = middle;
        middle.child = leaf;
        check(EmbeddedBlockEntities.find(root, Host.class) == root, "Direct native hosts take precedence");
        check(EmbeddedBlockEntities.find(root, ChestBlockEntity.class) == root, "Lookup keeps native type compatibility");
        check(EmbeddedBlockEntities.find(root, Marker.class) == middle, "Lookup resolves a nested typed component");
        check(EmbeddedBlockEntities.find(null, Marker.class) == null, "Unavailable components remain null");
        EmbeddedBlockEntities.register(root, middle);
        check(EmbeddedBlockEntities.owner(middle) == root, "Components keep their immediate physical owner");
        check(EmbeddedBlockEntities.offset(middle).y == .5, "Upper components retain their local render and hit offset");
        check(!EmbeddedBlockEntities.save(middle), "Detached snapshots never mutate a missing world");
        var display = new Display();
        middle.child = display;
        check(EmbeddedBlockEntities.components(root).equals(List.of(root, middle, display)),
                "Enumeration retains native hosts and every embedded layer in order");
        check(EmbeddedBlockEntities.findBlock(root, "minecraft:lectern") == display,
                "A selected display block ID resolves its logical component instead of the physical controller");
        check(EmbeddedBlockEntities.findBlock(root, "minecraft:chest") == root,
                "Selecting the physical block keeps the original target");
        check(EmbeddedBlockEntities.findBlock(root, "missing:block") == null,
                "Missing selections never resolve an unrelated host");
        var targets = com.rieno.gadgetsandgizmos.lib.control.ControlDeviceRegistry.connected(root, false);
        check(targets.size() == 1 && targets.getFirst().kind() == com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind.DISPLAY,
                "A display in the ACC's own cell appears without a Create discovery integration");
        check(targets.getFirst().blockId().equals("minecraft:lectern")
                && targets.getFirst().nodeId().equals("acc_display::world::0"),
                "Embedded displays retain their native block ID and stable scoped target ID");
        middle.child = root;
        check(EmbeddedBlockEntities.find(root, Runnable.class) == null, "Cycles terminate without recursive overflow");

        check(EmbeddedBlockEntities.components(root).equals(List.of(root, middle)), "Enumeration stops before repeating a cyclic component");
        var deep = root;
        for(int index = 0; index < 40; index++){
            var next = new Host(); deep.child = next; deep = next;
        }
        check(EmbeddedBlockEntities.components(root).size() == 32, "Malformed nesting has a fixed traversal bound");
        root.child = middle;
        middle.child = null;

        root.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 2));
        var items = BlockEntityContentsDrops.contents(root);
        root.getItem(0).shrink(1);
        check(items.getFirst().getCount() == 2, "Replacing a container retains independent copies of its contents");
        items.getFirst().setCount(8);
        check(root.getItem(0).getCount() == 1, "Returned contents cannot mutate the mounted source inventory");

        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        int[] changes = {0};
        var contents = new EmbeddedBlockContents(root, () -> changes[0]++);
        var data = new CompoundTag();
        data.putString("id", "minecraft:chest");
        data.putString("Test", "original");
        contents.set(Blocks.OAK_SLAB.defaultBlockState(), Blocks.STONE.defaultBlockState(), data);
        data.putString("Test", "changed");
        var saved = new CompoundTag();
        contents.write(saved, provider, false);
        check(saved.getCompound("MountedBackingEntity").getString("Test").equals("original"),
                "Backing data is copied before the source is replaced");
        var loaded = new EmbeddedBlockContents(root, () -> {});
        loaded.read(saved, provider);
        check(loaded.state().is(Blocks.OAK_SLAB) && loaded.material().is(Blocks.STONE),
                "Backing state and copycat material survive save and load");
        for(int frame = 0; frame < 3; frame++){
            var packet = new CompoundTag();
            packet.putInt("AccDisplayFrame", frame);
            contents.write(packet, provider, true);
            loaded.read(packet, provider);
            check(loaded.state().is(Blocks.OAK_SLAB) && loaded.material().is(Blocks.STONE),
                    "Incremental display packets retain the lower slab and copycat material");
            check(packet.getCompound("MountedBackingEntity").getString("Test").equals("original"),
                    "Incremental packets preserve the backing block entity's saved contents");
        }
        check(!loaded.restore() && loaded.state().is(Blocks.OAK_SLAB), "Failed restoration retains the original backing");
        contents.set(null, null, null);
        var empty = new CompoundTag();
        contents.write(empty, provider, false);
        loaded.read(empty, provider);
        check(loaded.state() == null && loaded.material() == null, "Authoritative removal packets still clear backing components");
        check(empty.isEmpty() && changes[0] == 2, "Removing one component clears only its snapshot");

        for(Direction face : Direction.values()){
            double distance = face.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? .625 : .375;
            var hit = switch(face.getAxis()){
                case X -> new Vec3(distance, 0, 0);
                case Y -> new Vec3(0, distance, 0);
                case Z -> new Vec3(0, 0, distance);
            };
            check(PartialBlockMount.surfaceOffsetPixels(hit, face) == 6, "All mounting faces preserve six-pixel offsets");
        }
        check(PartialBlockMount.surfaceOffsetPixels(new Vec3(0, 3, 0), Direction.UP) == 16
                && PartialBlockMount.surfaceOffsetPixels(new Vec3(0, -2, 0), Direction.UP) == 0,
                "Out-of-cell surface coordinates are bounded");
        threadDispatch();
        System.out.println("Embedded block checks passed: " + checks + " assertions");
    }

    private static void threadDispatch(){
        var queue = new java.util.concurrent.ConcurrentLinkedQueue<Runnable>();
        Thread owner = Thread.currentThread();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var workerFailure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        var worker = new Thread(() -> {
            try{
                BlockEntityThreadTasks.dispatch(false, queue::add, () -> {
                    check(Thread.currentThread() == owner, "Embedded lifecycle callbacks execute on the owning thread");
                    calls.incrementAndGet();
                });
            }catch(Throwable failure){ workerFailure.set(failure); }
        }, "Chunk mesh lifecycle regression worker");
        worker.start();
        try{ worker.join(5000); }catch(InterruptedException failure){ throw new AssertionError(failure); }
        check(!worker.isAlive() && workerFailure.get() == null, "Worker lookups enqueue initialization without blocking or failing");
        check(calls.get() == 0 && queue.size() == 1, "Meshing does not invoke block-entity onLoad on a worker");
        queue.remove().run();
        BlockEntityThreadTasks.dispatch(true, queue::add, calls::incrementAndGet);
        check(calls.get() == 2 && queue.isEmpty(), "Owning-thread initialization runs immediately without redundant queueing");
        boolean propagated = false;
        try{ BlockEntityThreadTasks.dispatch(true, queue::add, () -> { throw new IllegalStateException("fixture failure"); }); }
        catch(IllegalStateException expected){ propagated = true; }
        check(propagated, "Lifecycle errors remain visible on the owning thread");
    }

    private static final class Display extends net.minecraft.world.level.block.entity.LecternBlockEntity implements com.rieno.gadgetsandgizmos.lib.control.ControlDisplay{
        private Display(){ super(BlockPos.ZERO, Blocks.LECTERN.defaultBlockState()); }
        @Override public Display networkRoot(){ return this; }
        @Override public String displayMode(){ return "graph"; }
        @Override public void setDisplayMode(String mode){}
        @Override public CompoundTag displayFrame(){ return new CompoundTag(); }
        @Override public boolean interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit, int mouseButton){ return false; }
        @Override public void receiveControllerChanges(com.rieno.gadgetsandgizmos.lib.control.ControlComputer sender){}
        @Override public void releaseController(com.rieno.gadgetsandgizmos.lib.control.ControlComputer sender){}
        @Override public void invalidateControllerGraph(com.rieno.gadgetsandgizmos.lib.control.ControlComputer sender){}
    }

    private interface Marker{}
    private static class Host extends ChestBlockEntity implements EmbeddedBlockEntityProvider{
        private BlockEntity child;
        private Host(){ super(BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); }
        @Override public BlockEntity getEmbeddedBlockEntityPreview(){ return child; }
        @Override public Vec3 embeddedBlockOffset(){ return new Vec3(0, .5, 0); }
        @Override public void setEmbeddedBlockState(BlockState state, BlockState material, CompoundTag data){}
    }
    private static final class MarkedHost extends Host implements Marker{}
    private static void check(boolean valid, String message){
        if(!valid) throw new AssertionError(message);
        checks++;
    }
}
