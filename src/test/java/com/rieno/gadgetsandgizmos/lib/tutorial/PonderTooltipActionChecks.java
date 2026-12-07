package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.ponder.PonderTooltipActions;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

// Check custom destinations and the exact native Ponder calls used by the optional mixin
public final class PonderTooltipActionChecks{
    private static int checks;
    private PonderTooltipActionChecks(){}

    public static void main(String[] args) throws Exception{
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var origin = new Screen(Component.literal("Inventory origin")){};
        var item = new ItemStack(Items.COMPASS);
        var other = new ItemStack(Items.CLOCK);
        var enabled = new AtomicBoolean(true);
        var opened = new AtomicInteger();
        var id = ResourceLocation.withDefaultNamespace("compass");
        PonderTooltipActions.register(id, new PonderTooltipActions.Action(){
            @Override public boolean available(ItemStack stack, Screen screen){ return enabled.get() && stack == item && screen == origin; }
            @Override public boolean open(ItemStack stack, Screen screen){
                check(stack == item && screen == origin, "Activation retains the hovered stack and original screen");
                opened.incrementAndGet();
                return true;
            }
        });
        check(PonderTooltipActions.registered(item), "Registered items can use Ponder without a scene");
        check(PonderTooltipActions.available(item, origin), "Ready destinations advertise the hold hint");
        check(PonderTooltipActions.open(item, origin) && opened.get() == 1, "A completed hold opens the custom destination once");
        check(!PonderTooltipActions.registered(other) && !PonderTooltipActions.available(other, origin)
                && !PonderTooltipActions.open(other, origin), "Other items remain on the native Ponder path");
        enabled.set(false);
        check(PonderTooltipActions.registered(item) && !PonderTooltipActions.available(item, origin), "Unavailable overrides hide their hint");
        check(!PonderTooltipActions.open(item, origin) && opened.get() == 1, "Reloaded or unavailable data cannot trigger an old hold");
        enabled.set(true);
        check(!PonderTooltipActions.available(item, null) && !PonderTooltipActions.open(item, null), "Closed screens cannot launch a destination");
        check(!PonderTooltipActions.registered(ItemStack.EMPTY) && !PonderTooltipActions.registered(null), "Empty hover state is ignored");
        boolean duplicate = false;
        try{ PonderTooltipActions.register(id, new PonderTooltipActions.Action(){
            @Override public boolean available(ItemStack stack, Screen screen){ return false; }
            @Override public boolean open(ItemStack stack, Screen screen){ return false; }
        }); }catch(IllegalArgumentException expected){ duplicate = true; }
        check(duplicate && PonderTooltipActions.available(item, origin), "Duplicate bindings cannot silently replace an existing destination");

        var node = new ClassNode();
        try(var stream = PonderTooltipActionChecks.class.getClassLoader().getResourceAsStream("net/createmod/ponder/foundation/PonderTooltipHandler.class")){
            check(stream != null, "The supported Ponder handler is available");
            new ClassReader(stream).accept(node, 0);
        }
        check(callCount(node, "updateHovered", "net/createmod/ponder/api/registration/SceneRegistryAccess", "doScenesExistForId",
                "(Lnet/minecraft/resources/ResourceLocation;)Z") == 1, "The eligibility redirect targets exactly one native scene check");
        check(callCount(node, "deferredTick", "net/createmod/ponder/foundation/ui/PonderUI", "of",
                "(Lnet/minecraft/world/item/ItemStack;)Lnet/createmod/ponder/foundation/ui/PonderUI;") == 1,
                "The destination hook targets exactly one completed-hold launch");
        for(String field : List.of("holdKeyProgress", "hoveredStack", "trackingStack")){
            check(node.fields.stream().anyMatch(val -> val.name.equals(field) && (val.access & Opcodes.ACC_STATIC) != 0),
                    "Native hold state remains available: " + field);
        }
        System.out.println("Ponder tooltip action checks passed: " + checks);
    }

    private static int callCount(ClassNode owner, String method, String target, String name, String descriptor){
        int count = 0;
        for(var entry : owner.methods) if(entry.name.equals(method)) for(var instruction : entry.instructions){
            if(instruction instanceof MethodInsnNode call && call.owner.equals(target) && call.name.equals(name) && call.desc.equals(descriptor)) count++;
        }
        return count;
    }

    private static void check(boolean condition, String message){ if(!condition) throw new AssertionError(message); checks++; }
}
