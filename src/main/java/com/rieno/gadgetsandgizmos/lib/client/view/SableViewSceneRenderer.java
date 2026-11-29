package com.rieno.gadgetsandgizmos.lib.client.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.rieno.gadgetsandgizmos.lib.client.render.SectionUpdateQueue;
import com.rieno.gadgetsandgizmos.lib.client.render.VeilSceneRenderTargets;
import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector;
import com.rieno.gadgetsandgizmos.lib.view.ViewPose;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.SubLevelRenderData;
import dev.ryanhcode.sable.sublevel.render.SubLevelRenderer;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

// Keep native moving terrain and Veil resources outside the vanilla capture renderer
public final class SableViewSceneRenderer implements ViewSceneRenderer.Integration{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static final Map<Object, Scene> SCENES = new IdentityHashMap<>();
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static boolean isCapturing(){ return ViewSceneRenderer.isCapturing(); }
    private static Scene active(){ return SCENES.computeIfAbsent(ViewSceneRenderer.captureKey(), key -> new Scene()); }
    // Keep sub-level compilation, uploads and layer batches inside the active scene
    public static @Nullable SubLevelRenderDispatcher captureSubLevelDispatcher(){
        if(!isCapturing()) return null;
        if(active().dispatcher == null) active().dispatcher = SubLevelRenderer.DEFAULT.create();
        return active().dispatcher;
    }
    // Resolve a ship's secondary meshes without replacing its main-view render data
    public static SubLevelRenderData subLevelData(ClientSubLevel subLevel, SubLevelRenderData original){
        if(!isCapturing()) return original;
        ShipCapture ship = active().ships.get(subLevel);
        if(ship == null || ship.original != original || ship.invalid){
            if(ship != null) ship.data.close();
            ship = new ShipCapture(original, SubLevelRenderDispatcher.get().createRenderData(subLevel));
            active().ships.put(subLevel, ship);
        }
        return ship.data;
    }
    // Defer replacement of ship meshes until their owning feed next renders
    public static void invalidateSubLevel(ClientSubLevel subLevel){
        if(SCENES.isEmpty()) return;
        for(Scene capture : SCENES.values()){
            ShipCapture ship = capture.ships.get(subLevel);
            if(ship != null) ship.invalid = true;
        }
    }
    // Forward dirty sections while retaining separate ship visibility and buffers
    public static void updateSubLevelSection(SubLevelRenderData src, int x, int y, int z, boolean immediate){
        if(SCENES.isEmpty()) return;
        for(Scene capture : SCENES.values()){
            ShipCapture ship = capture.ships.get(src.getSubLevel());
            if(ship != null && ship.original == src) ship.sections.add(x, y, z, immediate);
        }
    }
    @Override
    public boolean isRendering(){ return VeilLevelPerspectiveRenderer.isRenderingPerspective(); }
    @Override
    public boolean isPlotPosition(ClientLevel level, BlockPos pos){
        return SubLevelBlockEntityCollector.isSubLevelPlotPosition(level, pos);
    }
    @Override
    public void prepare(Object key){
        Scene scene = SCENES.computeIfAbsent(key, val -> new Scene());
        scene.ships.values().forEach(ship -> ship.sections.drain(ship.data::setDirty));
        var bodies = SubLevelContainer.getContainer(Minecraft.getInstance().level).getAllSubLevels();
        scene.ships.entrySet().removeIf(entry -> {
            if(bodies.contains(entry.getKey())) return false;
            entry.getValue().data.close();
            return true;
        });
    }
    @Override
    public void render(Object key, RenderTarget target, float distance, ViewPose lens,
                       DeltaTracker tracker, Matrix4f projection){
        Scene scene = SCENES.computeIfAbsent(key, val -> new Scene());
        if(scene.framebuffer == null) scene.framebuffer = VeilSceneRenderTargets.wrap(target);
        Quaternionf rotation = new Quaternionf(lens.orientation());
        Quaternionf inverse = new Quaternionf(rotation).conjugate();
        Matrix4f view = new Matrix4f().rotation(inverse).rotate(inverse);
        VeilLevelPerspectiveRenderer.render(scene.framebuffer, Minecraft.getInstance().player, view, projection,
                new Vector3d(lens.position().x, lens.position().y, lens.position().z), rotation,
                distance / 16.0F, tracker, false);
    }
    @Override
    public void resize(Object key){
        Scene scene = SCENES.get(key);
        if(scene == null || scene.framebuffer == null) return;
        scene.framebuffer.free();
        scene.framebuffer = null;
    }
    @Override
    public void release(Object key){
        resize(key);
        Scene scene = SCENES.remove(key);
        if(scene == null) return;
        scene.ships.values().forEach(ship -> ship.data.close());
        if(scene.dispatcher != null) scene.dispatcher.free();
    }
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static final class Scene{
        private AdvancedFbo framebuffer;
        private SubLevelRenderDispatcher dispatcher;
        private final Map<ClientSubLevel, ShipCapture> ships = new LinkedHashMap<>();
    }
    // Keep a feed's ship mesh cache tied to the corresponding main-view allocation
    private static final class ShipCapture{
        private final SubLevelRenderData original;
        private final SubLevelRenderData data;
        private final SectionUpdateQueue sections = new SectionUpdateQueue();
        private boolean invalid;
        // Retain the main allocation identity so resizing can retire secondary meshes
        private ShipCapture(SubLevelRenderData original, SubLevelRenderData data){
            this.original = original;
            this.data = data;
        }
    }

}
