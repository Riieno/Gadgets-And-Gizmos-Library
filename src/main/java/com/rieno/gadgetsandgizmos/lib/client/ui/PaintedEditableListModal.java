package com.rieno.gadgetsandgizmos.lib.client.ui;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.client.render.GuiPoseScissor;
import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import com.rieno.gadgetsandgizmos.lib.client.ui.PaintedListModal.Region;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;

// A scrollable painted list whose rows show an item icon and label with rename and remove buttons
public final class PaintedEditableListModal<T>{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final int THUMB_HEIGHT = 9;
    private static final int MAXIMUM_NAME_LENGTH = 48;

    private final Appearance appearance;
    private final Entries<T> source;
    private final ListScrollState scroll = new ListScrollState();
    private List<T> entries = List.of();
    private InlineTextEditor renameEditor;
    private T renaming;
    private boolean dragging;
    private double dragOffset;

    public PaintedEditableListModal(Appearance appearance, Entries<T> source){
        this.appearance = Objects.requireNonNull(appearance);
        this.source = Objects.requireNonNull(source);
        configureScroll();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Replace the rows; an entry being renamed that is no longer listed stops editing
    public void setEntries(List<T> entries){
        List<T> next = entries == null ? List.of() : entries;
        if(!this.entries.equals(next)) this.entries = List.copyOf(next);
        if(renaming != null && !this.entries.contains(renaming)) stopRenaming();
        configureScroll();
    }

    // Return to the top and drop any unfinished rename
    public void reset(){
        dragging = false;
        stopRenaming();
        scroll.scrollToFraction(0);
    }

    public boolean isRenaming(){
        return renameEditor != null && renameEditor.isOpen();
    }

    public Region screenBounds(int width, int height){
        var transform = transform(width, height);
        return new Region(transform.x(), transform.y(), (int)Math.ceil(appearance.panel().width() * transform.scale()),
                (int)Math.ceil(appearance.panel().height() * transform.scale()));
    }

    public void render(GuiGraphics graphics, Font font, int width, int height, int mouseX, int mouseY, float partialTick,
                       Labels labels){
        var transform = transform(width, height);
        double localX = transform.localX(mouseX);
        double localY = transform.localY(mouseY);
        Layout layout = appearance.layout();
        RowLayout rowLayout = appearance.rowLayout();
        PaintedListModal.Colors colors = appearance.colors();
        graphics.fill(0, 0, width, height, colors.backdrop());
        graphics.pose().pushPose();
        graphics.pose().translate(transform.x(), transform.y(), 0);
        graphics.pose().scale(transform.scale(), transform.scale(), 1);
        try{
            appearance.panel().draw(graphics, 0, 0);
            drawText(graphics, font, labels.title(), layout.title(), 1, colors.primary(), false);
            drawText(graphics, font, labels.header(), layout.header(), 0.8F, colors.muted(), false);
            drawText(graphics, font, labels.footer(), layout.footer(), 0.7F, colors.footer(), false);
            if(layout.close().contains(localX, localY)) highlight(graphics, layout.close());
            drawText(graphics, font, Component.literal("×"), layout.close(), 1, colors.primary(), true);
            Region list = layout.entries();
            try(var clip = GuiPoseScissor.push(graphics, list.x(), list.y(), list.right(), list.bottom())){
                for(int idx = scroll.firstVisibleIndex(); idx < entries.size(); idx++){
                    Region row = row(idx);
                    if(row.y() >= list.bottom()) break;
                    T entry = entries.get(idx);
                    appearance.row().draw(graphics, row.x(), row.y());
                    Region icon = rowLayout.icon().offset(row);
                    LayeredItemRenderer.renderVisible(graphics, source.icon(entry), icon.x(), icon.y(), Math.min(icon.width(), icon.height()));
                    Region rename = rowLayout.rename().offset(row);
                    (rename.contains(localX, localY) ? appearance.renameHover() : appearance.rename())
                            .draw(graphics, rename.x(), rename.y(), rename.width(), rename.height());
                    Region remove = rowLayout.remove().offset(row);
                    appearance.remove().draw(graphics, remove.x(), remove.y(), remove.width(), remove.height());
                    if(remove.contains(localX, localY)) highlight(graphics, remove);
                    if(!Objects.equals(entry, renaming)){
                        drawText(graphics, font, source.label(entry), rowLayout.label().offset(row), 1, colors.primary(), false);
                    }
                }
                if(entries.isEmpty()) drawText(graphics, font, labels.empty(), list, 0.9F, colors.muted(), true);
            }
            if(scroll.maximumOffset() > 0){
                Region track = layout.scrollbar();
                graphics.fill(track.x() + 1, track.y(), track.right() - 1, track.bottom(), colors.track());
                int top = thumbTop();
                graphics.fill(track.x(), top, track.right(), top + THUMB_HEIGHT, colors.thumb());
            }
        }finally{
            graphics.pose().popPose();
        }
        if(isRenaming()){
            placeEditor(font, transform);
            renameEditor.render(graphics, mouseX, mouseY, partialTick);
        }
        int hovered = entryAt(localX, localY);
        if(hovered >= 0 && !isRenaming()){
            Region row = row(hovered);
            if(rowLayout.rename().offset(row).contains(localX, localY)) graphics.renderTooltip(font, labels.rename(), mouseX, mouseY);
            else if(rowLayout.remove().offset(row).contains(localX, localY)) graphics.renderTooltip(font, labels.remove(), mouseX, mouseY);
        }else if(layout.close().contains(localX, localY)){
            graphics.renderTooltip(font, labels.close(), mouseX, mouseY);
        }
    }

    public boolean mouseClicked(Font font, int width, int height, double mouseX, double mouseY, int button, Runnable closed){
        if(isRenaming() && renameEditor.mouseClicked(mouseX, mouseY, button)) return true;
        if(button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
        var transform = transform(width, height);
        double x = transform.localX(mouseX);
        double y = transform.localY(mouseY);
        if(appearance.layout().close().contains(x, y) || x < 0 || y < 0
                || x >= appearance.panel().width() || y >= appearance.panel().height()){
            dragging = false;
            stopRenaming();
            closed.run();
            return true;
        }
        Region track = appearance.layout().scrollbar();
        if(scroll.maximumOffset() > 0 && track.contains(x, y)){
            int thumb = thumbTop();
            dragOffset = y >= thumb && y < thumb + THUMB_HEIGHT ? y - thumb : THUMB_HEIGHT / 2.0D;
            dragging = true;
            dragTo(y);
            return true;
        }
        int index = entryAt(x, y);
        if(index < 0) return true;
        T entry = entries.get(index);
        Region row = row(index);
        if(appearance.rowLayout().rename().offset(row).contains(x, y)) startRenaming(font, transform, entry);
        else if(appearance.rowLayout().remove().offset(row).contains(x, y)) source.remove(entry);
        return true;
    }

    public boolean mouseDragged(int width, int height, double mouseX, double mouseY, int button){
        if(isRenaming()) return renameEditor.mouseDragged(mouseX, mouseY, button);
        if(dragging && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) dragTo(transform(width, height).localY(mouseY));
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button){
        dragging = false;
        if(isRenaming()) renameEditor.mouseReleased(mouseX, mouseY, button);
        return true;
    }

    public boolean mouseScrolled(int width, int height, double mouseX, double mouseY, double amount){
        if(isRenaming()) return true;
        var transform = transform(width, height);
        double x = transform.localX(mouseX);
        double y = transform.localY(mouseY);
        if(appearance.layout().entries().contains(x, y) || appearance.layout().scrollbar().contains(x, y)){
            scroll.scrollBy((int)Math.round(-amount * rowStride()));
        }
        return true;
    }

    // Keys edit an open rename first; Escape otherwise closes the list
    public boolean keyPressed(int keyCode, int scanCode, int modifiers, Runnable closed){
        if(isRenaming()) return renameEditor.keyPressed(keyCode, scanCode, modifiers);
        if(keyCode == GLFW.GLFW_KEY_ESCAPE) closed.run();
        else if(keyCode == GLFW.GLFW_KEY_HOME) scroll.scrollToFraction(0);
        else if(keyCode == GLFW.GLFW_KEY_END) scroll.scrollToFraction(1);
        else if(keyCode == GLFW.GLFW_KEY_PAGE_DOWN) scroll.scrollBy(appearance.layout().entries().height());
        else if(keyCode == GLFW.GLFW_KEY_PAGE_UP) scroll.scrollBy(-appearance.layout().entries().height());
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers){
        if(isRenaming()) renameEditor.charTyped(codePoint, modifiers);
        return true;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Open the inline editor over the row label and submit only a changed, non-blank name
    private void startRenaming(Font font, GuiCanvasTransform transform, T entry){
        stopRenaming();
        String current = source.name(entry);
        renaming = entry;
        renameEditor = new InlineTextEditor(font, source.label(entry), current, MAXIMUM_NAME_LENGTH, name -> {
            T target = renaming;
            renaming = null;
            String trimmed = name == null ? "" : name.trim();
            if(target != null && !trimmed.isEmpty() && !trimmed.equals(current)) source.rename(target, trimmed);
        }, () -> renaming = null);
        placeEditor(font, transform);
    }

    private void stopRenaming(){
        if(renameEditor != null && renameEditor.isOpen()) renameEditor.cancel();
        renameEditor = null;
        renaming = null;
    }

    private void placeEditor(Font font, GuiCanvasTransform transform){
        int index = entries.indexOf(renaming);
        if(index < 0) return;
        Region label = appearance.rowLayout().label().offset(row(index));
        int top = label.y() + (label.height() - font.lineHeight) / 2;
        renameEditor.setBounds((int)Math.round(transform.screenX(label.x())), (int)Math.round(transform.screenY(top)),
                (int)Math.round(label.width() * transform.scale()), transform.scale());
    }

    private void configureScroll(){
        scroll.configure(entries.size(), rowStride(), appearance.layout().entries().height());
    }

    private int rowStride(){ return appearance.row().height() + appearance.layout().rowGap(); }

    private GuiCanvasTransform transform(int width, int height){
        return GuiCanvasTransform.fit(appearance.panel().width(), appearance.panel().height(), width, height, 8);
    }

    private Region row(int index){
        Region list = appearance.layout().entries();
        return new Region(list.x() + (list.width() - appearance.row().width()) / 2, list.y() + scroll.rowOffset(index),
                appearance.row().width(), appearance.row().height());
    }

    private int entryAt(double x, double y){
        Region list = appearance.layout().entries();
        if(!list.contains(x, y)) return -1;
        int index = (int)((y - list.y() + scroll.offset()) / rowStride());
        return index >= 0 && index < entries.size() && row(index).contains(x, y) ? index : -1;
    }

    private int thumbTop(){
        Region track = appearance.layout().scrollbar();
        return track.y() + (int)Math.round(scroll.fraction() * (track.height() - THUMB_HEIGHT));
    }

    private void dragTo(double y){
        Region track = appearance.layout().scrollbar();
        scroll.scrollToFraction((y - track.y() - dragOffset) / (track.height() - THUMB_HEIGHT));
    }

    private static void highlight(GuiGraphics graphics, Region bounds){
        graphics.fill(bounds.x() + 1, bounds.y() + 1, bounds.right() - 1, bounds.bottom() - 1, 0x22FFFFFF);
    }

    private static void drawText(GuiGraphics graphics, Font font, Component text, Region bounds, float maximumScale, int color,
                                 boolean centered){
        if(text == null) return;
        float scale = Math.min(maximumScale, Math.min(bounds.width() / (float)Math.max(1, font.width(text)),
                bounds.height() / (float)font.lineHeight));
        graphics.pose().pushPose();
        graphics.pose().translate(centered ? bounds.x() + bounds.width() / 2.0F : bounds.x(), bounds.y() + bounds.height() / 2.0F, 1);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, centered ? -font.width(text) / 2 : 0, -font.lineHeight / 2, color, true);
        graphics.pose().popPose();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONTRACTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // The owning screen supplies each row's content and applies renames and removals
    public interface Entries<T>{
        Component label(T entry);
        String name(T entry);
        ItemStack icon(T entry);
        void rename(T entry, String name);
        void remove(T entry);
    }

    public record Labels(Component title, Component header, Component empty, Component footer,
                         Component rename, Component remove, Component close){
        public Labels{
            Objects.requireNonNull(title); Objects.requireNonNull(empty); Objects.requireNonNull(rename);
            Objects.requireNonNull(remove); Objects.requireNonNull(close);
        }
    }

    public record Layout(Region title, Region header, Region entries, Region close, Region footer, Region scrollbar, int rowGap){
        public Layout{
            Objects.requireNonNull(title); Objects.requireNonNull(header); Objects.requireNonNull(entries);
            Objects.requireNonNull(close); Objects.requireNonNull(footer); Objects.requireNonNull(scrollbar);
            if(rowGap < 0 || scrollbar.height() <= THUMB_HEIGHT || scrollbar.width() < 3){
                throw new IllegalArgumentException("List gaps and scrollbar dimensions must be usable");
            }
        }
    }

    // Positions inside one entry background
    public record RowLayout(Placement icon, Placement label, Placement rename, Placement remove){
        public RowLayout{
            Objects.requireNonNull(icon); Objects.requireNonNull(label); Objects.requireNonNull(rename); Objects.requireNonNull(remove);
        }
    }

    public record Placement(int x, int y, int width, int height){
        public Placement{
            if(x < 0 || y < 0 || width <= 0 || height <= 0) throw new IllegalArgumentException("Row controls must have positive dimensions");
        }
        Region offset(Region row){ return new Region(row.x() + x, row.y() + y, width, height); }
        int right(){ return x + width; }
        int bottom(){ return y + height; }
    }

    public record Appearance(GuiTextureRegion panel, GuiTextureRegion row, GuiTextureRegion rename, GuiTextureRegion renameHover,
                             GuiTextureRegion remove, Layout layout, RowLayout rowLayout, PaintedListModal.Colors colors){
        public Appearance{
            Objects.requireNonNull(panel); Objects.requireNonNull(row); Objects.requireNonNull(rename);
            Objects.requireNonNull(renameHover); Objects.requireNonNull(remove); Objects.requireNonNull(layout);
            Objects.requireNonNull(rowLayout); Objects.requireNonNull(colors);
            for(Region region : List.of(layout.title(), layout.header(), layout.entries(), layout.close(), layout.footer(), layout.scrollbar())){
                if(region.x() < 0 || region.y() < 0 || region.right() > panel.width() || region.bottom() > panel.height()){
                    throw new IllegalArgumentException("List controls must fit inside the painted panel");
                }
            }
            if(row.width() > layout.entries().width() || row.height() > layout.entries().height()){
                throw new IllegalArgumentException("Entry backgrounds must fit inside the list");
            }
            for(Placement control : List.of(rowLayout.icon(), rowLayout.label(), rowLayout.rename(), rowLayout.remove())){
                if(control.right() > row.width() || control.bottom() > row.height()){
                    throw new IllegalArgumentException("Row controls must fit inside the entry background");
                }
            }
        }
    }
}
