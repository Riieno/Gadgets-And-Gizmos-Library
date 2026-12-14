package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.render.GuiNineSlice;
import com.rieno.gadgetsandgizmos.lib.client.render.GuiPoseScissor;
import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import com.rieno.gadgetsandgizmos.lib.inventory.StorageNetworkGroups;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import java.util.function.Consumer;

// Edit named storage groups using the host's painted sidebar and content regions.
public final class StorageNetworkEditor{
    public record Member(String id, String label, String detail){}
    private static final int ROW_HEIGHT = 24;
    private static final float TEXT_SCALE = .75F;
    private static final DocumentationModal.Layout DEFAULT_LAYOUT = new DocumentationModal.Layout(
            region(8, 29, 101, 171), region(120, 29, 318, 171), region(8, 18, 101, 8),
            region(120, 18, 318, 8), region(342, 207, 47, 12), region(392, 207, 47, 12), region(6, 208, 280, 10));
    private final Font font;
    private final PaintedGuiStyle style;
    private final GuiNineSlice rowTexture;
    private final GuiTextureRegion checkedTexture, uncheckedTexture;
    private final StorageNetworkGroups groups = new StorageNetworkGroups();
    private final List<Member> members;
    private final Map<String, ItemSearchQuery.Entry> searchable = new LinkedHashMap<>();
    private final Consumer<CompoundTag> saved;
    private final Runnable closed;
    private DocumentationModal.TextureAppearance appearance;
    private GuiCanvasTransform transform = new GuiCanvasTransform(0, 0, 1);
    private InlineTextEditor editor;
    private boolean editingSearch;
    private String selected = "", status = "", query = "";
    private List<Member> filteredMembers;
    private int groupScroll, memberScroll;

    public StorageNetworkEditor(PaintedGuiStyle style, GuiNineSlice rowTexture, GuiTextureRegion checkedTexture,
            GuiTextureRegion uncheckedTexture, Font font, CompoundTag initial, List<Member> members,
            Consumer<CompoundTag> saved, Runnable closed){
        this.style = style; this.rowTexture = rowTexture; this.checkedTexture = checkedTexture; this.uncheckedTexture = uncheckedTexture;
        this.font = font;
        var unique = new LinkedHashMap<String, Member>(); members.forEach(member -> unique.putIfAbsent(member.id(), member));
        this.members = List.copyOf(unique.values()); this.saved = saved; this.closed = closed; groups.read(initial);
        for(Member member : this.members) searchable.put(member.id(), new ItemSearchQuery.Entry(member.id(),
                member.label() + " " + member.detail(), "", List.of()));
        filteredMembers = this.members;
    }

    // Keep the documentation panel, sidebar artwork and input regions in one shared coordinate frame.
    public StorageNetworkEditor withAppearance(DocumentationModal.TextureAppearance appearance){
        this.appearance = Objects.requireNonNull(appearance); return this;
    }
    private DocumentationModal.Layout layout(){ return appearance == null ? DEFAULT_LAYOUT : appearance.layout(); }
    private int panelWidth(){ return appearance == null ? 446 : appearance.frame().panel().width(); }
    private int panelHeight(){ return appearance == null ? 220 : appearance.frame().panel().height(); }
    private int groupRows(){ return Math.max(1, layout().pages().height() / ROW_HEIGHT); }
    private int memberRows(){ return Math.max(1, layout().body().height() / ROW_HEIGHT); }
    private static HelpModalAppearance.Region region(int x, int y, int width, int height){ return new HelpModalAppearance.Region(x, y, width, height); }
    private static boolean contains(HelpModalAppearance.Region area, double x, double y){
        return x >= area.x() && x < area.x() + area.width() && y >= area.y() && y < area.y() + area.height();
    }
    private HelpModalAppearance.Region createButton(){ var footer = layout().footer(); return region(footer.x(), layout().back().y(), 40, 12); }
    private HelpModalAppearance.Region renameButton(){ var footer = layout().footer(); return region(footer.x() + 44, layout().back().y(), 44, 12); }
    private HelpModalAppearance.Region deleteButton(){ var footer = layout().footer(); return region(footer.x() + 92, layout().back().y(), 40, 12); }
    private boolean assigned(String id){ return groups.groups().stream().anyMatch(group -> group.members().contains(id)); }
    private String selectedName(){ var group = groups.get(selected); return group == null ? "Default (unassigned)" : group.name(); }

