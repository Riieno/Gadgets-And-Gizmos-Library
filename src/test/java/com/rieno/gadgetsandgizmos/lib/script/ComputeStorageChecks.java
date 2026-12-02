package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.compat.computercraft.PortableMediaMount;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ComputeStorageChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var root = Files.createTempDirectory("gng-compute-storage-checks-");
        var disk = new ScriptDirectoryStorage(root.resolve("ssd"), 1024 * 1024);
        disk.mkdir("scripts"); disk.write("scripts/test.lua", "return 42".getBytes());
        check(disk.exists("scripts/test.lua") && disk.directory("scripts"), "Directories and files persist");
        var reloaded = new ScriptDirectoryStorage(root.resolve("ssd"), 1024 * 1024);
        check(new String(reloaded.read("scripts/test.lua")).equals("return 42"), "A new provider reads the same disk");
        check(disk.localPath("").orElseThrow().equals(root.resolve("ssd").toRealPath()), "Disk roots expose their existing local directory");
        check(disk.localPath("scripts/test.lua").orElseThrow().equals(root.resolve("ssd/scripts/test.lua").toRealPath()), "Files expose their actual local path");
        fails(() -> disk.localPath("../escape"), "Explorer rejects parent traversal");
        fails(() -> disk.write("../escape", new byte[1]), "Parent traversal rejected");
        fails(() -> disk.delete(""), "Root deletion rejected");
        var quota = new ScriptDirectoryStorage(root.resolve("quota"), 8);
        quota.write("full", new byte[8]); fails(() -> quota.write("extra", new byte[1]), "Quota enforced");
        quota.write("full", new byte[4]); quota.write("extra", new byte[4]);
        check(quota.used() == 8, "Overwrite reclaims capacity");
        quota.move("extra", "renamed"); check(quota.exists("renamed") && !quota.exists("extra"), "Rename retains data");
        ItemStack item = new ItemStack(Items.PAPER); UUID id = PortableMedia.id(item);
        check(PortableMedia.matches(item.copy(), id), "The media identity follows item copies");
        PortableMedia.label(item, "Shared scripts"); check(PortableMedia.label(item).equals("Shared scripts"), "Disk labels persist on the item");
        check(!PortableMedia.id(new ItemStack(Items.PAPER)).equals(id), "New disks have separate identities");
        var connected = new AtomicBoolean(true);
        var guarded = new ScriptAvailableStorage(disk, connected::get);
        check(guarded.localPath("").equals(disk.localPath("")), "Availability wrappers retain local directories");
        var api = ScriptStorageApi.bind(() -> guarded);
        var handle = (Map<?, ?>)call(api, "open", "opened.lua", "w")[0];
        call((ScriptCallable)handle.get("write"), "retained"); connected.set(false);
        fails(() -> guarded.localPath(""), "Disconnected storage cannot reveal local directories");
        fails(() -> call((ScriptCallable)handle.get("close")), "Ejected media invalidates an open writer");
        connected.set(true); check(disk.read("opened.lua").length == 0, "A rejected flush does not alter its disk");
        var media = new ScriptDirectoryStorage(root.resolve("minidisk"), 125_000);
        var mount = new PortableMediaMount(media);
        try(var channel = mount.openFile("portable.lua", Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE))){ channel.write(ByteBuffer.wrap("return 7".getBytes())); }
        check(new String(media.read("portable.lua")).equals("return 7"), "CC writes use the same media files");
        media.write("from_acc.lua", "return 9".getBytes());
        try(var channel = mount.openForRead("from_acc.lua")){
            var buffer = ByteBuffer.allocate(8); channel.read(buffer); check(new String(buffer.array()).equals("return 9"), "CC reads ACC-written media files");
        }
        var mounted = new ScriptMountedStorage(disk).mount("disk", media);
        check(mounted.localPath("disk/from_acc.lua").equals(media.localPath("from_acc.lua")), "Mounted disks retain their local files");
        var nativeMedia = new com.rieno.gadgetsandgizmos.lib.compat.computercraft.ComputerCraftMountStorage(mount);
        check(nativeMedia.localPath("").equals(media.localPath("")), "CC media adapters expose the same local directory");
        reveal(disk, "", root.resolve("ssd"));
        reveal(disk, "scripts", root.resolve("ssd/scripts"));
        reveal(disk, "scripts/test.lua", root.resolve("ssd/scripts"));
        reveal(nativeMedia, "from_acc.lua", root.resolve("minidisk"));
        var missing = new net.minecraft.nbt.CompoundTag(); missing.putString("Root", "disk"); missing.putString("Path", "missing.lua");
        check(!ScriptFileService.reveal(Map.of("disk", new ScriptFileService.Root("Disk", disk)), missing).getBoolean("Success"), "Missing files do not reveal arbitrary paths");
        var inventory = new net.neoforged.neoforge.items.ItemStackHandler(2);
        inventory.setStackInSlot(0, item.copy()); inventory.setStackInSlot(1, new ItemStack(Items.DIAMOND));
        var contents = com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.drain(List.of(inventory));
        check(contents.size() == 2 && PortableMedia.matches(contents.getFirst(), id), "Draining contents retains portable media identity");
        check(inventory.getStackInSlot(0).isEmpty() && inventory.getStackInSlot(1).isEmpty(), "Draining empties the original inventory");
        check(com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.drain(List.of(inventory)).isEmpty(), "Repeated draining cannot duplicate items");
        var entity = new net.minecraft.world.level.block.entity.ChestBlockEntity(net.minecraft.core.BlockPos.ZERO, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.preserve(entity, () -> {
            check(com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.isPreserved(entity), "Transfers preserve their entity");
            com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.preserve(entity, () -> true);
            check(com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.isPreserved(entity), "Nested transfers retain the outer scope");
            return true;
        });
        fails(() -> com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.preserve(entity, () -> { throw new IllegalStateException("test"); }), "Transfer exceptions propagate");
        check(!com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityContentsDrops.isPreserved(entity), "Transfer scopes clear after exceptions");
        runLua(mounted, "local f=assert(fs.open('saved.lua','w')); f.write('return 42'); f.close(); assert(dofile('saved.lua')==42); local m=assert(fs.open('disk/shared.lua','w')); m.write('return 77'); m.close(); assert(fs.exists('disk/shared.lua')); assert(fs.getCapacity('disk')==125000)");
        runLua(mounted, "assert(dofile('saved.lua')==42); assert(dofile('disk/shared.lua')==77); local files=fs.list('disk'); assert(#files==3); fs.makeDir('nested'); fs.copy('saved.lua','nested/copy.lua'); assert(dofile('nested/copy.lua')==42)");
        var snapshot = new ScriptMemoryStorage(1024 * 1024); ScriptFiles.snapshot(media, snapshot, Set.of());
        snapshot.write("shared.lua", "changed".getBytes()); check(new String(media.read("shared.lua")).equals("return 77"), "Preview edits are isolated");
        check(item.getHoverName().getString().equals("Shared scripts"), "Media labels change the item display name");
        PortableMedia.label(item, null); check(PortableMedia.customLabel(item) == null && !item.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "Clearing a label restores the default item name");
        var labelled = new ScriptLabelledStorage(media, () -> PortableMedia.customLabel(item), value -> PortableMedia.label(item, value));
        var volume = new com.rieno.gadgetsandgizmos.lib.control.ComputeResources.Volume(id, "Minidisk", true, 125_000, labelled);
        var methods = com.rieno.gadgetsandgizmos.lib.control.ComputeResources.driveMethods(volume, "disk");
        methods.call("setDiskLabel", List.of("Portable scripts"));
        check(methods.call("getDiskLabel", List.of())[0].equals("Portable scripts") && volume.label().equals("Portable scripts"), "Drive APIs read live labels after renaming");
        check(item.getHoverName().getString().equals("Portable scripts"), "Drive renaming changes the carried item name");
        check(((Number)methods.call("getFreeSpace", List.of())[0]).longValue() == media.freeSpace(), "Drive API reports actual free bytes");
        check(new com.rieno.gadgetsandgizmos.lib.compat.computercraft.PortableMediaProvider().getLabel(null, item).equals("Portable scripts"), "CC media reads the same label");
        var first = new ScriptDirectoryStorage(root.resolve("pool-one"), 16);
        var second = new ScriptDirectoryStorage(root.resolve("pool-two"), 32);
        var pool = new ScriptPooledStorage(List.of(first, second));
        pool.write("first", new byte[16]); pool.write("second", new byte[32]);
        check(first.exists("first") && !first.exists("second") && second.exists("second"), "Pooled writes fill physical disks in order");
        check(pool.capacity() == 48 && pool.used() == 48 && pool.freeSpace() == 0, "Pool quota combines each physical disk");
        var catalog = (net.minecraft.nbt.CompoundTag)ScriptFileService.catalog(Map.of("ssd", new ScriptFileService.Root("SSD", pool))).getList("Roots", 10).getFirst();
        check(catalog.getLong("Capacity") == 48 && catalog.getLong("FreeSpace") == 0, "File browser receives combined capacity and remaining space");
        check(pool.list("").size() == 2, "The pool exposes one merged directory");
        var request = new net.minecraft.nbt.CompoundTag(); request.putString("Action", "create"); request.putString("Root", "ssd"); request.putString("Path", "third"); request.putString("Source", "x");
        request.putString("Action", "store");
        var full = ScriptFileService.handle(Map.of("ssd", new ScriptFileService.Root("SSD", pool)), request);
        check(!full.getBoolean("Success") && full.getBoolean("StorageFull"), "Full saves return an explicit toast response");
        fails(() -> pool.write("first", new byte[17]), "A rejected overwrite preserves the existing file");
        check(pool.read("first").length == 16 && pool.used() == 48, "Failed pooled saves leave every file intact");
        pool.delete("second"); pool.write("first", new byte[17]);
        check(second.exists("first") && !first.exists("first"), "Growing files can move to a disk with room");
        pool.write("reclaimed", new byte[16]); check(first.exists("reclaimed"), "Later writes reclaim space in earlier disks");
        pool.move("first", "renamed"); check(!pool.exists("first") && pool.read("renamed").length == 17, "Rename retains physical storage without copying data");
        var poolApi = ScriptStorageApi.bind(() -> pool);
        check(((Number)call(poolApi, "getFreeSpace", "")[0]).longValue() == 15, "Lua filesystem reports pooled free space");
        var active = new AtomicBoolean(true);
        var poolMount = PortableMediaMount.connected(pool, active::get);
        check(poolMount.getCapacity() == 48 && poolMount.getRemainingSpace() == 15, "CC mounted pools report combined space");
        active.set(false); fails(() -> poolMount.openForRead("renamed"), "Detached native mounts reject stale handles");
        var limit = new ScriptDirectoryStorage(root.resolve("limit"), 512L * 1024);
        limit.write("boundary", new byte[512 * 1024]); fails(() -> limit.write("overflow", new byte[1]), "512 KB SSD quota is exact");
        limit.capacity(1024 * 1024); check(limit.freeSpace() == 512 * 1024 && limit.read("boundary").length == 512 * 1024, "Capacity upgrades retain existing scripts");
        var floppy = new ScriptDirectoryStorage(root.resolve("floppy"), 480L * 1024);
        floppy.write("boundary", new byte[480 * 1024]); fails(() -> floppy.write("overflow", new byte[1]), "480 KB minidisk quota is exact");
        check(com.rieno.gadgetsandgizmos.lib.control.ComputeMediaIndicators.status(74, 100) == 0
                && com.rieno.gadgetsandgizmos.lib.control.ComputeMediaIndicators.status(75, 100) == 1
                && com.rieno.gadgetsandgizmos.lib.control.ComputeMediaIndicators.status(95, 100) == 2, "Capacity indicators change at 75 and 95 percent");
        runLua(new ScriptMountedStorage(pool).mount("ssd", pool), "assert(fs.getCapacity('ssd')==48); assert(fs.getFreeSpace('ssd')==15)");
        runLua(new ScriptHost(){
            @Override public ScriptFileStorage fileStorage(){ return mounted; }
            @Override public List<ScriptDevice> devices(){ return List.of(new ScriptDevice("disk", "drive", Set.of(), Set.of(), Set.of(), methods.names())); }
            @Override public Object[] call(String name, String method, List<Object> args) throws Exception{ return methods.call(method, args); }
        }, "assert(disk.isPresent('disk')); disk.setLabel('disk','Lua scripts'); assert(disk.getLabel('disk')=='Lua scripts'); assert(disk.getFreeSpace('disk')==fs.getFreeSpace('disk')); disk.setLabel('disk',nil); assert(disk.getLabel('disk')==nil)");
        indexedStorage(root);
        sharedRoot(root);
        cachedVolumes(root);
        unchangedCapacity(root);
        System.out.println("Compute storage checks passed: " + checks + " assertions");
    }
    private static void unchangedCapacity(java.nio.file.Path root) throws Exception{
        var directories = new ScriptMediaDirectories(root.resolve("contention"));
        var id = UUID.randomUUID(); var disk = directories.open(id, ScriptMediaDirectories.Kind.SSD, 64);
        synchronized(disk){
            var future = java.util.concurrent.CompletableFuture.supplyAsync(() -> directories.open(id, ScriptMediaDirectories.Kind.SSD, 64));
            check(future.get(2, java.util.concurrent.TimeUnit.SECONDS) == disk, "Reopening unchanged media never waits for a concurrent usage scan");
        }
        check(directories.open(id, ScriptMediaDirectories.Kind.SSD, 128).capacity() == 128, "Changed capacities still update the shared storage quota");
    }
    private static void cachedVolumes(java.nio.file.Path root) throws Exception{
        var field = PortableMedia.class.getDeclaredField("VOLUMES"); field.setAccessible(true);
        @SuppressWarnings("unchecked") var directories = (Map<net.minecraft.server.MinecraftServer, ScriptMediaDirectories>)field.get(null);
        directories.put(null, new ScriptMediaDirectories(root.resolve("volume-cache")));
        try{
            var enabled = new AtomicBoolean(true);
            var registry = (net.minecraft.core.MappedRegistry<net.minecraft.world.item.Item>)net.minecraft.core.registries.BuiltInRegistries.ITEM;
            registry.unfreeze();
            var media = new com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem(new net.minecraft.world.item.Item.Properties(),
                    com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem.Kind.SSD, 1, 64, 0, enabled::get);
            net.minecraft.core.Registry.register(registry, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "cache_check_ssd"), media);
            registry.freeze();
            class Module implements com.rieno.gadgetsandgizmos.lib.control.UpgradeModule{
                long revision; int reads; boolean available = true, tracked = true;
                net.neoforged.neoforge.items.ItemStackHandler slots = new net.neoforged.neoforge.items.ItemStackHandler(1){
                    @Override protected void onContentsChanged(int slot){ revision++; }
                    @Override public ItemStack getStackInSlot(int slot){ reads++; return super.getStackInSlot(slot); }
                };
                public boolean enabled(){ return available; }
                public long inventoryRevision(){ return tracked ? revision : Long.MIN_VALUE; }
                public net.neoforged.neoforge.items.IItemHandler inventory(){ return slots; }
                public com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup multiblock(){ return null; }
                public List<ItemStack> contentsDrops(){ return List.of(); }
                public boolean interact(net.minecraft.world.entity.player.Player p, net.minecraft.world.InteractionHand h, net.minecraft.world.phys.BlockHitResult hit){ return false; }
            }
            var module = new Module(); module.slots.setStackInSlot(0, new ItemStack(media));
            var cache = new com.rieno.gadgetsandgizmos.lib.control.ComputeVolumeCache();
            java.util.function.Supplier<List<com.rieno.gadgetsandgizmos.lib.control.UpgradeModule>> connected = () -> List.of(module);
            var first = cache.get(null, connected); int reads = module.reads;
            for(int i = 0; i < 1000; i++) check(cache.get(null, connected) == first, "Unchanged inventory shares one immutable media snapshot");
            check(module.reads == reads, "Tracked inventory discovery performs no slot reads without a delta");
            first.getFirst().storage().write("file", new byte[]{1});
            var renamed = module.slots.getStackInSlot(0).copy(); PortableMedia.label(renamed, "Renamed"); module.slots.setStackInSlot(0, renamed);
            var next = cache.get(null, connected);
            check(next != first && next.getFirst().label().equals("Renamed"), "Inventory label deltas invalidate descriptions immediately");
            check(first.getFirst().label().equals("Renamed"), "Previously cached handles still read live labels");
            module.slots.setStackInSlot(0, ItemStack.EMPTY);
            check(cache.get(null, connected).isEmpty(), "Media ejection invalidates the snapshot immediately");
            fails(() -> first.getFirst().storage().read("file"), "Cached handles cannot read ejected media");
            module.slots.setStackInSlot(0, new ItemStack(media)); var replacement = cache.get(null, connected);
            check(!replacement.getFirst().id().equals(first.getFirst().id()), "Replacement disks retain distinct identities");
            enabled.set(false); check(cache.get(null, connected).isEmpty(), "Item configuration changes invalidate discovery without inventory events");
            enabled.set(true); check(cache.get(null, connected).size() == 1, "Re-enabled hardware returns to the catalog");
            module.available = false; check(cache.get(null, connected).isEmpty(), "Disabled modules immediately lose their drives");
            module.available = true; module.tracked = false; var fallback = cache.get(null, connected);
            check(cache.get(null, connected) == fallback, "Untracked inventories retain descriptions when live slots match");
            PortableMedia.label(module.slots.getStackInSlot(0), "In-place");
            check(cache.get(null, connected) != fallback && cache.get(null, connected).getFirst().label().equals("In-place"), "Untracked providers detect in-place component changes");
            cache.invalidate(); check(cache.get(null, connected) != fallback, "Explicit invalidation rebuilds snapshots");
        }finally{ directories.remove(null); }
    }
    private static void indexedStorage(java.nio.file.Path root) throws Exception{
        var base = root.resolve("numbered");
        var directories = new ScriptMediaDirectories(base);
        UUID firstId = UUID.randomUUID(), secondId = UUID.randomUUID(), miniId = UUID.randomUUID();
        var first = directories.open(firstId, ScriptMediaDirectories.Kind.SSD, 64);
        var second = directories.open(secondId, ScriptMediaDirectories.Kind.SSD, 64);
        var mini = directories.open(miniId, ScriptMediaDirectories.Kind.MINIDISK, 64);
        check(!Files.exists(base), "Opening media does not create storage or an index file");
        check(first.exists("") && first.directory("") && first.list("").isEmpty() && first.used() == 0 && first.freeSpace() == 64, "Unwritten media exposes an empty virtual root and its quota");
        check(first.localPath("").isEmpty(), "Explorer cannot materialize an unwritten disk");
        var api = ScriptStorageApi.bind(() -> first);
        check(((Number)call(api, "getFreeSpace", "")[0]).longValue() == 64 && !Files.exists(base), "Lua capacity queries leave unused media unallocated");
        first.mkdir("scripts/nested"); first.move("scripts", "drafts"); first.delete("drafts/nested");
        check(first.directory("drafts") && first.list("drafts").isEmpty() && !Files.exists(base), "Empty directory operations remain virtual until a file is created");
        fails(() -> first.read("missing.lua"), "Reading a missing file does not allocate storage");
        fails(() -> first.write("missing/file", new byte[1]), "Missing-parent writes are rejected before allocation");
        fails(() -> first.write("../escape", new byte[1]), "Invalid paths are rejected before allocation");
        fails(() -> first.write("large", new byte[65]), "Quota failures do not allocate storage");
        check(!Files.exists(base), "Rejected operations create no disk directory or numbering metadata");
        var boundedBase = root.resolve("virtual-directory-limit");
        var bounded = new ScriptMediaDirectories(boundedBase).open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64);
        boolean boundedDirectories = false;
        for(int index = 0; index < 40; index++) try{ bounded.mkdir("branch" + index + "/" + "x/".repeat(500) + "leaf"); }
        catch(java.io.IOException expected){ boundedDirectories = true; break; }
        check(boundedDirectories && !Files.exists(boundedBase), "Virtual directories retain the existing entry bound without materializing media");
        var nativeMount = PortableMediaMount.connected(first, () -> true);
        check(nativeMount.getCapacity() == 64 && nativeMount.getRemainingSpace() == 64 && nativeMount.isDirectory(""), "CC can mount an unused virtual disk");
        var names = new java.util.ArrayList<String>(); nativeMount.list("", names);
        check(names.equals(List.of("drafts")) && !Files.exists(base), "Native mount inspection does not allocate a directory");
        var request = new net.minecraft.nbt.CompoundTag(); request.putString("Root", "ssd"); request.putString("Path", "");
        var reveal = ScriptFileService.reveal(Map.of("ssd", new ScriptFileService.Root("SSD", first)), request);
        check(!reveal.getBoolean("Success") && reveal.getString("Message").contains("Create a file") && !Files.exists(base), "Explorer explains why an unwritten disk has no local path");
        second.write("boot.lua", "return 42".getBytes());
        check(second.localPath("").orElseThrow().equals(base.resolve("SSD/0").toRealPath()), "The first SSD actually written receives index zero");
        check(!Files.exists(base.resolve("SSD/1")) && !Files.exists(base.resolve("minidisk")), "Other inserted media remains unallocated");
        first.write("drafts/start.lua", "return 7".getBytes());
        check(first.localPath("").orElseThrow().equals(base.resolve("SSD/1").toRealPath()) && Files.isDirectory(base.resolve("SSD/1/drafts")), "Later SSD writes increment the index and materialize virtual directories");
        mini.write("empty.lua", new byte[0]);
        check(mini.localPath("").orElseThrow().equals(base.resolve("minidisk/0").toRealPath()), "An empty file creates minidisk zero with its independent counter");
        var reloaded = new ScriptMediaDirectories(base);
        var loaded = reloaded.open(secondId, ScriptMediaDirectories.Kind.SSD, 64);
        check(new String(loaded.read("boot.lua")).equals("return 42") && loaded.localPath("").equals(second.localPath("")), "Numbered identities and files survive a fresh provider");
        var next = reloaded.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64);
        check(next.localPath("").isEmpty() && !Files.exists(base.resolve("SSD/2")), "Restarted numbering is still lazy");
        next.write("next.lua", new byte[1]);
        check(next.localPath("").orElseThrow().equals(base.resolve("SSD/2").toRealPath()), "SSD numbering continues across restarts");
        loaded.delete("boot.lua"); loaded.write("again.lua", new byte[1]);
        check(loaded.localPath("").orElseThrow().equals(base.resolve("SSD/0").toRealPath()), "An already-written disk retains its number after deleting its files");
        var poolBase = root.resolve("lazy-pool");
        var poolDirectories = new ScriptMediaDirectories(poolBase);
        var small = poolDirectories.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 8);
        var large = poolDirectories.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 32);
        var pool = new ScriptPooledStorage(List.of(small, large));
        check(pool.capacity() == 40 && pool.used() == 0 && pool.localPath("").isEmpty() && !Files.exists(poolBase), "Pool discovery creates no physical drives");
        pool.mkdir("scripts"); pool.write("scripts/large.lua", new byte[16]);
        check(small.localPath("").isEmpty() && large.localPath("").orElseThrow().equals(poolBase.resolve("SSD/0").toRealPath()), "Only the SSD selected for a pooled file is allocated");
        check(pool.localPath("").equals(large.localPath("")), "Explorer finds an allocated pool member after an unwritten first member");
        pool.write("small.lua", new byte[8]);
        check(small.localPath("").orElseThrow().equals(poolBase.resolve("SSD/1").toRealPath()) && pool.localPath("").orElseThrow().equals(poolBase.resolve("SSD").toRealPath()), "A pool with multiple allocated SSDs reveals their numbered parent");
        var nativeDirectories = new ScriptMediaDirectories(root.resolve("native-lazy"));
        var nativeDisk = nativeDirectories.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.MINIDISK, 16);
        var mediaMount = PortableMediaMount.connected(nativeDisk, () -> true);
        try(var channel = mediaMount.openFile("created.lua", Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE))){}
        check(Files.exists(root.resolve("native-lazy/minidisk/0/created.lua")), "CC creates a numbered directory on its first file creation");
        var migration = root.resolve("migration");
        UUID legacyId = UUID.randomUUID(), legacyMiniId = UUID.randomUUID(), emptyId = UUID.randomUUID();
        var legacy = migration.resolve("media").resolve(legacyId.toString());
        var legacyMini = migration.resolve("media").resolve(legacyMiniId.toString());
        var empty = migration.resolve("media").resolve(emptyId.toString());
        Files.createDirectories(legacy.resolve("scripts")); Files.writeString(legacy.resolve("scripts/shared.lua"), "return 99");
        Files.createDirectories(legacyMini); Files.writeString(legacyMini.resolve("portable.lua"), "return 3");
        Files.createDirectories(empty.resolve("unused/nested"));
        var converted = new ScriptMediaDirectories(migration);
        var noData = converted.open(emptyId, ScriptMediaDirectories.Kind.SSD, 64);
        check(noData.used() == 0 && !Files.exists(empty) && !Files.exists(migration.resolve("SSD")), "Old empty UUID directories are removed without consuming an index");
        var migrated = converted.open(legacyId, ScriptMediaDirectories.Kind.SSD, 64);
        check(new String(migrated.read("scripts/shared.lua")).equals("return 99") && !Files.exists(legacy) && Files.exists(migration.resolve("SSD/0/scripts/shared.lua")), "Existing SSD scripts migrate without changing identity or contents");
        var migratedMini = converted.open(legacyMiniId, ScriptMediaDirectories.Kind.MINIDISK, 64);
        check(new String(migratedMini.read("portable.lua")).equals("return 3") && !Files.exists(legacyMini) && Files.exists(migration.resolve("minidisk/0/portable.lua")), "Legacy minidisks migrate to their separate numeric directory");
        var upgraded = converted.open(legacyMiniId, ScriptMediaDirectories.Kind.SSD, 128);
        check(new String(upgraded.read("portable.lua")).equals("return 3") && !Files.exists(migration.resolve("minidisk/0")) && Files.exists(migration.resolve("SSD/1/portable.lua")), "Crafting a minidisk into an SSD moves its files into the SSD numbering sequence");
        Files.createDirectories(legacy.getParent()); Files.move(migration.resolve("SSD/0"), legacy);
        var recovered = new ScriptMediaDirectories(migration).open(legacyId, ScriptMediaDirectories.Kind.SSD, 64);
        check(new String(recovered.read("scripts/shared.lua")).equals("return 99") && !Files.exists(legacy), "Interrupted migrations recover from the recorded source directory");
        var concurrentBase = root.resolve("concurrent");
        var concurrent = new ScriptMediaDirectories(concurrentBase);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(4);
        try{
            var futures = new java.util.ArrayList<java.util.concurrent.Future<java.nio.file.Path>>();
            for(int index = 0; index < 12; index++) futures.add(executor.submit(() -> {
                var disk = concurrent.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 8); disk.write("file", new byte[1]); return disk.localPath("").orElseThrow();
            }));
            Set<java.nio.file.Path> allocated = new java.util.HashSet<>();
            for(var future : futures) allocated.add(future.get());
            check(allocated.size() == 12 && Files.exists(concurrentBase.resolve("SSD/0/file")) && Files.exists(concurrentBase.resolve("SSD/11/file")), "Concurrent first writes allocate unique sequential directory numbers");
        }finally{ executor.shutdown(); }
    }
    private static void sharedRoot(java.nio.file.Path root) throws Exception{
        var world = root.resolve("shared-root-world");
        var shared = world.resolve("gadgetsngizmos");
        var wrong = world.resolve("gadgetsandgizmos");
        var lazy = ScriptMediaDirectories.forWorld(world).open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64);
        check(lazy.list("").isEmpty() && lazy.localPath("").isEmpty() && !Files.exists(shared) && !Files.exists(wrong), "Selecting the shared root preserves lazy allocation");
        Files.createDirectories(shared.resolve("other")); Files.writeString(shared.resolve("other/settings.txt"), "keep");
        lazy.write("first.lua", "return 1".getBytes());
        check(Files.exists(shared.resolve("SSD/0/first.lua")) && Files.readString(shared.resolve("other/settings.txt")).equals("keep") && !Files.exists(wrong), "New media reuses gadgetsngizmos and preserves unrelated data");
        var existingWorld = root.resolve("old-root-world");
        var previous = existingWorld.resolve("gadgetsandgizmos");
        var canonical = existingWorld.resolve("gadgetsngizmos");
        UUID ssdId = UUID.randomUUID(), miniId = UUID.randomUUID();
        var old = new ScriptMediaDirectories(previous);
        old.open(ssdId, ScriptMediaDirectories.Kind.SSD, 64).write("saved.lua", "return 2".getBytes());
        old.open(miniId, ScriptMediaDirectories.Kind.MINIDISK, 64).write("portable.lua", "return 3".getBytes());
        Files.createDirectories(canonical.resolve("other")); Files.writeString(canonical.resolve("other/settings.txt"), "shared settings");
        Files.createDirectories(canonical.resolve("SSD")); Files.writeString(canonical.resolve("SSD/notes.txt"), "keep notes");
        Files.writeString(previous.resolve("unrelated.db"), "old unrelated data");
        var migrated = ScriptMediaDirectories.forWorld(existingWorld);
        check(new String(migrated.open(ssdId, ScriptMediaDirectories.Kind.SSD, 64).read("saved.lua")).equals("return 2")
                && Files.exists(canonical.resolve("SSD/0/saved.lua")), "Existing SSD numbers and scripts survive the root correction");
        check(new String(migrated.open(miniId, ScriptMediaDirectories.Kind.MINIDISK, 64).read("portable.lua")).equals("return 3")
                && Files.exists(canonical.resolve("minidisk/0/portable.lua")), "Existing minidisks move into the shared root");
        check(Files.readString(canonical.resolve("other/settings.txt")).equals("shared settings")
                && Files.readString(canonical.resolve("SSD/notes.txt")).equals("keep notes")
                && Files.readString(previous.resolve("unrelated.db")).equals("old unrelated data"), "Root migration leaves other data in both roots untouched");
        check(!Files.exists(previous.resolve("SSD")) && !Files.exists(previous.resolve("minidisk")) && !Files.exists(previous.resolve("media-index.json"))
                && Files.exists(canonical.resolve("media-index.json")), "Only media folders and their index are relocated");
        migrated.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64).write("next.lua", new byte[1]);
        migrated.open(UUID.randomUUID(), ScriptMediaDirectories.Kind.MINIDISK, 64).write("next.lua", new byte[1]);
        check(Files.exists(canonical.resolve("SSD/1/next.lua")) && Files.exists(canonical.resolve("minidisk/1/next.lua")), "Both numbering sequences continue after relocation");
        var partialWorld = root.resolve("partial-root-world"); var partialOld = partialWorld.resolve("gadgetsandgizmos"); var partialNew = partialWorld.resolve("gadgetsngizmos");
        UUID partialId = UUID.randomUUID(), partialMini = UUID.randomUUID();
        var partial = new ScriptMediaDirectories(partialOld);
        partial.open(partialId, ScriptMediaDirectories.Kind.SSD, 64).write("ssd.lua", "return 4".getBytes());
        partial.open(partialMini, ScriptMediaDirectories.Kind.MINIDISK, 64).write("mini.lua", "return 5".getBytes());
        Files.createDirectories(partialNew); Files.move(partialOld.resolve("SSD"), partialNew.resolve("SSD"));
        var resumed = ScriptMediaDirectories.forWorld(partialWorld);
        check(new String(resumed.open(partialId, ScriptMediaDirectories.Kind.SSD, 64).read("ssd.lua")).equals("return 4")
                && new String(resumed.open(partialMini, ScriptMediaDirectories.Kind.MINIDISK, 64).read("mini.lua")).equals("return 5")
                && !Files.exists(partialOld), "Interrupted root moves resume and remove only an empty old root");
        var uuidWorld = root.resolve("uuid-root-world"); UUID legacyId = UUID.randomUUID();
        var legacy = uuidWorld.resolve("gadgetsandgizmos/media").resolve(legacyId.toString());
        Files.createDirectories(legacy); Files.writeString(legacy.resolve("legacy.lua"), "return 6");
        var legacyDisk = ScriptMediaDirectories.forWorld(uuidWorld).open(legacyId, ScriptMediaDirectories.Kind.MINIDISK, 64);
        check(new String(legacyDisk.read("legacy.lua")).equals("return 6")
                && Files.exists(uuidWorld.resolve("gadgetsngizmos/minidisk/0/legacy.lua"))
                && !Files.exists(uuidWorld.resolve("gadgetsandgizmos")), "UUID-era data also migrates into the corrected shared root");
        var conflictWorld = root.resolve("conflicting-roots");
        var conflictOld = conflictWorld.resolve("gadgetsandgizmos"); var conflictNew = conflictWorld.resolve("gadgetsngizmos");
        new ScriptMediaDirectories(conflictOld).open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64).write("old.lua", "old".getBytes());
        new ScriptMediaDirectories(conflictNew).open(UUID.randomUUID(), ScriptMediaDirectories.Kind.SSD, 64).write("current.lua", "current".getBytes());
        String oldIndex = Files.readString(conflictOld.resolve("media-index.json")), currentIndex = Files.readString(conflictNew.resolve("media-index.json"));
        fails(() -> ScriptMediaDirectories.forWorld(conflictWorld), "Ambiguous existing media indexes are refused before moving data");
        check(Files.readString(conflictOld.resolve("SSD/0/old.lua")).equals("old") && Files.readString(conflictNew.resolve("SSD/0/current.lua")).equals("current")
                && Files.readString(conflictOld.resolve("media-index.json")).equals(oldIndex) && Files.readString(conflictNew.resolve("media-index.json")).equals(currentIndex), "Conflicting roots retain both complete copies");
    }
    private static void reveal(ScriptFileStorage storage, String path, java.nio.file.Path expected) throws Exception{
        var request = new net.minecraft.nbt.CompoundTag(); request.putString("Root", "disk"); request.putString("Path", path);
        var result = ScriptFileService.reveal(Map.of("disk", new ScriptFileService.Root("Disk", storage)), request);
        check(result.getBoolean("Success") && result.getString("Directory").equals(expected.toRealPath().toString()), "Explorer resolves the requested file or folder: " + path);
    }
    private static void runLua(ScriptFileStorage storage, String source){
        runLua(new ScriptHost(){ @Override public ScriptFileStorage fileStorage(){ return storage; } }, source);
    }
    private static void runLua(ScriptHost host, String source){
        UUID id = UUID.randomUUID(); var engine = new LuaJEngine(id, host);
        try{
            engine.submit(new ScriptRequest(id, 1, source, Map.of(), Map.of()));
            for(int tick = 0; tick < 500; tick++){
                engine.tick();
                for(var result = engine.poll(); result != null; result = engine.poll()){
                    if(!result.valid()) throw new AssertionError("Lua failed: " + result.error());
                    if(result.executed()){ check(true, "Lua file operations completed"); return; }
                }
            }
            throw new AssertionError("Lua did not finish");
        }finally{ engine.close(); }
    }
    private static Object[] call(ScriptCallable function, Object... args) throws Exception{ return function.invoke(java.util.Arrays.asList(args)).toCompletableFuture().get(); }
    private interface Action{ void run() throws Exception; }
    private static void fails(Action action, String message) throws Exception{
        try{ action.run(); }catch(Exception expected){ checks++; return; } throw new AssertionError(message);
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
