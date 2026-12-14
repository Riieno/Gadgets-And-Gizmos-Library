package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import com.rieno.gadgetsandgizmos.lib.inventory.StorageNetworkGroups;
import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

// Drive actual inline typing and painted hit regions without an OpenGL window.
public final class StorageNetworkEditorRegressionChecks{
    private static final DocumentationModal.Layout LAYOUT = new DocumentationModal.Layout(
            region(8, 29, 101, 171), region(120, 29, 318, 171), region(8, 18, 100, 8),
            region(120, 18, 318, 8), region(342, 207, 47, 12), region(392, 207, 47, 12), region(6, 208, 280, 10));
    private static final GuiTextureRegion TEXTURE = new GuiTextureRegion(ResourceLocation.fromNamespaceAndPath("test", "docs"), 446, 220, 0, 0, 446, 220);
    private static final DocumentationModal.TextureAppearance APPEARANCE = new DocumentationModal.TextureAppearance(
            new HelpModalAppearance(TEXTURE, 14, 14, -1, -1, 2), TEXTURE, TEXTURE, TEXTURE, LAYOUT);
    private static final List<StorageNetworkEditor.Member> MEMBERS = List.of(
            new StorageNetworkEditor.Member("cargo", "Cargo Vault", "minecraft:overworld 1 2 3"),
            new StorageNetworkEditor.Member("fuel", "Fuel Tank", "minecraft:overworld 4 5 6"),
            new StorageNetworkEditor.Member("empty", "Empty Fuel Tank", "minecraft:overworld 7 8 9"));
    private static final Font FONT = new Font(id -> null, false){
        @Override public int width(String value){ return value.length() * 6; }
        @Override public String plainSubstrByWidth(String value, int width){ return value.substring(0, Math.min(value.length(), Math.max(0, width / 6))); }
        @Override public String plainSubstrByWidth(String value, int width, boolean reverse){
            int length = Math.min(value.length(), Math.max(0, width / 6)); return reverse ? value.substring(value.length() - length) : value.substring(0, length);
        }
    };
    private StorageNetworkEditorRegressionChecks(){}

    public static void main(String[] args){
        for(int[] size : new int[][]{{320, 240}, {854, 480}, {1280, 720}, {1920, 1080}}){
            rename(size[0], size[1]); search(size[0], size[1]);
        }
        cancelSearch(); headerGeometry();
        System.out.println("All four storage editor regression scenarios passed at every supported GUI scale.");
    }
    private static HelpModalAppearance.Region region(int x, int y, int width, int height){ return new HelpModalAppearance.Region(x, y, width, height); }
    private static StorageNetworkEditor editor(StorageNetworkGroups groups, AtomicReference<CompoundTag> saved, AtomicInteger closed){
        return new StorageNetworkEditor(null, null, null, null, FONT, groups.toTag(), MEMBERS, saved::set, closed::incrementAndGet).withAppearance(APPEARANCE);
    }
    private static void click(StorageNetworkEditor editor, int width, int height, int x, int y){
        var transform = APPEARANCE.frame().transform(width, height);
        editor.mouseClicked(transform.screenX(x), transform.screenY(y), 0);
    }
    private static void type(StorageNetworkEditor editor, String value){ for(char ch : value.toCharArray()) editor.charTyped(ch, 0); }
    private static void rename(int width, int height){
        var groups = new StorageNetworkGroups(); String id = groups.create("Network 1"); var saved = new AtomicReference<CompoundTag>(); var closed = new AtomicInteger();
        var editor = editor(groups, saved, closed); editor.resize(width, height);
        click(editor, width, height, 40, 64); click(editor, width, height, 72, 213);
        type(editor, "Cargo supplies"); editor.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        click(editor, width, height, 365, 213);
        var result = new StorageNetworkGroups(); result.read(saved.get());
        require(result.get(id).name().equals("Cargo supplies") && closed.get() == 1, "Inline typing lost focus or rename failed at " + width + "x" + height);
    }
    private static void search(int width, int height){
        var groups = new StorageNetworkGroups(); String id = groups.create("Network 1"); var saved = new AtomicReference<CompoundTag>();
        var editor = editor(groups, saved, new AtomicInteger()); editor.resize(width, height);
        click(editor, width, height, 40, 64); click(editor, width, height, 180, 22);
        type(editor, "fuel -empty");
        click(editor, width, height, 160, 40); click(editor, width, height, 365, 213);
        var result = new StorageNetworkGroups(); result.read(saved.get());
        require(result.get(id).members().equals(java.util.Set.of("fuel")), "Live search, exclusions or filtered selection failed at " + width + "x" + height);
    }
    private static void cancelSearch(){
        var groups = new StorageNetworkGroups(); String id = groups.create("Network 1"); var saved = new AtomicReference<CompoundTag>(); var closed = new AtomicInteger();
        var editor = editor(groups, saved, closed); editor.resize(854, 480);
        click(editor, 854, 480, 40, 64); click(editor, 854, 480, 180, 22); type(editor, "fuel");
        editor.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        require(closed.get() == 0, "Escape closed the whole modal instead of cancelling the active edit");
        click(editor, 854, 480, 160, 40); click(editor, 854, 480, 365, 213);
        var result = new StorageNetworkGroups(); result.read(saved.get());
        require(result.get(id).members().equals(java.util.Set.of("cargo")), "Cancelling search did not restore the previous unfiltered results");
    }
    private static void headerGeometry(){
        require(LAYOUT.pagesTitle().y() + LAYOUT.pagesTitle().height() < LAYOUT.pages().y(), "Name field overlaps the group list");
        require(LAYOUT.status().y() + LAYOUT.status().height() < LAYOUT.body().y(), "Search field overlaps storage rows");
        require(LAYOUT.pages().x() + LAYOUT.pages().width() < LAYOUT.body().x(), "Sidebar overlaps the main content area");
        System.out.println("PASS: Inline rename, live search/exclusions and filtered clicks work at four GUI sizes; cancelled edits and header/list separation remain correct");
    }
    private static void require(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