    void resize(int screenWidth, int screenHeight){
        transform = appearance == null ? GuiCanvasTransform.fit(panelWidth(), panelHeight(), screenWidth, screenHeight, 8, 2)
                : appearance.frame().transform(screenWidth, screenHeight);
        placeEditor();
    }
    private void placeEditor(){
        if(editor == null || !editor.isOpen()) return;
        var bounds = editingSearch ? layout().status() : layout().pagesTitle();
        float scale = Math.min(TEXT_SCALE, bounds.height() / (float)(font.lineHeight + 2));
        double y = bounds.y() + (bounds.height() - (font.lineHeight + 2) * scale) / 2;
        editor.setBounds((int)Math.round(transform.screenX(bounds.x() + 2)), (int)Math.round(transform.screenY(y)),
                Math.max(1, (int)Math.floor((bounds.width() - 4) * transform.scale())), transform.scale() * scale);
    }
    private void search(String value){
        query = value;
        var filter = ItemSearchQuery.compile(value);
        filteredMembers = members.stream().filter(member -> filter.test(searchable.get(member.id()))).toList(); memberScroll = 0;
    }
    private boolean finishEditor(){
        if(editor != null && editor.isOpen()) editor.accept();
        if(editor != null && editor.isOpen()){ status = "Enter a non-empty network name"; return false; }
        editor = null; return true;
    }
    private void rename(){
        var group = groups.get(selected); if(group == null) return;
        String id = group.id(); editingSearch = false; status = "";
        editor = new InlineTextEditor(font, Component.literal("Network name"), group.name(), 64,
                value -> { groups.rename(id, value); status = ""; }, () -> status = "");
        editor.setDecorated(false);
        editor.setValidator(value -> !value.isBlank() && value.strip().length() <= 64 && value.chars().noneMatch(Character::isISOControl));
        placeEditor();
    }
    private void editSearch(){
        String previous = query; editingSearch = true; status = "";
        editor = new InlineTextEditor(font, Component.literal("Search storage"), query, 128, this::search, () -> search(previous));
        editor.setDecorated(false); editor.setResponder(this::search); placeEditor();
    }

