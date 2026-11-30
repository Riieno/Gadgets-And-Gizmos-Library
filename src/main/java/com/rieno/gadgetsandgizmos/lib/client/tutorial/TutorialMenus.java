package com.rieno.gadgetsandgizmos.lib.client.tutorial;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.mixin.MenuScreensInvoker;
import com.rieno.gadgetsandgizmos.lib.mixin.TutorialMenuDataAccess;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;

// Sandbox menus are instanced: every container gets an empty sandbox copy that its slots and the menu's own fields use,
// data slots are copied, and clicks run locally on that copy. The player's inventory is not shown, nothing written in the sandbox reaches real storage, and the
// player's real open menu is never touched.
public final class TutorialMenus{

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Set<AbstractContainerMenu> INSTANCED = Collections.newSetFromMap(new WeakHashMap<>());
    private static AbstractContainerMenu active;
    private TutorialMenus(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Create another instance of a container screen from the screen registry over a detached, instanced copy of its menu
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Screen copy(AbstractContainerScreen<?> screen){
        var mc = Minecraft.getInstance();
        if(mc.player == null) return null;
        AbstractContainerMenu menu = screen.getMenu();
        MenuType<?> type;
        try{ type = menu.getType(); }
        catch(UnsupportedOperationException err){ return null; }
        MenuScreens.ScreenConstructor constructor = MenuScreensInvoker.gadgetsngizmos$getConstructor((MenuType)type);
        if(constructor == null) return null;
        try{
            var detached = detach(menu);
            return (Screen)constructor.create(detached, mc.player.getInventory(), screen.getTitle());
        }catch(ReflectiveOperationException | RuntimeException err){
            LogUtils.getLogger().warn("Could not create a tutorial sandbox for {}", screen.getClass().getName(), err);
            return null;
        }
    }

    public static AbstractContainerMenu menu(Screen screen){
        return screen instanceof AbstractContainerScreen<?> container ? container.getMenu() : null;
    }
    public static boolean instanced(AbstractContainerMenu menu){ return menu != null && INSTANCED.contains(menu); }
    public static boolean playerSlot(Slot slot){
        if(slot instanceof TutorialSlot tutorial) return tutorial.playerSlot();
        var player = Minecraft.getInstance().player;
        return player != null && slot.container == player.getInventory();
    }

    // Replace a sandbox menu's containers and slots with empty sandbox storage and copy its data slots; already instanced
    // menus are kept. The menu's own container fields point at the copies, so its logic sees the items placed in the sandbox
    public static void instance(AbstractContainerMenu menu){
        if(menu == null || INSTANCED.contains(menu)) return;
        var player = Minecraft.getInstance().player;
        if(player != null && menu == player.containerMenu) throw new IllegalStateException("The player's open menu cannot be instanced");
        var access = (TutorialMenuDataAccess)menu;
        var originals = List.copyOf(menu.slots);
        menu.slots.clear();
        access.gadgetsngizmos$lastSlots().clear();
        access.gadgetsngizmos$remoteSlots().clear();
        var storage = new IdentityHashMap<Container, Container>();
        for(var original : originals){
            var slot = instancedSlot(original, storage);
            slot.index = menu.slots.size();
            menu.slots.add(slot);
            access.gadgetsngizmos$lastSlots().add(ItemStack.EMPTY);
            access.gadgetsngizmos$remoteSlots().add(ItemStack.EMPTY);
        }
        replaceFields(menu, Container.class, storage::get);
        menu.setCarried(ItemStack.EMPTY);
        decoupleData(menu);
        INSTANCED.add(menu);
    }

    // The sandbox menu that receives slot clicks while its sandbox is shown
    static void activate(AbstractContainerMenu menu){ active = instanced(menu) ? menu : null; }
    static void deactivate(){ active = null; }

    // Run a sandbox slot click locally; hotbar swaps, throws, clones and drops outside the screen are refused
    public static void click(int slotId, int button, ClickType type, Player player){
        var menu = active;
        if(menu == null || type == ClickType.SWAP || type == ClickType.THROW || type == ClickType.CLONE) return;
        if(type != ClickType.QUICK_CRAFT && (slotId < 0 || slotId >= menu.slots.size())) return;
        try{ menu.clicked(slotId, button, type, player); }
        catch(RuntimeException err){ LogUtils.getLogger().warn("Tutorial sandbox click failed", err); }
    }

    // Total items in a container screen's own slots, or in its player slots
    public static int itemCount(Screen screen, boolean playerSlots){
        var menu = menu(screen);
        if(menu == null) return -1;
        int res = 0;
        for(var slot : menu.slots) if(playerSlot(slot) == playerSlots) res += slot.getItem().getCount();
        return res;
    }

    // Name every visible slot as slot/<index> and group container and player slots
    public static Map<String, TutorialRegion> slotTargets(Screen screen){
        var res = new LinkedHashMap<String, TutorialRegion>();
        if(!(screen instanceof AbstractContainerScreen<?> container)) return res;
        res.put("screen/container", new TutorialRegion(container.getGuiLeft(), container.getGuiTop(), container.getXSize(), container.getYSize()));
        TutorialRegion own = null, player = null;
        var slots = container.getMenu().slots;
        for(int idx = 0; idx < slots.size(); idx++){
            var slot = slots.get(idx);
            if(!slot.isActive()) continue;
            var region = new TutorialRegion(container.getGuiLeft() + slot.x - 1, container.getGuiTop() + slot.y - 1, 18, 18);
            res.put("slot/" + idx, region);
            if(playerSlot(slot)) player = player == null ? region : player.union(region);
            else own = own == null ? region : own.union(region);
        }
        if(own != null) res.put("slots/container", own);
        if(player != null) res.put("slots/player", player);
        return res;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Shallow-copy a menu without running its constructor, then give the copy its own lists and instanced slots
    private static AbstractContainerMenu detach(AbstractContainerMenu live) throws ReflectiveOperationException{
        var unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        var copy = (AbstractContainerMenu)unsafeClass.getMethod("allocateInstance", Class.class).invoke(theUnsafe.get(null), live.getClass());
        for(Class<?> type = live.getClass(); type != null && type != Object.class; type = type.getSuperclass()){
            for(Field field : type.getDeclaredFields()){
                if(Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                field.set(copy, field.get(live));
            }
        }
        set(copy, "slots", NonNullList.create());
        set(copy, "lastSlots", NonNullList.create());
        set(copy, "remoteSlots", NonNullList.create());
        set(copy, "dataSlots", new ArrayList<>(((TutorialMenuDataAccess)live).gadgetsngizmos$dataSlots()));
        set(copy, "remoteDataSlots", new IntArrayList());
        set(copy, "quickcraftSlots", new HashSet<Slot>());
        set(copy, "containerListeners", new ArrayList<>());
        set(copy, "synchronizer", null);
        set(copy, "carried", ItemStack.EMPTY);
        set(copy, "remoteCarried", ItemStack.EMPTY);
        copy.slots.addAll(live.slots);
        instance(copy);
        return copy;
    }
    private static void set(AbstractContainerMenu menu, String name, Object val) throws ReflectiveOperationException{
        Field field = AbstractContainerMenu.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(menu, val);
    }

    // Slots over the same container share one empty copy of it; slots without a usable container get their own storage
    private static TutorialSlot instancedSlot(Slot original, Map<Container, Container> storage){
        int index = original.getContainerSlot();
        try{
            int size = original.container.getContainerSize();
            if(index >= 0 && index < size) return new TutorialSlot(original, storage.computeIfAbsent(original.container, container -> new SimpleContainer(size)), index);
        }catch(RuntimeException err){ LogUtils.getLogger().debug("Tutorial slot uses its own storage", err); }
        return new TutorialSlot(original);
    }

    // Point the menu's own fields of a kind at their sandbox copies; fields without a copy or of an incompatible type are kept
    private static <T> void replaceFields(AbstractContainerMenu menu, Class<T> kind, Function<T, T> copy){
        for(Class<?> type = menu.getClass(); type != null && type != AbstractContainerMenu.class; type = type.getSuperclass()){
            for(Field field : type.getDeclaredFields()){
                if(Modifier.isStatic(field.getModifiers()) || !kind.isAssignableFrom(field.getType()) && !field.getType().isAssignableFrom(kind)) continue;
                try{
                    field.setAccessible(true);
                    Object val = field.get(menu);
                    if(!kind.isInstance(val)) continue;
                    T next = copy.apply(kind.cast(val));
                    if(next != null && field.getType().isInstance(next)) field.set(menu, next);
                }catch(ReflectiveOperationException | RuntimeException err){ LogUtils.getLogger().debug("Tutorial menu field {} stays shared", field.getName(), err); }
            }
        }
    }

    // Give the menu its own copies of container data so progress values shown in the sandbox stay local
    private static void decoupleData(AbstractContainerMenu menu){
        var copies = new IdentityHashMap<ContainerData, ContainerData>();
        replaceFields(menu, ContainerData.class, data -> copies.computeIfAbsent(data, TutorialMenus::copyData));
        var slots = ((TutorialMenuDataAccess)menu).gadgetsngizmos$dataSlots();
        for(int idx = 0; idx < slots.size(); idx++) slots.set(idx, copyDataSlot(slots.get(idx), copies));
    }
    private static ContainerData copyData(ContainerData data){
        var copy = new SimpleContainerData(data.getCount());
        for(int idx = 0; idx < data.getCount(); idx++) copy.set(idx, data.get(idx));
        return copy;
    }
    // Rebuild container-backed data slots over the copied data, otherwise keep a standalone copy of the value
    private static DataSlot copyDataSlot(DataSlot slot, Map<ContainerData, ContainerData> copies){
        try{
            ContainerData data = null;
            Integer index = null;
            for(Field field : slot.getClass().getDeclaredFields()){
                if(Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                if(field.get(slot) instanceof ContainerData found) data = found;
                else if(field.getType() == int.class) index = field.getInt(slot);
            }
            if(data != null && index != null) return DataSlot.forContainer(copies.computeIfAbsent(data, TutorialMenus::copyData), index);
        }catch(ReflectiveOperationException | RuntimeException err){ LogUtils.getLogger().debug("Tutorial data slot copied by value", err); }
        var copy = DataSlot.standalone();
        copy.set(slot.get());
        return copy;
    }
}
