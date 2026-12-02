package com.rieno.gadgetsandgizmos.lib.item;

import com.rieno.gadgetsandgizmos.lib.network.ItemSelectionPackets;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Check persistent item choices and the actual bounded network codecs without starting a game
public final class ItemSelectionConfigChecks{
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        ResourceLocation config = id("choices"), first = id("first"), second = id("second");
        ItemSelectionConfig.register(config, stack -> stack.is(Items.DIAMOND_BOOTS),
                List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET),
                List.of(new ItemSelectionConfig.Option(first, Component.literal("First")), new ItemSelectionConfig.Option(second, Component.literal("Second"))));
        ItemStack boots = new ItemStack(Items.DIAMOND_BOOTS), other = new ItemStack(Items.DIAMOND_BOOTS);
        require(ItemSelectionConfig.selected(boots, config).equals(Set.of(first, second)), "Unconfigured items enable all choices");
        CompoundTag unrelated = new CompoundTag(); unrelated.putString("Owner", "kept");
        ItemBindingData.write(boots, "other_mod:data", unrelated);
        CompoundTag local = new CompoundTag(); local.putInt("OtherSetting", 42);
        ItemBindingData.write(boots, config.toString(), local);
        boots.setDamageValue(17);
        ItemSelectionConfig.write(boots, config, List.of(first));
        require(ItemSelectionConfig.selected(boots, config).equals(Set.of(first)), "Excluded choices stay excluded");
        require(ItemSelectionConfig.selected(other, config).equals(Set.of(first, second)), "Different pairs keep separate settings");
        require(ItemBindingData.read(boots, "other_mod:data").equals(unrelated), "Other custom data survives configuration");
        require(ItemBindingData.read(boots, config.toString()).getInt("OtherSetting") == 42 && boots.getDamageValue() == 17,
                "Existing configuration fields and damage survive selection edits");
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var saved = boots.save(registries);
        ItemStack restored = ItemStack.parseOptional(registries, (CompoundTag) saved);
        require(ItemSelectionConfig.selected(restored, config).equals(Set.of(first)), "Selections survive item serialization");
        ItemSelectionConfig.write(boots, config, List.of());
        require(ItemSelectionConfig.selected(boots, config).isEmpty(), "Every type can be disabled");
        boolean rejected = false;
        try{ ItemSelectionConfig.write(boots, config, List.of(id("unknown"))); }catch(IllegalArgumentException expected){ rejected = true; }
        require(rejected && ItemSelectionConfig.selected(boots, config).isEmpty(), "Unknown options cannot mutate saved choices");
        ItemSelectionConfig.write(boots, config, List.of(first, second));
        require(ItemSelectionConfig.selected(boots, config).equals(Set.of(first, second)), "All choices can be restored");
        rejected = false;
        try{ ItemSelectionConfig.register(config, stack -> true, List.of(EquipmentSlot.FEET), List.of()); }
        catch(IllegalArgumentException expected){ rejected = true; }
        require(rejected, "Empty option definitions are rejected");
        UUID token = UUID.randomUUID();
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try{
            var begin = new ItemSelectionPackets.Begin(config, 36, token);
            ItemSelectionPackets.Begin.STREAM_CODEC.encode(buffer, begin);
            require(begin.equals(ItemSelectionPackets.Begin.STREAM_CODEC.decode(buffer)), "Open requests round-trip");
            buffer.clear();
            var opened = new ItemSelectionPackets.Opened(config, token, List.of(first, second));
            ItemSelectionPackets.Opened.STREAM_CODEC.encode(buffer, opened);
            require(opened.equals(ItemSelectionPackets.Opened.STREAM_CODEC.decode(buffer)), "Authoritative choices round-trip");
            buffer.clear();
            var choice = new ItemSelectionPackets.Save(token, List.of());
            ItemSelectionPackets.Save.STREAM_CODEC.encode(buffer, choice);
            require(choice.equals(ItemSelectionPackets.Save.STREAM_CODEC.decode(buffer)), "Empty selections round-trip");
            for(int count : new int[]{-1, ItemSelectionConfig.MAX_OPTIONS + 1}){
                buffer.clear(); buffer.writeUUID(token); buffer.writeVarInt(count);
                rejected = false;
                try{ ItemSelectionPackets.Save.STREAM_CODEC.decode(buffer); }catch(DecoderException expected){ rejected = true; }
                require(rejected, "Invalid collection lengths are rejected before allocation");
            }
        }finally{ buffer.release(); }
        System.out.println("Item selection checks passed: defaults, item ownership, NBT persistence, data preservation, empty selections and bounded packet codecs");
    }
    private static ResourceLocation id(String path){ return ResourceLocation.fromNamespaceAndPath("gadgetsngizmos_test", path); }
    private static void require(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
