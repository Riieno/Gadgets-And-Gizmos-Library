package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.ui.MarkdownText;
import com.rieno.gadgetsandgizmos.lib.client.ui.GuiRenderLayer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

// Present a single Markdown tutorial bubble with one acknowledgement button and no navigation controls.
public final class TutorialNoticeScreen extends Screen{
    private final Screen parent;
    private final String body, button;
    private final Runnable acknowledge;
    private TutorialOverlay.BubbleLayout layout;
    private float scale;
    private Button continueButton;
    private boolean closing;

    public TutorialNoticeScreen(Screen parent, String title, String body, String button, Runnable acknowledge){
        super(Component.literal(title));
        if(title.isBlank() || button.isBlank()) throw new IllegalArgumentException("A notice needs a title and button");
        this.parent = parent;
        this.body = body;
        this.button = button;
        this.acknowledge = java.util.Objects.requireNonNull(acknowledge);
    }

    @Override protected void init(){
        var fitted = com.rieno.gadgetsandgizmos.lib.tutorial.TutorialNoticeLayout.fit(width, height, font.width(title),
                wrapWidth -> MarkdownText.layout(font, body, wrapWidth).size());
        int bw = fitted.width();
        var formatted = MarkdownText.layout(font, body, bw - 20);
        int count = fitted.lines(), bh = fitted.height();
        scale = fitted.scale();
        int x = fitted.x(), y = fitted.y();
        var region = new TutorialRegion(x, y, bw, bh);
        layout = new TutorialOverlay.BubbleLayout(region, new TutorialRegion(x + 9, y + 7, bw - 18, font.lineHeight),
                new TutorialRegion(x + 9, y + 26, bw - 18, count*TutorialOverlay.BUBBLE_LINE),
                formatted.stream().map(MarkdownText.Line::plainText).toList(), count, y + 30 + count*10, region.bottom() - 22,
                Math.max(80, font.width(button) + 20), formatted);
        int buttonX = region.x() + (bw - layout.buttonWidth())/2;
        continueButton = addRenderableWidget(Button.builder(Component.literal(button), b -> onClose()).bounds(
                Math.round(buttonX*scale), Math.round(layout.buttonY()*scale),
                Math.max(1, Math.round(layout.buttonWidth()*scale)), Math.max(1, Math.round(16*scale))).build());
        setInitialFocus(children().getFirst());
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta){
        try(var background = GuiRenderLayer.pushFlattened(graphics, 0)){
            parent.render(graphics, -10000, -10000, delta);
        }
        try(var foreground = GuiRenderLayer.push(graphics, 3000)){
            graphics.fill(0, 0, width, height, 0xBB0D1215);
            var style = TutorialOverlay.Style.of((com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial.Overlay)null);
            graphics.pose().scale(scale, scale, 1);
            TutorialOverlay.drawBubble(graphics, font, layout, style, title.getString(), "", 1, 0, "", false, true, true);
            int x = layout.bubble().x() + (layout.bubble().width() - layout.buttonWidth())/2;
            TutorialOverlay.button(graphics, font, button, x, layout.buttonY(), layout.buttonWidth(), true,
                    continueButton.isFocused() || new TutorialRegion(x, layout.buttonY(), layout.buttonWidth(), 16).contains(mouseX/scale, mouseY/scale), style);
        }
    }

    @Override public boolean shouldCloseOnEsc(){ return false; }
    @Override public void onClose(){
        if(closing || minecraft.screen != this) return;
        closing = true;
        TutorialPopups.complete(this);
        try{ acknowledge.run(); }
        finally{
            if(minecraft.screen == this) minecraft.setScreen(parent);
        }
    }
    @Override public boolean isPauseScreen(){ return false; }
}
