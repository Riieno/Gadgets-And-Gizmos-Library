package com.rieno.gadgetsandgizmos.lib.client.view;

import com.rieno.gadgetsandgizmos.lib.view.ViewReference;
import com.rieno.gadgetsandgizmos.lib.client.render.HologramRenderScope;

import java.util.LinkedHashSet;
import java.util.Set;
import com.rieno.gadgetsandgizmos.lib.view.ViewCaptureProfile;

// Keep a cached GUI's displayed feeds active between its own surface redraws
public final class ViewSceneRequests{
    private static ViewSceneRequests active;
    private final Set<Request> sources = new LinkedHashSet<>();

    // Replace the cached demand with only the feeds drawn by this GUI frame
    public void record(Runnable draw){
        ViewSceneRequests prev = active;
        sources.clear();
        active = this;
        try{
            draw.run();
        }finally{
            active = prev;
        }
    }

    // Call once per player frame only while the GUI's presenting surface is visible
    public void refresh(){
        if(HologramRenderScope.isActive()) return;
        sources.forEach(request -> ViewSceneRenderer.withProfile(request.profile,
                () -> ViewSceneRenderer.keepVisible(request.ref, request.width, request.height)));
    }

    // Retain a frozen surface's textures without scheduling captures
    public void retain(){ if(!HologramRenderScope.isActive()) sources.forEach(request -> ViewSceneRenderer.keepRetained(request.ref)); }

    // Capture demand without exposing the renderer's allocations to GUI owners
    static void requested(ViewReference ref, int width, int height){
        if(active != null) active.sources.add(new Request(ref, width, height, ViewSceneRenderer.profile()));
    }
    private record Request(ViewReference ref, int width, int height, ViewCaptureProfile profile){}
}
