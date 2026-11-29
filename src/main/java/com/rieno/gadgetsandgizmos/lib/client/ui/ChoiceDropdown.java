package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

// Searchable popup list for picking one value; typing filters, wheel and arrows scroll, Enter or a click picks.
// Item options also match @mod and #tag queries through ItemSearchQuery.
public final class ChoiceDropdown{
    public record Option(String value, String label, ItemStack icon){
        public Option{
            value = value == null ? "" : value;
            label = label == null || label.isBlank() ? value : label;
            icon = icon == null ? ItemStack.EMPTY : icon;
        }
    }
    public record Colors(int panel, int border, int text, int muted, int accent, int hover){}
    private static final int ROW = 16, HEADER = 16, MAX_ROWS = 12;
    private final Font font;
    private final Colors colors;
    private List<Option> options = List.of(), filtered = List.of();
    private Consumer<Option> pick;
    private String title = "", query = "";
    private int x, y, width, rows, scroll, selected;
    private boolean open;

    public ChoiceDropdown(Font font, Colors colors){ this.font = font; this.colors = colors; }

    // Open below the anchor, or above it when there is no room below
    public void open(String title, List<Option> options, int anchorX, int anchorY, int anchorWidth, int anchorHeight,
                     int screenWidth, int screenHeight, Consumer<Option> pick){
        this.title = title == null ? "" : title; this.options = List.copyOf(options); this.pick = pick;
        query = ""; scroll = 0; selected = 0; open = true;
        width = Math.min(Math.max(anchorWidth, 180), Math.max(120, screenWidth - 8));
        rows = Math.max(1, Math.min(MAX_ROWS, (screenHeight - 24)/ROW - 1));
        int height = HEADER + rows*ROW + 4;
        x = Math.clamp(anchorX, 4, Math.max(4, screenWidth - width - 4));
        int below = anchorY + anchorHeight + 2;
        y = below + height <= screenHeight - 2 ? below : Math.max(2, anchorY - height - 2);
        filter();
    }
    public void close(){ open = false; pick = null; }
    public boolean isOpen(){ return open; }
    public boolean contains(double mx, double my){ return open && mx >= x && my >= y && mx < x + width && my < y + HEADER + rows*ROW + 4; }

    public void render(GuiGraphics graphics, int mouseX, int mouseY){
        if(!open) return;
        int height = HEADER + rows*ROW + 4;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        graphics.fill(x, y, x + width, y + height, colors.border());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, colors.panel());
        String search = query.isEmpty() ? title + " - type to search" : query + "_";
        graphics.drawString(font, font.plainSubstrByWidth(search, width - 40), x + 5, y + 4, query.isEmpty() ? colors.muted() : colors.text(), false);
        String count = filtered.size() + "";
        graphics.drawString(font, count, x + width - 5 - font.width(count), y + 4, colors.muted(), false);
        graphics.fill(x + 1, y + HEADER - 1, x + width - 1, y + HEADER, colors.border());
        if(filtered.isEmpty()) graphics.drawString(font, "No matches", x + 5, y + HEADER + 4, colors.muted(), false);
        for(int row = 0; row < rows && scroll + row < filtered.size(); row++){
            int idx = scroll + row, top = y + HEADER + row*ROW;
            var option = filtered.get(idx);
            boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= top && mouseY < top + ROW;
            if(hovered || idx == selected) graphics.fill(x + 1, top, x + width - 1, top + ROW, colors.hover());
            int textX = x + 5;
            if(!option.icon().isEmpty()){ graphics.renderItem(option.icon(), x + 3, top); textX = x + 22; }
            graphics.drawString(font, font.plainSubstrByWidth(option.label(), width - (textX - x) - 6), textX, top + 4, idx == selected ? colors.accent() : colors.text(), false);
        }
        if(filtered.size() > rows){
            int track = rows*ROW, thumb = Math.max(8, track*rows/filtered.size());
            int thumbY = y + HEADER + (track - thumb)*scroll/Math.max(1, filtered.size() - rows);
            graphics.fill(x + width - 3, thumbY, x + width - 1, thumbY + thumb, colors.accent());
        }
        graphics.pose().popPose();
    }

    // While open every click is consumed; clicking outside closes without picking
    public boolean mouseClicked(double mouseX, double mouseY, int button){
        if(!open) return false;
        if(!contains(mouseX, mouseY)){ close(); return true; }
        int row = (int)(mouseY - y - HEADER)/ROW;
        if(mouseY >= y + HEADER && row >= 0 && scroll + row < filtered.size()) choose(filtered.get(scroll + row));
        return true;
    }
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY){
        if(!open) return false;
        scroll = Math.clamp(scroll - (int)Math.signum(scrollY)*3, 0, Math.max(0, filtered.size() - rows));
        return true;
    }
    public boolean keyPressed(int key){
        if(!open) return false;
        switch(key){
            case 256 -> close();
            case 257, 335 -> { if(selected < filtered.size()) choose(filtered.get(selected)); }
            case 264 -> move(1);
            case 265 -> move(-1);
            case 259 -> { if(!query.isEmpty()){ query = query.substring(0, query.length() - 1); filter(); } }
            default -> {}
        }
        return true;
    }
    public boolean charTyped(char ch){
        if(!open) return false;
        if(ch >= ' ' && query.length() < 64){ query += ch; filter(); }
        return true;
    }

    private void choose(Option option){
        var action = pick;
        close();
        if(action != null) action.accept(option);
    }
    private void move(int delta){
        if(filtered.isEmpty()) return;
        selected = Math.clamp(selected + delta, 0, filtered.size() - 1);
        if(selected < scroll) scroll = selected;
        if(selected >= scroll + rows) scroll = selected - rows + 1;
    }
    private void filter(){
        String needle = query.strip().toLowerCase(Locale.ROOT);
        var itemQuery = needle.isEmpty() ? null : ItemSearchQuery.compile(query.strip());
        filtered = options.stream().filter(option -> {
            if(needle.isEmpty()) return true;
            if(option.label().toLowerCase(Locale.ROOT).contains(needle) || option.value().toLowerCase(Locale.ROOT).contains(needle)) return true;
            var id = option.icon().isEmpty() ? null : ResourceLocation.tryParse(option.value());
            return id != null && itemQuery.test(ItemSearchQuery.item(id, option.icon()));
        }).toList();
        selected = 0; scroll = 0;
    }
}
