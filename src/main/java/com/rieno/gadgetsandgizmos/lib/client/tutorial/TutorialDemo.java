package com.rieno.gadgetsandgizmos.lib.client.tutorial;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// Place demo content in any sandboxed screen: slot items, the carried stack, data slots and text fields work on every GUI;
// other keys go to the screen's TutorialHost and registered TutorialDemoProviders.
public final class TutorialDemo{

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static final List<String> GENERIC_KEYS = List.of("items", "carried", "data", "text");
    private static final Set<String> RESERVED = Set.of("items", "carried", "data", "text", "clear");
    private TutorialDemo(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Apply demo content to the shown screen; returns how many entries could not be placed
    public static int apply(Screen screen, JsonObject demo){
        if(demo == null || demo.isEmpty()) return 0;
        int failed = 0;
        var menu = TutorialMenus.menu(screen);
        String clear = demo.has("clear") ? demo.get("clear").getAsString() : "";
        if(menu != null && !clear.isEmpty()){
            for(var slot : menu.slots){
                if(clear.equals("all") || !TutorialMenus.playerSlot(slot)) failed += set(slot, ItemStack.EMPTY) ? 0 : 1;
            }
        }
        if(demo.has("items")){
            for(var entry : demo.getAsJsonArray("items")){
                try{ failed += placeItems(menu, entry.getAsJsonObject()); }
                catch(RuntimeException err){ LogUtils.getLogger().warn("Invalid tutorial demo item {}", entry, err); failed++; }
            }
        }
        if(demo.has("carried")){
            if(menu == null) failed++;
            else try{ menu.setCarried(stack(demo.getAsJsonObject("carried"))); }
            catch(RuntimeException err){ failed++; }
        }
        if(demo.has("data")){
            for(var entry : demo.getAsJsonObject("data").entrySet()){
                try{ menu.setData(Integer.parseInt(entry.getKey()), entry.getValue().getAsInt()); }
                catch(RuntimeException err){ failed++; }
            }
        }
        if(demo.has("text")){
            var widgets = TutorialTargets.widgets(screen);
            for(var entry : demo.getAsJsonObject("text").entrySet()){
                var widget = widgets.get(entry.getKey());
                if(widget instanceof EditBox field) field.setValue(entry.getValue().getAsString());
                else if(widget instanceof MultiLineEditBox field) field.setValue(entry.getValue().getAsString());
                else failed++;
            }
        }
        for(var entry : demo.entrySet()){
            if(RESERVED.contains(entry.getKey()) || !entry.getValue().isJsonArray()) continue;
            if(!applyKey(screen, entry.getKey(), entry.getValue().getAsJsonArray())) failed++;
        }
        return failed;
    }

    // Demo keys offered for this screen: generic content first, then host and provider keys
    public static List<String> keys(Screen screen){
        var res = new ArrayList<String>();
        if(TutorialMenus.menu(screen) != null) res.addAll(List.of("items", "carried", "data"));
        res.add("text");
        if(screen instanceof TutorialHost host) host.tutorialDemoKeys().forEach(key -> { if(!res.contains(key)) res.add(key); });
        for(var provider : TutorialDemoProviders.providers(screen)) provider.keys(screen).forEach(key -> { if(!res.contains(key)) res.add(key); });
        return List.copyOf(res);
    }
    public static List<TutorialChoice> choices(Screen screen, String key){
        var res = new ArrayList<TutorialChoice>();
        if(screen instanceof TutorialHost host) res.addAll(host.tutorialChoices("demo", key));
        for(var provider : TutorialDemoProviders.providers(screen)) res.addAll(provider.choices(screen, key));
        return res;
    }

    // Record the shown menu's slots as demo items; player slots are included on request
    public static JsonObject capture(Screen screen, boolean includePlayer){
        var menu = TutorialMenus.menu(screen);
        if(menu == null) return null;
        var demo = new JsonObject();
        demo.addProperty("clear", includePlayer ? "all" : "container");
        var items = new JsonArray();
        var registries = registries();
        for(int idx = 0; idx < menu.slots.size(); idx++){
            var slot = menu.slots.get(idx);
            if(slot.getItem().isEmpty() || !includePlayer && TutorialMenus.playerSlot(slot)) continue;
            var entry = write(slot.getItem(), registries);
            entry.addProperty("slot", idx);
            items.add(entry);
        }
        demo.add("items", items);
        if(!menu.getCarried().isEmpty()) demo.add("carried", write(menu.getCarried(), registries));
        return demo;
    }

    // Read {"item", "count", "components"} or a full {"stack": "<snbt>"} item description
    public static ItemStack stack(JsonObject entry){
        var registries = registries();
        if(entry.has("stack")){
            try{ return ItemStack.parseOptional(registries, TagParser.parseTag(entry.get("stack").getAsString())); }
            catch(com.mojang.brigadier.exceptions.CommandSyntaxException err){ throw new IllegalArgumentException("Invalid demo stack", err); }
        }
        var id = ResourceLocation.parse(entry.get("item").getAsString());
        if(!BuiltInRegistries.ITEM.containsKey(id)) throw new IllegalArgumentException("Unknown demo item: " + id);
        int count = entry.has("count") ? entry.get("count").getAsInt() : 1;
        if(!entry.has("components")) return new ItemStack(BuiltInRegistries.ITEM.get(id), count);
        var tag = new CompoundTag();
        tag.putString("id", id.toString()); tag.putInt("count", count);
        try{ tag.put("components", TagParser.parseTag(entry.get("components").getAsString())); }
        catch(com.mojang.brigadier.exceptions.CommandSyntaxException err){ throw new IllegalArgumentException("Invalid demo components", err); }
        return ItemStack.parseOptional(registries, tag);
    }
    // Match a stack against an item id or #tag, with an optional *count minimum; blank matches any item
    public static boolean matches(ItemStack stack, String spec){
        String text = spec == null ? "" : spec.strip();
        int count = 1;
        int star = text.lastIndexOf('*');
        if(star >= 0){
            try{ count = Math.max(1, Integer.parseInt(text.substring(star + 1).strip())); }
            catch(NumberFormatException err){ return false; }
            text = text.substring(0, star).strip();
        }
        if(stack.isEmpty() || stack.getCount() < count) return false;
        if(text.isEmpty()) return true;
        if(text.startsWith("#")){
            var tag = ResourceLocation.tryParse(text.substring(1));
            return tag != null && stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag));
        }
        var id = ResourceLocation.tryParse(text);
        return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
    }
    // Item in a slot target such as slot/3, or empty when the target is not a visible slot
    public static ItemStack slotItem(Screen screen, String target){
        var menu = TutorialMenus.menu(screen);
        if(menu == null) return ItemStack.EMPTY;
        try{
            int idx = Integer.parseInt(target.startsWith("slot/") ? target.substring(5) : target);
            return idx >= 0 && idx < menu.slots.size() ? menu.slots.get(idx).getItem() : ItemStack.EMPTY;
        }catch(NumberFormatException err){ return ItemStack.EMPTY; }
    }

    // Every registered item as a dropdown choice with its icon
    public static List<TutorialChoice> itemChoices(){
        var res = new ArrayList<TutorialChoice>();
        for(var item : BuiltInRegistries.ITEM){
            var stack = new ItemStack(item);
            if(stack.isEmpty()) continue;
            res.add(new TutorialChoice(BuiltInRegistries.ITEM.getKey(item).toString(), stack.getHoverName().getString(), stack));
        }
        return res;
    }
    public static List<TutorialChoice> slotChoices(Screen screen){
        var res = new ArrayList<TutorialChoice>();
        var menu = TutorialMenus.menu(screen);
        if(menu == null) return res;
        for(int idx = 0; idx < menu.slots.size(); idx++){
            var slot = menu.slots.get(idx);
            res.add(new TutorialChoice(String.valueOf(idx), "Slot " + idx + (TutorialMenus.playerSlot(slot) ? " (player)" : "")
                    + (slot.getItem().isEmpty() ? "" : " - " + slot.getItem().getHoverName().getString()), slot.getItem().copy()));
        }
        return res;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // "slot" places one stack; "slots" accepts a range such as 0-8 or a comma list
    private static int placeItems(AbstractContainerMenu menu, JsonObject entry){
        if(menu == null) return 1;
        var stack = stack(entry);
        int failed = 0;
        for(int idx : slots(entry)){
            if(idx < 0 || idx >= menu.slots.size()){ failed++; continue; }
            if(!set(menu.slots.get(idx), stack.copy())) failed++;
        }
        return failed;
    }
    private static List<Integer> slots(JsonObject entry){
        var res = new ArrayList<Integer>();
        if(entry.has("slot")) res.add(entry.get("slot").getAsInt());
        if(entry.has("slots")){
            for(String part : entry.get("slots").getAsString().split(",")){
                String[] range = part.strip().split("-");
                int from = Integer.parseInt(range[0].strip()), to = range.length > 1 ? Integer.parseInt(range[1].strip()) : from;
                for(int idx = Math.min(from, to); idx <= Math.max(from, to); idx++) res.add(idx);
            }
        }
        return res;
    }
    private static boolean set(net.minecraft.world.inventory.Slot slot, ItemStack stack){
        try{ slot.set(stack); return true; }
        catch(RuntimeException err){ return false; }
    }
    private static boolean applyKey(Screen screen, String key, JsonArray entries){
        boolean handled = screen instanceof TutorialHost host && host.applyTutorialDemo(key, entries);
        for(var provider : TutorialDemoProviders.providers(screen)) handled |= provider.apply(screen, key, entries);
        return handled;
    }
    private static JsonObject write(ItemStack stack, net.minecraft.core.HolderLookup.Provider registries){
        var entry = new JsonObject();
        if(stack.getComponentsPatch().isEmpty()){
            entry.addProperty("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            entry.addProperty("count", stack.getCount());
        }else entry.addProperty("stack", stack.save(registries).toString());
        return entry;
    }
    private static net.minecraft.core.HolderLookup.Provider registries(){
        var level = Minecraft.getInstance().level;
        if(level == null) throw new IllegalStateException("Demo items need a loaded world");
        return level.registryAccess();
    }
}
