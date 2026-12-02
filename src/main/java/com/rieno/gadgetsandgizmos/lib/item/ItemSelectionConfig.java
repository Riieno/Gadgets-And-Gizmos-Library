package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

// Persist item-owned choices and validate edits against the exact held or equipped stack opened by the server
public final class ItemSelectionConfig{
    public static final int MAX_OPTIONS = 64;
    private static final Map<ResourceLocation, Definition> DEFINITIONS = new ConcurrentHashMap<>();
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    private ItemSelectionConfig(){}

    public static void register(ResourceLocation id, Predicate<ItemStack> item, List<EquipmentSlot> slots, List<Option> options){
        Definition definition = new Definition(id, item, slots, options);
        if(DEFINITIONS.putIfAbsent(id, definition) != null) throw new IllegalStateException("Item selection already registered: " + id);
    }

    public static @Nullable Definition definition(ResourceLocation id){ return DEFINITIONS.get(id); }

    // Missing data enables every option; storing exclusions also enables newly added choices by default
    public static Set<ResourceLocation> selected(ItemStack stack, ResourceLocation id){
        Definition definition = Objects.requireNonNull(definition(id), "Unknown item selection");
        ListTag ignored = ItemBindingData.read(stack, id.toString()).getList("Excluded", Tag.TAG_STRING);
        var excluded = new LinkedHashSet<String>();
        ignored.forEach(tag -> excluded.add(tag.getAsString()));
        var selected = new LinkedHashSet<ResourceLocation>();
        for(Option option : definition.options) if(!excluded.contains(option.id.toString())) selected.add(option.id);
        return Set.copyOf(selected);
    }

    // Preserve all unrelated item data, including other fields belonging to this configuration
    public static void write(ItemStack stack, ResourceLocation id, Collection<ResourceLocation> selected){
        Definition definition = Objects.requireNonNull(definition(id), "Unknown item selection");
        Set<ResourceLocation> ids = definition.ids();
        if(selected.size() > MAX_OPTIONS || !ids.containsAll(selected)) throw new IllegalArgumentException("Unknown item selection option");
        CompoundTag data = ItemBindingData.read(stack, id.toString());
        ListTag excluded = new ListTag();
        for(Option option : definition.options) if(!selected.contains(option.id)) excluded.add(StringTag.valueOf(option.id.toString()));
        data.put("Excluded", excluded);
        ItemBindingData.write(stack, id.toString(), data);
    }

    // Resolve eligible equipment in the caller's preferred order, using ordinary inventory indices
    public static int findSlot(Player player, ResourceLocation id){
        Definition definition = definition(id);
        if(definition == null) return -1;
        for(EquipmentSlot slot : definition.slots){
            int index = inventorySlot(player, slot);
            if(index >= 0 && definition.item.test(player.getInventory().getItem(index))) return index;
        }
        return -1;
    }

    public static @Nullable Edit begin(ServerPlayer player, ResourceLocation id, int slot, UUID token){
        Definition definition = definition(id);
        if(!eligible(player, definition, slot)) return null;
        ItemStack stack = player.getInventory().getItem(slot);
        SESSIONS.put(player, new Session(id, slot, token, stack, player.tickCount));
        return new Edit(id, token, List.copyOf(selected(stack, id)));
    }

    public static boolean apply(ServerPlayer player, UUID token, Collection<ResourceLocation> selected){
        Session session = SESSIONS.get(player);
        if(session == null || !session.token.equals(token)) return false;
        Definition definition = definition(session.id);
        long age = (long) player.tickCount - session.started;
        if(age < 0 || age > 12000 || !eligible(player, definition, session.slot)
                || player.getInventory().getItem(session.slot) != session.stack || selected.size() > MAX_OPTIONS
                || !definition.ids().containsAll(selected)) return false;
        SESSIONS.remove(player);
        write(session.stack, session.id, selected);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    private static boolean eligible(Player player, @Nullable Definition definition, int slot){
        return definition != null && slot >= 0 && slot < player.getInventory().getContainerSize()
                && definition.slots.stream().anyMatch(equipment -> inventorySlot(player, equipment) == slot)
                && definition.item.test(player.getInventory().getItem(slot));
    }

    private static int inventorySlot(Player player, EquipmentSlot slot){
        if(slot == EquipmentSlot.MAINHAND) return player.getInventory().selected;
        if(slot == EquipmentSlot.OFFHAND) return 40;
        return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR ? 36 + slot.getIndex() : -1;
    }

    public record Option(ResourceLocation id, Component label){
        public Option{ Objects.requireNonNull(id); label = Objects.requireNonNull(label).copy(); }
    }
    public record Definition(ResourceLocation id, Predicate<ItemStack> item, List<EquipmentSlot> slots, List<Option> options){
        public Definition{
            Objects.requireNonNull(id); Objects.requireNonNull(item);
            slots = List.copyOf(slots); options = List.copyOf(options);
            if(slots.isEmpty() || options.isEmpty() || options.size() > MAX_OPTIONS
                    || options.stream().map(Option::id).distinct().count() != options.size())
                throw new IllegalArgumentException("Item selections need distinct options and eligible equipment slots");
        }
        public Set<ResourceLocation> ids(){ return options.stream().map(Option::id).collect(java.util.stream.Collectors.toUnmodifiableSet()); }
    }
    public record Edit(ResourceLocation id, UUID token, List<ResourceLocation> selected){
        public Edit{ selected = List.copyOf(selected); }
    }
    private record Session(ResourceLocation id, int slot, UUID token, ItemStack stack, int started){}
}
