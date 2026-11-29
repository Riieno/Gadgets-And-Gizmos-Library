package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import net.minecraft.resources.ResourceLocation;

// Share color-stop handles between consumers of the gradient editor
public final class GradientEditorHandles{
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "textures/gui/gradient_editor.png");
    public static final GuiTextureRegion NORMAL = new GuiTextureRegion(TEXTURE, 370, 220, 358, 206, 12, 14);
    public static final GuiTextureRegion SELECTED = new GuiTextureRegion(TEXTURE, 370, 220, 344, 206, 12, 14);
    private GradientEditorHandles(){}
}
