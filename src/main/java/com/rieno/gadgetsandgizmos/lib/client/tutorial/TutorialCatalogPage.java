package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.ui.DocumentationModal;
import com.rieno.gadgetsandgizmos.lib.client.ui.HelpModalStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.function.Supplier;

// A documentation page listing every guided tutorial. Start plays one from the screen the documentation is open on, and the
// tutorial returns there when it is finished, skipped or closed. Tutorials for GUIs that cannot be opened from here say so.
public final class TutorialCatalogPage implements DocumentationModal.CustomPage{
    private static final int ROW = 34, BUTTON_W = 62;
    private final Supplier<Screen> origin;
    private final String title;
    private final TutorialCatalog.Scope scope;
    private List<TutorialCatalog.Entry> entries = List.of();
    private int scroll;
    private String status = "";

    // Every installed tutorial
    public TutorialCatalogPage(Supplier<Screen> origin){ this(origin, "Guided Tutorials", TutorialCatalog.Scope.ALL); }
    // Only the tutorials the scope includes, such as a mod's own namespace
    public TutorialCatalogPage(Supplier<Screen> origin, TutorialCatalog.Scope scope){ this(origin, "Guided Tutorials", scope); }
    public TutorialCatalogPage(Supplier<Screen> origin, String title, TutorialCatalog.Scope scope){
        this.origin = origin; this.title = title; this.scope = java.util.Objects.requireNonNull(scope);
    }

    @Override public String title(){ return title; }
    @Override public void opened(){ entries = TutorialCatalog.entries(origin.get(), scope); scroll = 0; status = ""; }

    @Override public void render(GuiGraphics graphics, Font font, int x, int y, int width, int height, HelpModalStyle style, int mouseX, int mouseY){
        if(entries.isEmpty()) entries = TutorialCatalog.entries(origin.get(), scope);
        graphics.drawString(font, font.plainSubstrByWidth(status.isEmpty() ? entries.size() + " tutorials. Start one to play it here; it returns to this page when it ends." : status,
                Math.max(1, width - 8)), x + 4, y + 4, status.isEmpty() ? style.muted() : style.accent(), false);
        int top = y + 18, visible = Math.max(1, (height - 18)/ROW);
        scroll = Math.clamp(scroll, 0, Math.max(0, entries.size() - visible));
        graphics.enableScissor(x, top, x + width, y + height);
        for(int idx = scroll; idx < entries.size() && idx < scroll + visible + 1; idx++){
            var entry = entries.get(idx);
            int rowY = top + (idx - scroll)*ROW;
            graphics.fill(x, rowY, x + width, rowY + ROW - 3, style.panel());
            int textWidth = Math.max(1, width - BUTTON_W - 18);
            graphics.drawString(font, font.plainSubstrByWidth(entry.title(), textWidth), x + 6, rowY + 5, style.text(), false);
            String detail = screenName(entry.screen()) + " - " + entry.steps() + (entry.steps() == 1 ? " step" : " steps") + " - " + stateName(entry.state())
                    + (entry.entryPoint() ? "" : " - follow-up")
                    + (entry.launchable() ? "" : " - open its GUI to play it");
            graphics.drawString(font, font.plainSubstrByWidth(detail, textWidth), x + 6, rowY + 17, entry.launchable() ? style.muted() : style.border(), false);
            int bx = x + width - BUTTON_W - 6, by = rowY + 7;
            boolean hovered = entry.launchable() && mouseX >= bx && mouseX < bx + BUTTON_W && mouseY >= by && mouseY < by + 16;
            graphics.fill(bx, by, bx + BUTTON_W, by + 16, hovered ? style.accent() : style.border());
            graphics.fill(bx + 1, by + 1, bx + BUTTON_W - 1, by + 15, style.background());
            String label = entry.state().equals("completed") || entry.state().equals("skipped") ? "Replay" : "Start";
            String rowId = "tutorial/" + com.rieno.gadgetsandgizmos.lib.client.ui.UiRegions.slug(entry.id().toString());
            com.rieno.gadgetsandgizmos.lib.client.ui.UiRegions.mark(graphics, rowId, x, rowY, width, ROW - 3);
            com.rieno.gadgetsandgizmos.lib.client.ui.UiRegions.mark(graphics, rowId + "/start", bx, by, BUTTON_W, 16);
            graphics.drawCenteredString(font, label, bx + BUTTON_W/2, by + 4, entry.launchable() ? style.text() : style.border());
        }
        graphics.disableScissor();
    }

    @Override public boolean mouseClicked(int x, int y, int width, int height, double mouseX, double mouseY, int button){
        if(button != 0) return false;
        int top = y + 18, idx = scroll + (int)Math.floor((mouseY - top)/ROW);
        if(mouseY < top || idx < 0 || idx >= entries.size()) return false;
        var entry = entries.get(idx);
        int bx = x + width - BUTTON_W - 6, by = top + (idx - scroll)*ROW + 7;
        if(mouseX < bx || mouseX >= bx + BUTTON_W || mouseY < by || mouseY >= by + 16) return false;
        if(!entry.launchable()){ status = entry.title() + " plays when you open its GUI"; return true; }
        if(!TutorialCatalog.start(origin.get(), entry.id())) status = "Could not start " + entry.title();
        else entries = List.of();
        return true;
    }

    @Override public boolean mouseScrolled(int x, int y, int width, int height, double mouseX, double mouseY, double amount){
        scroll = Math.max(0, scroll - (int)Math.signum(amount));
        return true;
    }

    // acc/main_graph becomes "Acc / Main graph"
    private static String screenName(ResourceLocation screen){
        var parts = screen.getPath().split("/");
        var res = new StringBuilder();
        for(String part : parts){
            if(part.isEmpty()) continue;
            String words = part.replace('_', ' ');
            if(!res.isEmpty()) res.append(" / ");
            res.append(Character.toUpperCase(words.charAt(0))).append(words.substring(1));
        }
        return res.isEmpty() ? screen.toString() : res.toString();
    }
    private static String stateName(String state){
        return switch(state){
            case "completed" -> "Completed";
            case "skipped" -> "Skipped";
            case "updated" -> "Updated";
            default -> "New";
        };
    }
}
