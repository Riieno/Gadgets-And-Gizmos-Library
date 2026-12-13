package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

// Edit visibility lists with the same switches as category multiselect menus
public final class TypeFilterDropdown{
    public record Option(String id, String label){}
    private static final int ROW = 20, HEADER = 58;
    private final Font font;
    private final ChoiceDropdown.Colors colors;
    private List<Option> options = List.of(), filtered = List.of();
    private List<String> selected = List.of();
    private TypeVisibilityFilter<String> filter;
    private Runnable changed;
    private boolean open, allowlist;
    private String query = "";
    private int x, y, width, rows, scroll;

    public TypeFilterDropdown(Font font, ChoiceDropdown.Colors colors){ this.font = font; this.colors = colors; }
    public boolean isOpen(){ return open; }
    public void close(){ open = false; changed = null; }

    // Snapshot choices only when opened; list edits publish a single visibility invalidation
    public void open(boolean allowlist, List<Option> options, Collection<String> selected,
                     TypeVisibilityFilter<String> filter, int anchorX, int anchorY, int anchorWidth,
                     int screenWidth, int screenHeight, Runnable changed){
        this.allowlist = allowlist; this.options = List.copyOf(options); this.selected = List.copyOf(selected);
        this.filter = filter; this.changed = changed; query = ""; scroll = 0; open = true;
        width = Math.min(Math.max(260, anchorWidth), Math.max(120, screenWidth - 8));
        rows = Math.max(1, Math.min(10, (screenHeight - HEADER - 12) / ROW));
        int height = HEADER + rows * ROW + 4;
        x = Math.clamp(anchorX, 4, Math.max(4, screenWidth - width - 4));
        y = anchorY + height <= screenHeight - 4 ? anchorY : Math.max(4, screenHeight - height - 4);
        refilter();
    }
    public void render(GuiGraphics graphics, int mx, int my){
        if(!open) return;
        int height = HEADER + rows * ROW + 4;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        graphics.fill(x, y, x + width, y + height, colors.border());
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, colors.panel());
        graphics.drawString(font, allowlist ? "Allowlist: hide other block types" : "Blacklist: hide matching block types", x + 6, y + 5, colors.text(), false);
        graphics.drawString(font, font.plainSubstrByWidth(query.isEmpty() ? "Type to search; arrow moves to other list" : query + "_", width - 12),
                x + 6, y + 18, colors.muted(), false);
        control(graphics, x + 4, y + 32, width - 74, "Add " + selected.size() + " selected types", !selected.isEmpty(), mx, my);
        control(graphics, x + width - 66, y + 32, 62, "Clear list", true, mx, my);
        for(int row = 0; row < rows && scroll + row < filtered.size(); row++){
            Option option = filtered.get(scroll + row);
            int top = y + HEADER + row * ROW;
            boolean member = filter.contains(option.id(), allowlist);
            if(inside(mx, my, x + 4, top, width - 8, ROW)) graphics.fill(x + 4, top, x + width - 4, top + ROW, colors.hover());
            GuiControlPreviews.drawFittedText(graphics, font, Component.literal(option.label()), x + 7, top, width - 78, ROW, 1,
                    member ? colors.accent() : colors.text(), false);
            GuiControlPreviews.drawBooleanSwitch(graphics, x + width - 32, top, ROW, member, 1);
            if(member) control(graphics, x + width - 27, top + 1, 23, "->", true, mx, my);
        }
        if(filtered.isEmpty()) graphics.drawString(font, "No block types", x + 7, y + HEADER + 5, colors.muted(), false);
        if(filtered.size() > rows){
            int track = rows * ROW, thumb = Math.max(10, track * rows / filtered.size());
            int top = y + HEADER + scroll * (track - thumb) / (filtered.size() - rows);
            graphics.fill(x + width - 3, top, x + width - 1, top + thumb, colors.accent());
        }
        graphics.pose().popPose();
    }
    public boolean mouseClicked(double mx, double my, int button){
        if(!open) return false;
        if(!inside(mx, my, x, y, width, HEADER + rows * ROW + 4)){ close(); return true; }
        if(button != 0) return true;
        if(inside(mx, my, x + 4, y + 32, width - 74, 18)){
            selected.forEach(id -> filter.add(id, allowlist)); publish(); return true;
        }
        if(inside(mx, my, x + width - 66, y + 32, 62, 18)){ filter.clear(allowlist); publish(); return true; }
        int row = (int)(my - y - HEADER) / ROW;
        if(my >= y + HEADER && row >= 0 && row < rows && scroll + row < filtered.size()){
            String id = filtered.get(scroll + row).id();
            if(filter.contains(id, allowlist) && mx >= x + width - 28) filter.add(id, !allowlist);
            else if(filter.contains(id, allowlist)) filter.remove(id, allowlist);
            else filter.add(id, allowlist);
            publish();
        }
        return true;
    }
    public boolean mouseScrolled(double mx, double my, double amount){
        if(!open) return false;
        scroll = Math.clamp(scroll - (int)Math.signum(amount) * 3, 0, Math.max(0, filtered.size() - rows));
        return true;
    }
    public boolean keyPressed(int key){
        if(!open) return false;
        if(key == 256) close();
        else if(key == 259 && !query.isEmpty()){ query = query.substring(0, query.length() - 1); refilter(); }
        else if(key == 264) scroll = Math.min(Math.max(0, filtered.size() - rows), scroll + 1);
        else if(key == 265) scroll = Math.max(0, scroll - 1);
        return true;
    }
    public boolean charTyped(char ch){
        if(!open) return false;
        if(ch >= ' ' && query.length() < 128){ query += ch; refilter(); }
        return true;
    }
    private void publish(){ if(changed != null) changed.run(); }
    private void refilter(){
        String search = query.strip().toLowerCase(Locale.ROOT);
        filtered = options.stream().filter(option -> option.id().toLowerCase(Locale.ROOT).contains(search)
                || option.label().toLowerCase(Locale.ROOT).contains(search)).toList();
        scroll = 0;
    }
    private void control(GuiGraphics graphics, int x, int y, int width, String label, boolean enabled, int mx, int my){
        graphics.fill(x, y, x + width, y + 18, enabled && inside(mx, my, x, y, width, 18) ? colors.hover() : colors.panel());
        graphics.renderOutline(x, y, width, 18, colors.border());
        GuiControlPreviews.drawFittedText(graphics, font, Component.literal(label), x + 2, y, width - 4, 18, 1,
                enabled ? colors.text() : colors.muted(), true);
    }
    private static boolean inside(double mx, double my, int x, int y, int width, int height){ return mx >= x && mx < x + width && my >= y && my < y + height; }
}
