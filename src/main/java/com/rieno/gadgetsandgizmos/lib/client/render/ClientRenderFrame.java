package com.rieno.gadgetsandgizmos.lib.client.render;

import net.neoforged.neoforge.client.event.RenderFrameEvent;

// Share one cache generation across the player's scene and its secondary camera views.
public final class ClientRenderFrame{
    private static long frame;
    private ClientRenderFrame(){}
    public static long current(){ return frame; }
    public static void beginFrame(RenderFrameEvent.Pre event){ frame++; }
}
