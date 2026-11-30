package com.rieno.gadgetsandgizmos.lib.nbt;

import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities;
import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntityProvider;
import com.rieno.gadgetsandgizmos.lib.util.RevisionSnapshotCache;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

// Reproduce an embedded display's initial client update looking up its unfinished physical host
public final class SnapshotLoadingChecks{
    private static int checks;

    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var registry = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        cacheChecks();

        var owner = new PreviewHost();
        var tag = new CompoundTag(); tag.putString("Frame", "initial");
        int[] builds = {0};
        owner.loader = () -> {
            if(++builds[0] > 2) throw new AssertionError("Owner lookup recursively rebuilt its unfinished display");
            var display = new Display();
            display.callback = () -> {
                if(BlockEntitySnapshots.isInitializing(display)){
                    check(EmbeddedBlockEntities.find(owner, Display.class) == null,
                            "An initial client update cannot rebuild the unfinished owner's preview");
                }else{
                    check(EmbeddedBlockEntities.find(owner, Display.class) == display,
                            "Live updates can resolve the completed display through its owner");
                }
            };
            BlockEntitySnapshots.initializeClientSnapshot(display, tag, registry);
            return display;
        };
        var display = (Display)owner.getEmbeddedBlockEntityPreview();
        check(builds[0] == 1, "The crash reproducer constructs exactly one display snapshot");
        check(display.frame.equals("initial") && display.initializing, "Initial client-only frame data is still applied");
        check(tag.getString("Frame").equals("initial"), "Snapshot initialization does not mutate the source tag");
        check(!BlockEntitySnapshots.isInitializing(display), "The initialization scope ends before the preview is published");
        check(owner.getEmbeddedBlockEntityPreview() == display && builds[0] == 1, "Subsequent lookups retain the same live display");
        var update = new CompoundTag(); update.putString("Frame", "live");
        display.handleUpdateTag(update, registry);
        check(display.frame.equals("live") && !display.initializing, "Live display packets stay outside initialization scope");
        check(builds[0] == 1, "Live updates do not rebuild the embedded component");

        var outer = new Display();
        var inner = new Display();
        outer.callback = () -> {
            check(BlockEntitySnapshots.isInitializing(outer), "The outer snapshot is marked while applying its tag");
            inner.callback = () -> {
                check(BlockEntitySnapshots.isInitializing(outer) && BlockEntitySnapshots.isInitializing(inner),
                        "Nested snapshots retain both initialization scopes");
                throw new IllegalStateException("fixture failure");
            };
            try{ BlockEntitySnapshots.initializeClientSnapshot(inner, tag, registry); throw new AssertionError("Expected fixture failure"); }
            catch(IllegalStateException expected){
                check(!BlockEntitySnapshots.isInitializing(inner) && BlockEntitySnapshots.isInitializing(outer),
                        "A failed nested load releases only its own scope");
            }
            BlockEntitySnapshots.initializeClientSnapshot(outer, tag, registry);
            check(outer.updates == 1, "Re-entering the same client tag does not recurse");
        };
        BlockEntitySnapshots.initializeClientSnapshot(outer, tag, registry);
        check(!BlockEntitySnapshots.isInitializing(outer) && !BlockEntitySnapshots.isInitializing(inner),
                "All scopes are released after nested initialization");
        inner.callback = () -> {};
        BlockEntitySnapshots.initializeClientSnapshot(inner, tag, registry);
        check(inner.updates == 2, "A failed snapshot can be initialized successfully on retry");
        System.out.println("Snapshot loading checks passed: " + checks);
    }

    private static void cacheChecks(){
        var cache = new RevisionSnapshotCache<String>();
        var source = new Object();
        int[] calls = {0};
        String first = cache.get(source, 1, () -> {
            calls[0]++;
            check(cache.get(source, 1, () -> { throw new AssertionError("Re-entrant loader invoked"); }) == null,
                    "A recursive cache load returns unavailable without invoking another loader");
            return "first";
        });
        check(first.equals("first") && cache.get(source, 1, () -> "wrong").equals("first") && calls[0] == 1,
                "The completed result is cached by source and revision");
        check(cache.get(source, 2, () -> {
            check(cache.get(source, 1, () -> "wrong") == null, "A refresh does not expose a retired snapshot during loading");
            return "second";
        }).equals("second"), "A new revision replaces the completed snapshot");
        check(cache.get(new Object(), 2, () -> "replacement").equals("replacement"), "Source replacement remains part of the cache key");
        cache.invalidate();
        try{ cache.get(source, 3, () -> { throw new IllegalStateException("fixture failure"); }); throw new AssertionError("Expected fixture failure"); }
        catch(IllegalStateException expected){ check(cache.get(source, 3, () -> "retry").equals("retry"), "Failed loads release the guard for retry"); }
        String invalidated = cache.get(source, 4, () -> {
            cache.invalidate();
            check(cache.get(source, 4, () -> "wrong") == null, "Invalidation cannot bypass an active load guard");
            return "uncached";
        });
        check(invalidated.equals("uncached") && cache.get(source, 4, () -> "fresh").equals("fresh"),
                "Invalidation during loading prevents the old result from being retained");
        cache.invalidate();
        check(cache.get(source, 5, () -> null) == null && cache.get(source, 5, () -> "wrong") == null,
                "Unavailable results retain existing null caching behavior");
        var other = new RevisionSnapshotCache<String>();
        check(cache.get(source, 6, () -> other.get(source, 6, () -> "independent")).equals("independent"),
                "Different snapshot caches may load normally within one another");
    }

    private static final class PreviewHost extends ChestBlockEntity implements EmbeddedBlockEntityProvider{
        private final RevisionSnapshotCache<BlockEntity> preview = new RevisionSnapshotCache<>();
        private Supplier<BlockEntity> loader;
        private PreviewHost(){ super(BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); }
        @Override public BlockEntity getEmbeddedBlockEntityPreview(){ return preview.get(this, 0, loader); }
        @Override public void setEmbeddedBlockState(BlockState state, BlockState material, CompoundTag data){}
    }

    private static final class Display extends ChestBlockEntity{
        private Runnable callback = () -> {};
        private String frame;
        private boolean initializing;
        private int updates;
        private Display(){ super(BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); }
        @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider provider){
            updates++;
            initializing = BlockEntitySnapshots.isInitializing(this);
            frame = tag.getString("Frame");
            tag.putString("Frame", "changed by snapshot");
            callback.run();
        }
    }

    private static void check(boolean valid, String message){
        if(!valid) throw new AssertionError(message);
        checks++;
    }
}
