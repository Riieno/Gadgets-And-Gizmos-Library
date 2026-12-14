package com.rieno.gadgetsandgizmos.lib.item;

import com.rieno.gadgetsandgizmos.lib.control.ControllerLinker;
import com.rieno.gadgetsandgizmos.lib.control.ControllerLinkers;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

// Exercise media movement and persistence with the same vanilla item components used in inventories.
public final class RemovableStorageRegressionChecks{
    private static Item media;
    private static Item device;
    private RemovableStorageRegressionChecks(){}

    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ((net.minecraft.core.MappedRegistry<Item>)BuiltInRegistries.ITEM).unfreeze();
        media = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "test_media"), new Media());
        device = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "test_reader"), new Reader());
        BuiltInRegistries.ITEM.freeze();
        directStorage();
        emptyReader();
        removableStorage();
        swapMedia();
        copiedReader();
        serializedMedia();
        installationPolicy();
        sharedClusterMedia();
        clusterMediaLifecycle();
        repeatedClusterTargets();
        predictedSlotTransfers();
        slotTransferCounts();
        rejectedSlotTransfers();
        System.out.println("All thirteen removable storage regression checks passed.");
    }

    private static void predictedSlotTransfers(){
        int[] changes = {0};
        var inventory = new com.rieno.gadgetsandgizmos.lib.inventory.SingleItemSlotInventory(1,
                (slot, stack) -> stack.is(media), slot -> changes[0]++);
        ItemStack held = new ItemStack(media, 3);
        ItemStorageData.write(held, data("retained targets"));
        require(com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, held, true, true), "Client insertion was not predicted");
        require(held.getCount() == 3 && inventory.getStackInSlot(0).isEmpty() && changes[0] == 0, "Prediction changed the inventory");
        require(com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, held, true, false), "Server insertion failed");
        ItemStack preview = com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.takeOne(inventory, 0, true);
        ItemStorageData.write(preview, data("preview edit"));
        require(!inventory.getStackInSlot(0).isEmpty() && changes[0] == 1, "Predicted extraction removed the installed media");
        require(ItemStorageData.read(inventory.getStackInSlot(0)).getString("Targets").equals("retained targets"), "Extraction preview shared mutable media");
        ItemStack removed = com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.takeOne(inventory, 0, false);
        require(removed.getCount() == 1 && ItemStorageData.read(removed).getString("Targets").equals("retained targets"), "Removal lost stored targets");
        require(inventory.getStackInSlot(0).isEmpty() && changes[0] == 2
                && com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.takeOne(inventory, 0, false).isEmpty(), "Removal duplicated media");
    }

    private static void slotTransferCounts(){
        var inventory = new net.neoforged.neoforge.items.ItemStackHandler(1);
        ItemStack held = new ItemStack(media, 3);
        ItemStorageData.write(held, data("original targets"));
        require(com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, held, true, false), "Survival insertion failed");
        require(held.getCount() == 2 && inventory.getStackInSlot(0).getCount() == 1, "Survival insertion did not move exactly one item");
        ItemStorageData.write(held, data("edited hand"));
        require(ItemStorageData.read(inventory.getStackInSlot(0)).getString("Targets").equals("original targets"), "Installed media shares the hand stack");
        inventory.extractItem(0, 1, false);
        require(com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, held, false, false)
                && held.getCount() == 2 && inventory.getStackInSlot(0).getCount() == 1, "Creative insertion consumed the hand");
    }

    private static void rejectedSlotTransfers(){
        var inventory = new com.rieno.gadgetsandgizmos.lib.inventory.SingleItemSlotInventory(1, (slot, stack) -> stack.is(media), slot -> {});
        ItemStack held = new ItemStack(media, 2);
        require(!com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, -1, held, true, false), "Invalid slot accepted media");
        require(!com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, new ItemStack(device), true, false), "Slot accepted an invalid item");
        inventory.setStackInSlot(0, new ItemStack(media));
        require(!com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(inventory, 0, held, true, false)
                && held.getCount() == 2, "Occupied slot replaced or merged media");
        var rejecting = new net.neoforged.neoforge.items.ItemStackHandler(1){
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){ return simulate ? ItemStack.EMPTY : stack; }
        };
        require(!com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.insertOne(rejecting, 0, held, true, false)
                && held.getCount() == 2, "Failed insertion consumed the hand");
        require(com.rieno.gadgetsandgizmos.lib.inventory.SlotItemTransfers.takeOne(inventory, 1, false).isEmpty(), "Invalid extraction returned an item");
    }

    private static CompoundTag data(String value){ CompoundTag tag = new CompoundTag(); tag.putString("Targets", value); return tag; }
    private static ItemStack reader(String value){
        ItemStack reader = new ItemStack(device);
        ItemStack cassette = new ItemStack(media);
        ItemStorageData.write(cassette, data(value));
        ItemStorageData.insert(reader, cassette);
        return reader;
    }
    private static void directStorage(){
        ItemStack stack = new ItemStack(media);
        ItemStorageData.write(stack, data("legacy"));
        require(ItemStorageData.resolve(stack) == stack && ItemStorageData.read(stack).getString("Targets").equals("legacy"), "Direct item storage changed");
        require(!stack.has(DataComponents.CONTAINER), "Direct storage acquired an embedded slot");
    }
    private static void emptyReader(){
        ItemStack stack = new ItemStack(device);
        ItemStorageData.write(stack, data("lost"));
        require(ItemStorageData.resolve(stack).isEmpty() && !stack.has(DataComponents.CUSTOM_DATA), "Empty reader accepted target data");
    }
    private static void removableStorage(){
        ItemStack stack = reader("first");
        ItemStorageData.write(stack, data("edited"));
        ItemStack cassette = ItemStorageData.resolve(stack);
        ItemStorageData.insert(stack, ItemStack.EMPTY);
        require(ItemStorageData.resolve(stack).isEmpty() && ItemStorageData.read(cassette).getString("Targets").equals("edited"), "Ejection lost edited media data");
        require(!stack.has(DataComponents.CUSTOM_DATA), "Reader retained a separate database");
    }
    private static void swapMedia(){
        ItemStack stack = reader("first");
        ItemStack first = ItemStorageData.resolve(stack);
        ItemStack second = new ItemStack(media);
        ItemStorageData.write(second, data("second"));
        ItemStorageData.insert(stack, second);
        ItemStorageData.write(stack, data("second edited"));
        require(ItemStorageData.read(first).getString("Targets").equals("first"), "Swapping media overwrote the removed cassette");
        require(ItemStorageData.read(second).getString("Targets").equals("second"), "Insertion leaked a mutable stack reference");
    }
    private static void copiedReader(){
        ItemStack original = reader("original");
        ItemStack copy = original.copy();
        ItemStorageData.write(copy, data("copy"));
        require(ItemStorageData.read(original).getString("Targets").equals("original"), "Copying a reader shared mutable media");
    }
    private static void serializedMedia(){
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ItemStack original = reader("persisted");
        ItemStack restored = ItemStack.parseOptional(registries, (CompoundTag)original.save(registries));
        require(ItemStorageData.read(restored).getString("Targets").equals("persisted"), "Reload lost embedded media data");
        ItemStack cassette = ItemStorageData.resolve(restored);
        ItemStorageData.insert(restored, ItemStack.EMPTY);
        ItemStack restoredCassette = ItemStack.parseOptional(registries, (CompoundTag)cassette.save(registries));
        require(ItemStorageData.read(restoredCassette).getString("Targets").equals("persisted"), "Reload lost standalone media data");
    }
    private static void installationPolicy(){
        require(ControllerLinkers.canInstall(new ItemStack(media)), "Removable media cannot be installed");
        require(!ControllerLinkers.canInstall(new ItemStack(device)), "Reader can be installed as media");
        require(!ControllerLinkers.canInstall(ItemStack.EMPTY), "Empty stack can be installed");
    }

    private static com.rieno.gadgetsandgizmos.lib.control.ComputeTargetMedia<String> pool(){
        return new com.rieno.gadgetsandgizmos.lib.control.ComputeTargetMedia<>(
                stack -> java.util.List.of(ItemStorageData.read(stack).getString("Targets")), (first, second) -> {
                    var values = new java.util.LinkedHashSet<>(first); values.addAll(second); return java.util.List.copyOf(values);
                });
    }
    private static ItemStack cassette(String target){ ItemStack stack = new ItemStack(media); ItemStorageData.write(stack, data(target)); return stack; }

    private static void sharedClusterMedia(){
        Module first = new Module(cassette("alpha"), cassette("beta"));
        Module second = new Module(cassette("gamma"));
        var modules = java.util.List.of(first, second);
        var one = pool(); var two = pool();
        require(one.read(modules).equals(java.util.List.of("alpha", "beta", "gamma")), "Cluster omitted another module/layer's cassette");
        require(two.read(modules).equals(one.snapshot()), "Two controllers did not see the same shared media");
        require(first.media.size() == 2 && second.media.size() == 1, "Reading cluster targets moved or consumed media");
    }

    private static void clusterMediaLifecycle(){
        Module first = new Module(cassette("alpha")); Module second = new Module(cassette("beta"));
        var modules = java.util.List.of(first, second); var one = pool(); var two = pool();
        one.read(modules); two.read(modules);
        ItemStorageData.write(first.media.getFirst(), data("edited"));
        require(one.read(modules).equals(java.util.List.of("edited", "beta")) && two.read(modules).equals(one.snapshot()), "Shared edits did not reach both controllers");
        second.media.clear();
        require(one.read(modules).equals(java.util.List.of("edited")), "Ejected media retained target access");
        first.enabled = false;
        require(one.read(modules).isEmpty(), "Disabled module retained target access");
        first.enabled = true;
        require(one.read(modules).equals(java.util.List.of("edited")), "Reconnected module lost its media targets");
        require(one.read(java.util.List.of()).isEmpty(), "Disconnected cluster retained targets");
    }

    private static void repeatedClusterTargets(){
        Module first = new Module(cassette("same")); Module second = new Module(cassette("same"));
        var one = pool(); var modules = java.util.List.of(first, second); var snapshot = one.read(modules); long revision = one.revision();
        require(snapshot.size() == 1, "Repeated target was duplicated");
        for(int idx = 0; idx < 1000; idx++) require(one.read(modules) == snapshot && one.revision() == revision, "Unchanged cluster rebuilt target snapshots");
        second.media.clear();
        require(one.read(modules) == snapshot && one.revision() == revision, "Removing a duplicate changed the effective targets");
        first.media.clear();
        require(one.read(modules).isEmpty() && one.revision() > revision, "Removing the final source did not invalidate targets");
    }

    private static final class Module implements com.rieno.gadgetsandgizmos.lib.control.UpgradeModule{
        private final java.util.List<ItemStack> media = new java.util.ArrayList<>();
        private boolean enabled = true;
        private Module(ItemStack... stacks){ media.addAll(java.util.List.of(stacks)); }
        @Override public boolean enabled(){ return enabled; }
        @Override public java.util.List<ItemStack> targetMedia(){ return java.util.List.copyOf(media); }
        @Override public net.neoforged.neoforge.items.IItemHandler inventory(){ return new net.neoforged.neoforge.items.ItemStackHandler(0); }
        @Override public com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup multiblock(){ return null; }
        @Override public java.util.List<ItemStack> contentsDrops(){ return java.util.List.of(); }
        @Override public boolean interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit){ return false; }
    }
    private static void require(boolean result, String message){ if(!result) throw new AssertionError(message); }

    private static final class Media extends Item implements ControllerLinker{ private Media(){ super(new Properties().stacksTo(1)); } }
    private static final class Reader extends Item implements ControllerLinker, RemovableItemStorage{
        private Reader(){ super(new Properties().stacksTo(1)); }
        @Override public boolean canInstallInController(){ return false; }
        @Override public ItemStack storageItem(ItemStack carrier){ return ItemStorageData.inserted(carrier); }
        @Override public void storageItem(ItemStack carrier, ItemStack storage){ ItemStorageData.insert(carrier, storage); }
    }
}
