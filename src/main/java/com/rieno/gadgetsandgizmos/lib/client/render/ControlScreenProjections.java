package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.control.ControlDisplay;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

// Select the controller owner's editor independently of the physical display owner
public final class ControlScreenProjections{
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private static ControlScreenProjection captured;
    private ControlScreenProjections(){}

    public static synchronized void register(ResourceLocation id, Predicate<BlockEntity> accepts,
            Function<ControlDisplay, ControlScreenProjection> factory){
        if(PROVIDERS.putIfAbsent(Objects.requireNonNull(id), new Provider(Objects.requireNonNull(accepts), Objects.requireNonNull(factory))) != null)
            throw new IllegalStateException("Controller projection already registered: " + id);
    }

    public static @Nullable ControlScreenProjection get(ControlDisplay display){
        if(display == null || display.isRemoved() || display.getLevel() == null) return null;
        var frame = display.displayFrame();
        if(!frame.contains("ControllerPos")) return null;
        var scope = frame.hasUUID("ControllerSubLevel") ? frame.getUUID("ControllerSubLevel") : null;
        var controller = WorldSpaces.loadedBlockEntity(display.getLevel(), scope, BlockPos.of(frame.getLong("ControllerPos")));
        if(controller == null) return null;
        for(var provider : PROVIDERS.values()) if(provider.accepts().test(controller)) return provider.factory().apply(display);
        return null;
    }

    public static void capture(ControlScreenProjection panel, double x, double y, int button){
        if(captured != null && captured != panel){
            captured.mouseReleased(captured.pointerX(), captured.pointerY(), captured.pointerButton());
        }
        captured = panel; panel.pointer(x, y, button);
    }
    public static boolean isCaptured(ControlScreenProjection panel){ return captured == panel; }
    public static void release(ControlScreenProjection panel){ if(captured == panel) captured = null; }
    private record Provider(Predicate<BlockEntity> accepts, Function<ControlDisplay, ControlScreenProjection> factory){}
}
