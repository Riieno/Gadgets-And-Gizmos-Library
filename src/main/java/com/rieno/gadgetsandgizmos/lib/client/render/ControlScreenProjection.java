package com.rieno.gadgetsandgizmos.lib.client.render;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.control.ControlDisplay;
import com.rieno.gadgetsandgizmos.lib.display.DisplayFrameSchedule;
import com.rieno.gadgetsandgizmos.lib.display.DisplayRasterSize;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import java.util.concurrent.atomic.AtomicInteger;

// Own a controller editor's framebuffer while consumers retain their menus and packet handlers
public abstract class ControlScreenProjection implements AutoCloseable{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final AtomicInteger IDS = new AtomicInteger();
    protected final ControlDisplay display;
    protected int guiWidth, guiHeight;
    protected long lastFrame;
    private long lastUse;
    private String lastMode = "";
    private long lastSignature;
    private final ResourceLocation texture;
    private FramebufferGuiRenderer projection;
    private double pointerX, pointerY;
    private int pointerButton;

    protected ControlScreenProjection(ControlDisplay display, String owner){
        this.display = java.util.Objects.requireNonNull(display);
        texture = ResourceLocation.fromNamespaceAndPath(owner, "acc_display_projection/" + IDS.incrementAndGet());
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public final ControlDisplay display(){ return display; }
    public final int width(){ return guiWidth; }
    public final int height(){ return guiHeight; }
    public final void touch(){ lastUse = Util.getMillis(); }
    public final void invalidate(){ lastFrame = 0L; }
    public final boolean recent(long now){ return now - lastUse <= 250L; }
    public final boolean expired(long now){ return display.isRemoved() || now - lastUse > 30_000L; }
    public final void pointer(double x, double y, int button){ pointerX = x; pointerY = y; pointerButton = button; }
    public final double pointerX(){ return pointerX; }
    public final double pointerY(){ return pointerY; }
    public final int pointerButton(){ return pointerButton; }
    protected final DisplayRasterSize guiSize(){
        var window = Minecraft.getInstance().getWindow();
        return DisplayRasterSize.fit(Math.max(2, window.getWidth()), Math.max(2, window.getHeight()), 768, 512);
    }

    public final boolean render(String mode, int width, int height, float tick, PoseStack pose, MultiBufferSource buffers){
        if(!prepare(mode)) return false;
        touch();
        long now = Util.getMillis(), signature = signature(mode);
        if(DisplayFrameSchedule.shouldRender(projection != null && projection.isReady(), !mode.equals(lastMode),
                lastFrame == 0L || signature != lastSignature, live(mode) || ControlScreenProjections.isCaptured(this), now, lastFrame, 50L)){
            var raster = guiSize();
            if(projection == null) projection = new FramebufferGuiRenderer(texture);
            int mouseX = ControlScreenProjections.isCaptured(this) ? (int)Math.round(pointerX) : -10000;
            int mouseY = ControlScreenProjections.isCaptured(this) ? (int)Math.round(pointerY) : -10000;
            projection.requestRender(raster.width(), raster.height(), guiWidth, guiHeight,
                    graphics -> renderGui(graphics, mode, mouseX, mouseY, tick, raster.width(), raster.height()));
            lastFrame = now; lastMode = mode; lastSignature = signature;
        }
        if(projection == null || !projection.isReady()) return false;
        var vertices = buffers.getBuffer(RenderType.text(texture)); var matrix = pose.last().pose();
        vertices.addVertex(matrix, 0, 0, -.20F).setColor(-1).setUv(0, 1).setLight(0xF000F0);
        vertices.addVertex(matrix, 0, height, -.20F).setColor(-1).setUv(0, 0).setLight(0xF000F0);
        vertices.addVertex(matrix, width, height, -.20F).setColor(-1).setUv(1, 0).setLight(0xF000F0);
        vertices.addVertex(matrix, width, 0, -.20F).setColor(-1).setUv(1, 1).setLight(0xF000F0);
        return true;
    }

    public abstract boolean prepare(String mode);
    protected abstract void renderGui(GuiGraphics graphics, String mode, int mouseX, int mouseY, float tick, int width, int height);
    protected abstract boolean live(String mode);
    protected abstract long signature(String mode);
    public abstract boolean mouseClicked(String mode, double x, double y, int button);
    public abstract boolean openFocusedTextInput(String mode);
    public abstract void mouseDragged(double x, double y, int button, double dx, double dy);
    public abstract void mouseReleased(double x, double y, int button);
    public abstract boolean mouseScrolled(String mode, double x, double y, double dx, double dy);
    public abstract void tick();
    protected abstract void closeScreens();

    @Override public final void close(){
        ControlScreenProjections.release(this); closeScreens();
        if(projection != null){ projection.close(); projection = null; }
    }
}