    public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY, float partial){
        resize(screenWidth, screenHeight);
        double x = transform.localX(mouseX), y = transform.localY(mouseY);
        boolean editing = editor != null && editor.isOpen();
        graphics.fill(0, 0, screenWidth, screenHeight, 0xB0000000);
        graphics.pose().pushPose();
        try{
            graphics.pose().translate(transform.x(), transform.y(), 0); graphics.pose().scale(transform.scale(), transform.scale(), 1);
            if(appearance == null) style.renderPanel(graphics, 0, 0, panelWidth(), panelHeight());
            else appearance.frame().panel().draw(graphics, 0, 0);
            text(graphics, "Storage Networks", region(5, 2, panelWidth() - 10, 10), 0xFFFFFFFF, false);
            if(!editing || editingSearch) field(graphics, layout().pagesTitle(), selectedName(), groups.get(selected) != null, x, y);
            if(!editing || !editingSearch) field(graphics, layout().status(), query.isEmpty() ? "Search storage" : query, true, x, y);
            var all = groups.groups(); groupScroll = Math.clamp(groupScroll, 0, Math.max(0, all.size() + 1 - groupRows()));
            var sidebar = layout().pages();
            try(var clip = GuiPoseScissor.push(graphics, sidebar.x(), sidebar.y(), sidebar.x() + sidebar.width(), sidebar.y() + sidebar.height())){
                for(int row = 0; row < groupRows(); row++){
                    int idx = groupScroll + row; if(idx > all.size()) break;
                    String id = idx == 0 ? "" : all.get(idx - 1).id(); String label = idx == 0 ? "Default (unassigned)" : all.get(idx - 1).name();
                    var bounds = region(sidebar.x(), sidebar.y() + row * ROW_HEIGHT, sidebar.width() - 4, ROW_HEIGHT - 1);
                    if(appearance == null) style.renderButton(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), contains(bounds, x, y), true, id.equals(selected));
                    else (id.equals(selected) ? appearance.selectedButton() : appearance.button()).draw(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height());
                    if(contains(bounds, x, y)) graphics.fill(bounds.x() + 1, bounds.y() + 1, bounds.x() + bounds.width() - 1, bounds.y() + bounds.height() - 1, 0x22FFFFFF);
                    text(graphics, label, region(bounds.x() + 4, bounds.y(), bounds.width() - 8, bounds.height()), 0xFFFFFFFF, false);
                }
            }
            var body = layout().body(); memberScroll = Math.clamp(memberScroll, 0, Math.max(0, filteredMembers.size() - memberRows()));
            var group = groups.get(selected);
            try(var clip = GuiPoseScissor.push(graphics, body.x(), body.y(), body.x() + body.width(), body.y() + body.height())){
                for(int row = 0; row < memberRows() && row + memberScroll < filteredMembers.size(); row++){
                    Member member = filteredMembers.get(row + memberScroll); int top = body.y() + row * ROW_HEIGHT;
                    boolean checked = group == null ? !assigned(member.id()) : group.members().contains(member.id());
                    rowTexture.draw(graphics, body.x(), top, body.width() - 4, ROW_HEIGHT - 1);
                    (checked ? checkedTexture : uncheckedTexture).draw(graphics, body.x() + 3, top + 4, 15, 15);
                    text(graphics, member.label(), region(body.x() + 23, top + 1, body.width() - 32, 11), 0xFFFFFFFF, false);
                    text(graphics, member.detail(), region(body.x() + 23, top + 12, body.width() - 32, 10), 0xFFB8B8B8, false);
                }
                if(filteredMembers.isEmpty()) text(graphics, "No matching storage", body, 0xFFB8B8B8, true);
            }
            scrollbar(graphics, sidebar, all.size() + 1, groupRows(), groupScroll);
            scrollbar(graphics, body, filteredMembers.size(), memberRows(), memberScroll);
            button(graphics, createButton(), "New", all.size() < StorageNetworkGroups.MAX_GROUPS, x, y);
            button(graphics, renameButton(), "Rename", group != null, x, y);
            button(graphics, deleteButton(), "Delete", group != null, x, y);
            button(graphics, layout().back(), "Save", true, x, y); button(graphics, layout().refresh(), "Cancel", true, x, y);
            String message = status.isEmpty() ? filteredMembers.size() + " storage | Shared membership allowed" : status;
            text(graphics, message, region(layout().footer().x() + 138, layout().footer().y(),
                    Math.max(1, layout().back().x() - layout().footer().x() - 145), layout().footer().height()), status.isEmpty() ? 0xFF303030 : 0xFF991111, false);
        }finally{ graphics.pose().popPose(); }
        if(editing){ placeEditor(); editor.render(graphics, mouseX, mouseY, partial); }
    }
    private void field(GuiGraphics graphics, HelpModalAppearance.Region bounds, String value, boolean enabled, double x, double y){
        if(enabled && contains(bounds, x, y)) graphics.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), 0x22FFFFFF);
        text(graphics, value, region(bounds.x() + 2, bounds.y(), bounds.width() - 4, bounds.height()), enabled ? 0xFFFFFFFF : 0xFFAAAAAA, false);
    }
    private void text(GuiGraphics graphics, String value, HelpModalAppearance.Region bounds, int color, boolean centered){
        float scale = Math.min(TEXT_SCALE, bounds.height() / (float)font.lineHeight);
        String label = font.plainSubstrByWidth(value, Math.max(1, (int)(bounds.width() / scale)));
        graphics.pose().pushPose();
        try{
            double x = bounds.x() + (centered ? (bounds.width() - font.width(label) * scale) / 2 : 0);
            graphics.pose().translate(x, bounds.y() + (bounds.height() - font.lineHeight * scale) / 2, 1); graphics.pose().scale(scale, scale, 1);
            graphics.drawString(font, label, 0, 0, color, false);
        }finally{ graphics.pose().popPose(); }
    }
    private void button(GuiGraphics graphics, HelpModalAppearance.Region bounds, String label, boolean enabled, double x, double y){
        if(appearance == null) style.renderButton(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height(), contains(bounds, x, y), enabled, false);
        else{
            appearance.actionButton().draw(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height());
            if(!enabled) graphics.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), 0x66000000);
            else if(contains(bounds, x, y)) graphics.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), 0x22FFFFFF);
        }
        text(graphics, label, bounds, enabled ? 0xFFFFFFFF : 0xFF888888, true);
    }
    private void scrollbar(GuiGraphics graphics, HelpModalAppearance.Region bounds, int count, int rows, int offset){
        if(count <= rows) return;
        int x = bounds.x() + bounds.width() - 3, height = Math.max(9, bounds.height() * rows / count);
        int y = bounds.y() + (bounds.height() - height) * offset / (count - rows);
        graphics.fill(x, bounds.y(), x + 2, bounds.y() + bounds.height(), 0xFF404040); graphics.fill(x, y, x + 2, y + height, 0xFFE5BA64);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button){
        if(button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
        if(editor != null && editor.isOpen() && editor.mouseClicked(mouseX, mouseY, button)) return true;
        if(!finishEditor()) return true;
        double x = transform.localX(mouseX), y = transform.localY(mouseY);
        try{
            if(contains(layout().pagesTitle(), x, y)){ rename(); return true; }
            if(contains(layout().status(), x, y)){ editSearch(); return true; }
            if(contains(createButton(), x, y)){
                if(groups.groups().size() < StorageNetworkGroups.MAX_GROUPS){ selected = groups.create("Network " + (groups.groups().size() + 1)); groupScroll = Math.max(0, groups.groups().size() + 1 - groupRows()); rename(); }
            }else if(contains(renameButton(), x, y)) rename();
            else if(contains(deleteButton(), x, y)){ groups.remove(selected); selected = ""; }
            else if(contains(layout().back(), x, y)){ saved.accept(groups.toTag()); closed.run(); }
            else if(contains(layout().refresh(), x, y)) closed.run();
            else if(contains(layout().pages(), x, y)){
                int idx = (int)(y - layout().pages().y()) / ROW_HEIGHT + groupScroll;
                if(idx <= groups.groups().size()) selected = idx == 0 ? "" : groups.groups().get(idx - 1).id();
            }else if(contains(layout().body(), x, y) && groups.get(selected) != null){
                int idx = (int)(y - layout().body().y()) / ROW_HEIGHT + memberScroll;
                if(idx < filteredMembers.size()){
                    Set<String> chosen = new LinkedHashSet<>(groups.get(selected).members()); String id = filteredMembers.get(idx).id();
                    if(!chosen.remove(id)) chosen.add(id); groups.members(selected, chosen);
                }
            }
        }catch(IllegalArgumentException ex){ status = ex.getMessage(); }
        return true;
    }
    public boolean mouseDragged(double x, double y, int button){ if(editor != null && editor.isOpen()) editor.mouseDragged(x, y, button); return true; }
    public boolean mouseReleased(double x, double y, int button){ if(editor != null && editor.isOpen()) editor.mouseReleased(x, y, button); return true; }
    public boolean mouseScrolled(double mouseX, double mouseY, double delta){
        double x = transform.localX(mouseX), y = transform.localY(mouseY);
        if(contains(layout().pages(), x, y)) groupScroll = Math.clamp(groupScroll - (int)Math.signum(delta), 0, Math.max(0, groups.groups().size() + 1 - groupRows()));
        else if(contains(layout().body(), x, y)) memberScroll = Math.clamp(memberScroll - (int)Math.signum(delta) * 3, 0, Math.max(0, filteredMembers.size() - memberRows()));
        return true;
    }
    public boolean keyPressed(int key, int scan, int modifiers){
        if(editor != null && editor.isOpen()){ editor.keyPressed(key, scan, modifiers); return true; }
        if(key == GLFW.GLFW_KEY_ESCAPE) closed.run();
        return true;
    }
    public boolean charTyped(char ch, int modifiers){ if(editor != null && editor.isOpen()) editor.charTyped(ch, modifiers); return true; }
}
