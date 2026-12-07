package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.inventory.GhostInventoryMenu;
import com.rieno.gadgetsandgizmos.lib.inventory.GhostSlotSelection;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.List;
import java.util.Map;

// Check legacy graph saves and inventory ghost choices without starting a game
public final class GraphFrequencyChecks{
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ItemStack first = new ItemStack(Items.DIAMOND, 32), second = new ItemStack(Items.REDSTONE, 16);
        first.set(DataComponents.CUSTOM_NAME, Component.literal("Frequency A"));
        CompoundTag data = new CompoundTag();
        data.putString("Unrelated", "kept");
        require(GraphFrequencyData.inherit(data, first, second, registries), "Unconfigured legacy bindings are inherited");
        require(GraphFrequencyData.read(data, "FrequencyFirst", registries).getCount() == 1, "Frequency items have a count of one");
        require(ItemStack.isSameItemSameComponents(GraphFrequencyData.read(data, "FrequencyFirst", registries), first),
                "Inherited item components survive serialization");
        require(!GraphFrequencyData.inherit(data, second, first, registries), "Saved frequencies override legacy bindings");
        require("kept".equals(data.getString("Unrelated")), "Migration preserves unrelated node data");
        data = data.copy();
        GraphFrequencyData.write(data, "FrequencyFirst", ItemStack.EMPTY, registries);
        GraphFrequencyData.write(data, "FrequencySecond", ItemStack.EMPTY, registries);
        require(GraphFrequencyData.hasSelection(data) && !GraphFrequencyData.inherit(data, first, second, registries),
                "Explicit clears never restore legacy frequencies");
        require(GraphFrequencyData.read(data, "FrequencyFirst", registries).isEmpty(), "Clears remove serialized stacks");
        CompoundTag ids = new CompoundTag();
        ids.putString("FrequencyFirst", "minecraft:diamond");
        ids.putString("FrequencySecond", "minecraft:redstone");
        require(GraphFrequencyData.read(ids, "FrequencyFirst", registries).is(Items.DIAMOND), "Old item IDs remain readable");
        CompoundTag defaults = new CompoundTag(), frequency = new CompoundTag(), payload = new CompoundTag();
        payload.putString("Value", "minecraft:diamond|minecraft:redstone");
        frequency.putString("Type", "frequency");
        frequency.put("Payload", payload);
        defaults.put("frequency", frequency);
        CompoundTag legacy = new CompoundTag();
        legacy.put("Defaults", defaults);
        require(GraphFrequencyData.read(legacy, "FrequencyFirst", registries).is(Items.DIAMOND)
                && GraphFrequencyData.read(legacy, "FrequencySecond", registries).is(Items.REDSTONE),
                "Default-only frequency pairs remain readable");
        GraphFrequencyData.write(legacy, "FrequencyFirst", ItemStack.EMPTY, registries);
        require(GraphFrequencyData.read(legacy, "FrequencyFirst", registries).isEmpty()
                && GraphFrequencyData.read(legacy, "FrequencySecond", registries).isEmpty(),
                "Explicit node choices override stale defaults for the whole pair");
        payload.putString("Value", "|minecraft:redstone");
        CompoundTag single = new CompoundTag();
        single.put("Defaults", defaults);
        require(GraphFrequencyData.read(single, "FrequencyFirst", registries).isEmpty()
                && GraphFrequencyData.read(single, "FrequencySecond", registries).is(Items.REDSTONE),
                "Partially empty legacy pairs keep their slot positions");
        ids.putString("FrequencyFirst", "invalid id");
        require(GraphFrequencyData.read(ids, "FrequencyFirst", registries).isEmpty(), "Invalid saved IDs are unavailable");

        TestMenu menu = new TestMenu();
        menu.setCarried(first.copy());
        require(GhostSlotSelection.accept(menu, menu.slots.get(36), menu.getCarried()), "Held inventory items can select a ghost frequency");
        require(menu.getCarried().getCount() == 32 && menu.slots.get(36).getItem().getCount() == 1,
                "Ghost choices preserve the physical carried stack");
        require(ItemStack.isSameItemSameComponents(menu.slots.get(36).getItem(), first), "Ghost choices preserve item components");
        require(!GhostSlotSelection.accept(menu, menu.slots.getFirst(), first), "Physical player slots reject ghost writes");
        menu.active = false;
        require(!GhostSlotSelection.accept(menu, menu.slots.get(36), second), "Inactive ghost slots reject writes");
        menu.active = true;
        menu.clicked(36, 0, ClickType.PICKUP, null);
        require(menu.getCarried().getCount() == 32, "Menu ghost clicks also preserve carried items");
        System.out.println("Graph frequency checks passed: legacy bindings, defaults, explicit clears, components and inventory ghost choices");
    }

    private static final class TestMenu extends GhostInventoryMenu<Object>{
        private boolean active = true;
        private TestMenu(){ super(null, 0, new Inventory(null), new Object()); }
        @Override protected Object createOnClient(RegistryFriendlyByteBuf data){ return new Object(); }
        @Override protected ItemStackHandler createGhostInventory(){ return new ItemStackHandler(2); }
        @Override protected boolean allowRepeats(){ return true; }
        @Override protected void addSlots(){
            addPlayerSlots(0, 0);
            for(int idx = 0; idx < 2; idx++) addSlot(new SlotItemHandler(ghostInventory, idx, 0, 0){
                @Override public boolean isActive(){ return active; }
            });
        }
        @Override protected void saveData(Object content){}
    }

    private static void require(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
