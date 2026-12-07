package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.ui.GuiCanvasTransform;
import com.rieno.gadgetsandgizmos.lib.client.ui.GuiFonts;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

// Protect font-local filtering and dragging at different GUI scales without needing a game window
public final class GuiReadabilityChecks{
    private static int checks;
    private GuiReadabilityChecks(){}

    public static void main(String[] args) throws Exception{
        var family = ResourceLocation.parse("readability:regular");
        var unrelated = ResourceLocation.parse("minecraft:default");
        var atlas = texture(); var vanilla = texture(); var reloaded = texture();
        GuiFonts.trackTexture(family, atlas);
        GuiFonts.trackTexture(unrelated, vanilla);
        check(!GuiFonts.linearFiltering(atlas), "Existing atlases stay sharp until their family opts in");
        GuiFonts.linearFiltering(family, true);
        check(GuiFonts.linearFiltering(atlas), "Font filtering can be enabled after glyphs were baked");
        check(!GuiFonts.linearFiltering(vanilla), "Custom smoothing preserves vanilla bitmap fonts");
        GuiFonts.trackTexture(family, reloaded);
        check(GuiFonts.linearFiltering(reloaded), "Font reloads retain the family's filtering policy");
        GuiFonts.linearFiltering(family, false);
        check(!GuiFonts.linearFiltering(atlas) && !GuiFonts.linearFiltering(reloaded), "Disabling a family updates every atlas");
        for(int[] viewport : new int[][]{{320, 240}, {640, 360}, {1280, 720}, {1920, 1080}, {200, 140}}){
            var fitted = GuiCanvasTransform.fit(340, 220, viewport[0], viewport[1], 8);
            for(int[] position : new int[][]{{-1000, -1000}, {1000, 1000}, {32, 48}}){
                var moved = fitted.positioned(position[0], position[1], 340, 220, viewport[0], viewport[1], 8);
                check(moved.x() >= 0 && moved.y() >= 0 && moved.x() + Math.ceil(340 * moved.scale()) <= viewport[0]
                        && moved.y() + Math.ceil(220 * moved.scale()) <= viewport[1], "Dragged modal fits its viewport");
                check(moved.scale() == fitted.scale(), "Dragging retains the fitted GUI scale");
                check(Math.abs(moved.localX(moved.screenX(173.25)) - 173.25) < 0.001
                        && Math.abs(moved.localY(moved.screenY(43.5)) - 43.5) < 0.001, "Dragged controls and pointer coordinates agree");
            }
        }
        check(calls("net/minecraft/client/gui/font/FontSet", "stitch", "net/minecraft/client/renderer/texture/TextureManager", "register",
                "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/renderer/texture/AbstractTexture;)V") == 1,
                "The font atlas tracking hook matches exactly one native atlas registration");
        check(calls("net/minecraft/client/gui/components/EditBox", "renderWidget", "net/minecraft/client/gui/GuiGraphics", "blitSprite",
                "(Lnet/minecraft/resources/ResourceLocation;IIII)V") == 1,
                "Painted text fields suppress exactly the native background and retain the rest of text rendering");
        System.out.println("GUI readability and dragging checks passed: " + checks);
    }

    private static AbstractTexture texture(){ return new AbstractTexture(){ @Override public void load(ResourceManager resources){} }; }

    private static int calls(String type, String method, String owner, String name, String descriptor) throws Exception{
        var node = new ClassNode();
        try(var stream = GuiReadabilityChecks.class.getClassLoader().getResourceAsStream(type + ".class")){
            if(stream == null) throw new AssertionError(type);
            new ClassReader(stream).accept(node, 0);
        }
        int count = 0;
        for(var entry : node.methods) if(entry.name.equals(method)) for(var instruction : entry.instructions){
            if(instruction instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)) count++;
        }
        return count;
    }

    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
