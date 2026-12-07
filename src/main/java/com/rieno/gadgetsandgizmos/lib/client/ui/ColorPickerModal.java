package com.rieno.gadgetsandgizmos.lib.client.ui;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextureRegion;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

// Reusable HSV color picker modal with live values, hex input, and explicit confirmation.
public final class ColorPickerModal {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final int MODAL_WIDTH = 306;
    private static final int MODAL_HEIGHT = 288;
    private static final int COLOR_AREA_SIZE = 172;
    private static final int HUE_BAR_WIDTH = 18;
    private static final int COLOR_AREA_STEPS = 48;
    private static final int HUE_BAR_STEPS = 96;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            DEFAULTS
                                                       #################
                                                           Variables
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Original color restored when the modal is cancelled.
    private final int originalColor;
    // Called whenever a live preview color changes.
    private final Consumer<Integer> changed;
    // Called after accepting the current color.
    private final Runnable accepted;
    // Called after restoring the original color on cancellation.
    private final Runnable cancelled;
    // Current alpha component.
    private int alpha;
    // Current HSV components.
    private float hue;
    private float saturation;
    private float value;
    // Current hex field text.
    private String hex = "#FFFFFF";
    // Tracks keyboard focus for the hex field.
    private boolean hexFocused;
    private InlineTextEditor hexEditor;
    private Font inputFont;
    // Edit opacity independently of the RGB channels
    private String alphaText = "255";
    private boolean alphaFocused;
    private boolean replaceAlpha;
    // Tracks dragging inside the color area.
    private boolean draggingColor;
    // Tracks dragging inside the hue bar.
    private boolean draggingHue;
    // Tracks whether this modal is available for rendering and input.
    private boolean open = true;
    // Latest rendered layout used for input.
    private Bounds bounds = Bounds.EMPTY;
    private float pointerScale = 1;
    private int pointerLeft, pointerTop;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Create one color picker with live preview and explicit accept or cancel callbacks.
    public ColorPickerModal(int initialColor, Consumer<Integer> changed, Runnable accepted, Runnable cancelled) {
        originalColor = initialColor;
        this.changed = changed == null ? ignored -> {
        } : changed;
        this.accepted = accepted == null ? () -> {
        } : accepted;
        this.cancelled = cancelled == null ? () -> {
        } : cancelled;
        setColor(initialColor, false);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Check whether this modal should be drawn and receive input.
    public boolean isOpen() {
        return open;
    }

    // Share the existing graph-header eyedropper with other color-editing controls
    public static void renderButton(GuiGraphics graphics, int x, int y, int size, boolean hovered){
        if(size <= 0) return;
        graphics.pose().pushPose();
        try{
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(size / 14F, size / 14F, 1);
            graphics.fill(0, 0, 14, 14, hovered ? 0xAAFFFFFF : 0x66000000);
            int ink = hovered ? 0xFF17202B : 0xFFFFFFFF;
            graphics.fill(9, 2, 12, 5, ink);
            graphics.fill(7, 4, 11, 6, ink);
            for(int step = 0; step < 5; step++){
                graphics.fill(7 - step, 6 + step, 8 - step, 7 + step, ink);
                graphics.fill(9 - step, 6 + step, 10 - step, 7 + step, ink);
            }
            graphics.fill(2, 11, 5, 12, ink);
        }finally{ graphics.pose().popPose(); }
    }

    // Render the picker centered within the supplied screen dimensions.
    public void render(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, Chrome chrome,
                       int mouseX, int mouseY) {
        if (!open || graphics == null || font == null) return;
        inputFont = font;
        Chrome style = chrome == null ? Chrome.DEFAULT : chrome;
        pointerScale = 1; pointerLeft = pointerTop = 0;
        bounds = layout(screenWidth, screenHeight);
        graphics.fill(0, 0, screenWidth, screenHeight, style.backdrop());
        graphics.fill(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), style.border());
        graphics.fill(bounds.x() + 1, bounds.y() + 1, bounds.right() - 1, bounds.bottom() - 1, style.panel());
        graphics.fill(bounds.x() + 1, bounds.y() + 1, bounds.right() - 1, bounds.y() + 25, style.title());
        graphics.drawString(font, "Color Picker", bounds.x() + 10, bounds.y() + 9, style.primary(), false);

        drawColorArea(graphics, bounds.colorX(), bounds.colorY(), bounds.colorSize());
        drawHueBar(graphics, bounds.hueX(), bounds.colorY(), bounds.hueWidth(), bounds.colorSize());
        drawColorCursor(graphics, bounds.colorX(), bounds.colorY(), bounds.colorSize(), style.primary());
        drawHueCursor(graphics, bounds.hueX(), bounds.colorY(), bounds.hueWidth(), bounds.colorSize(), style.primary());

        graphics.drawString(font, "Hex", bounds.hexLabelX(), bounds.hexY() + 6, style.secondary(), false);
        int hexBorder = hexFocused ? style.accent() : style.border();
        graphics.fill(bounds.hexX(), bounds.hexY(), bounds.hexRight(), bounds.hexBottom(), hexBorder);
        graphics.fill(bounds.hexX() + 1, bounds.hexY() + 1, bounds.hexRight() - 1, bounds.hexBottom() - 1,
                style.raised());
        if(!renderHexEditor(graphics, style.primary(), mouseX, mouseY))
            graphics.drawString(font, hex, bounds.hexX() + 6, bounds.hexY() + 6, style.primary(), false);
        drawPreview(graphics, bounds.previewX(), bounds.hexY(), bounds.previewRight(), bounds.hexBottom());
        graphics.fill(bounds.previewX(), bounds.hexY(), bounds.previewRight(), bounds.hexY() + 1, style.border());
        graphics.fill(bounds.previewX(), bounds.hexBottom() - 1, bounds.previewRight(), bounds.hexBottom(), style.border());
        graphics.fill(bounds.previewX(), bounds.hexY(), bounds.previewX() + 1, bounds.hexBottom(), style.border());
        graphics.fill(bounds.previewRight() - 1, bounds.hexY(), bounds.previewRight(), bounds.hexBottom(), style.border());

        Region alphaLabel = bounds.alphaLabel(), alphaField = bounds.alphaField();
        graphics.drawString(font, "Alpha (0-255)", alphaLabel.x(), alphaLabel.y() + 5, style.secondary(), false);
        graphics.fill(alphaField.x(), alphaField.y(), alphaField.right(), alphaField.bottom(),
                alphaFocused ? style.accent() : style.border());
        graphics.fill(alphaField.x() + 1, alphaField.y() + 1, alphaField.right() - 1, alphaField.bottom() - 1, style.raised());
        textureText(graphics, font, alphaField, alphaText, style.primary());

        drawButton(graphics, font, bounds.cancelX(), bounds.buttonY(), bounds.buttonWidth(), "Cancel",
                bounds.cancelContains(mouseX, mouseY), style, false);
        drawButton(graphics, font, bounds.acceptX(), bounds.buttonY(), bounds.buttonWidth(), "Accept",
                bounds.acceptContains(mouseX, mouseY), style, true);
        markParts(graphics);
    }
    // Name the colour area, hue bar, fields, preview and buttons for tutorials and other tools
    private void markParts(GuiGraphics graphics){
        if(!UiRegions.recording()) return;
        UiRegions.mark(graphics, "", bounds.x(), bounds.y(), bounds.width(), bounds.height());
        UiRegions.mark(graphics, "color_area", bounds.colorX(), bounds.colorY(), bounds.colorSize(), bounds.colorSize());
        UiRegions.mark(graphics, "hue", bounds.hueX(), bounds.colorY(), bounds.hueWidth(), bounds.colorSize());
        UiRegions.markText(graphics, "hex", bounds.hexX(), bounds.hexY(), bounds.hexRight() - bounds.hexX(), bounds.hexBottom() - bounds.hexY(), hex);
        UiRegions.mark(graphics, "preview", bounds.previewX(), bounds.hexY(), bounds.previewRight() - bounds.previewX(), bounds.hexBottom() - bounds.hexY());
        var alpha = bounds.alphaField();
        UiRegions.markText(graphics, "alpha", alpha.x(), alpha.y(), alpha.width(), alpha.height(), alphaText);
        UiRegions.mark(graphics, "cancel", bounds.cancelX(), bounds.buttonY(), bounds.cancelWidth(), bounds.buttonHeight());
        UiRegions.mark(graphics, "accept", bounds.acceptX(), bounds.buttonY(), bounds.acceptWidth(), bounds.buttonHeight());
    }

    // Draw the picker using the host's established modal frame and controls.
    public void renderStyled(GuiGraphics graphics, Font font, int screenWidth, int screenHeight,
                             Appearance appearance, int mouseX, int mouseY){
        if(!open || graphics == null || font == null) return;
        inputFont = font;
        if(appearance == null){
            render(graphics, font, screenWidth, screenHeight, Chrome.DEFAULT, mouseX, mouseY);
            return;
        }
        pointerScale = 1; pointerLeft = pointerTop = 0;
        bounds = layout(screenWidth, screenHeight, true);
        graphics.fill(0, 0, screenWidth, screenHeight, appearance.backdrop());
        appearance.panel().draw(graphics, bounds.x(), bounds.y(), bounds.width(), bounds.height());
        graphics.drawString(font, "Color Picker", bounds.x() + 12, bounds.y() + 10, appearance.titleColor(), false);

        drawColorArea(graphics, bounds.colorX(), bounds.colorY(), bounds.colorSize());
        drawHueBar(graphics, bounds.hueX(), bounds.colorY(), bounds.hueWidth(), bounds.colorSize());
        drawColorCursor(graphics, bounds.colorX(), bounds.colorY(), bounds.colorSize(), appearance.cursorColor());
        drawHueCursor(graphics, bounds.hueX(), bounds.colorY(), bounds.hueWidth(), bounds.colorSize(), appearance.cursorColor());

        graphics.drawString(font, "Hex", bounds.hexLabelX(), bounds.hexY() + 6, appearance.labelColor(), false);
        appearance.field().draw(graphics, bounds.hexX(), bounds.hexY(), bounds.hexRight() - bounds.hexX(),
                bounds.hexBottom() - bounds.hexY(), hexFocused);
        if(!renderHexEditor(graphics, appearance.valueColor(), mouseX, mouseY))
            graphics.drawString(font, hex, bounds.hexX() + 6, bounds.hexY() + 6, appearance.valueColor(), false);
        drawPreview(graphics, bounds.previewX(), bounds.hexY(), bounds.previewRight(), bounds.hexBottom());
        drawOutline(graphics, bounds.previewX(), bounds.hexY(), bounds.previewRight() - bounds.previewX(),
                bounds.hexBottom() - bounds.hexY(), appearance.borderColor());

        Region alphaLabel = bounds.alphaLabel(), alphaField = bounds.alphaField();
        graphics.drawString(font, "Alpha (0-255)", alphaLabel.x(), alphaLabel.y() + 5, appearance.labelColor(), false);
        appearance.field().draw(graphics, alphaField.x(), alphaField.y(), alphaField.width(), alphaField.height(), alphaFocused);
        textureText(graphics, font, alphaField, alphaText, appearance.valueColor());

        appearance.button().draw(graphics, font, bounds.cancelX(), bounds.buttonY(), bounds.cancelWidth(),
                bounds.buttonHeight(), "Cancel", bounds.cancelContains(mouseX, mouseY));
        appearance.button().draw(graphics, font, bounds.acceptX(), bounds.buttonY(), bounds.acceptWidth(),
                bounds.buttonHeight(), "Apply", bounds.acceptContains(mouseX, mouseY));
        markParts(graphics);
    }

    // Draw a host-owned texture layout while keeping rendering and pointer coordinates together
    public void renderTextured(GuiGraphics graphics, Font font, int screenWidth, int screenHeight,
                               TextureAppearance appearance, int mouseX, int mouseY){
        if(!open || graphics == null || font == null) return;
        inputFont = font;
        if(appearance == null){
            render(graphics, font, screenWidth, screenHeight, Chrome.DEFAULT, mouseX, mouseY);
            return;
        }
        TextureLayout layout = appearance.layout();
        pointerScale = Math.min(1, Math.min(Math.max(1, screenWidth - 16) / (float)appearance.panel().width(),
                Math.max(1, screenHeight - 16) / (float)appearance.panel().height()));
        pointerLeft = Math.round((screenWidth - appearance.panel().width() * pointerScale) / 2);
        pointerTop = Math.round((screenHeight - appearance.panel().height() * pointerScale) / 2);
        bounds = new Bounds(0, 0, appearance.panel().width(), appearance.panel().height(),
                layout.colorArea().width(), false, layout);
        double localX = (mouseX - pointerLeft) / pointerScale;
        double localY = (mouseY - pointerTop) / pointerScale;
        try(var layer = GuiRenderLayer.push(graphics, 1000)){
            graphics.fill(0, 0, screenWidth, screenHeight, appearance.backdrop());
            graphics.pose().pushPose();
            try{
                graphics.pose().translate(pointerLeft, pointerTop, 0);
                graphics.pose().scale(pointerScale, pointerScale, 1);
                appearance.panel().draw(graphics, 0, 0);
                textureText(graphics, font, layout.title(), appearance.title().getString(), appearance.textColor());
                Region color = layout.colorArea();
                for(int column = 0; column < color.width(); column++){
                    float saturation = column / (float)Math.max(1, color.width() - 1);
                    graphics.fillGradient(color.x() + column, color.y(), color.x() + column + 1, color.bottom(),
                            hsv(hue, saturation, 1, 0xFF), 0xFF000000);
                }
                Region strip = layout.hueBar();
                for(int row = 0; row < strip.height(); row++){
                    graphics.fill(strip.x(), strip.y() + row, strip.right(), strip.y() + row + 1,
                            hsv(row / (float)Math.max(1, strip.height() - 1), 1, 1, 0xFF));
                }
                int cursorX = color.x() + Math.round(saturation * (color.width() - 1));
                int cursorY = color.y() + Math.round((1 - value) * (color.height() - 1));
                drawOutline(graphics, cursorX - 3, cursorY - 3, 7, 7, 0xFF202020);
                drawOutline(graphics, cursorX - 2, cursorY - 2, 5, 5, appearance.cursorColor());
                drawHueCursor(graphics, strip.x(), strip.y(), strip.width(), strip.height(), appearance.cursorColor());
                Region preview = layout.preview();
                drawPreview(graphics, preview.x(), preview.y(), preview.right(), preview.bottom());
                textureText(graphics, font, layout.hexLabel(), appearance.hexLabel().getString(), appearance.textColor());
                if(!renderHexEditor(graphics, appearance.textColor(), (int)localX, (int)localY))
                    textureText(graphics, font, layout.hexField(), hex.startsWith("#") ? hex.substring(1) : hex, appearance.textColor());
                if(layout.alphaField() != null){
                    Region field = layout.alphaField();
                    textureText(graphics, font, layout.alphaLabel(), appearance.alphaLabel().getString(), appearance.textColor());
                    graphics.fill(field.x(), field.y(), field.right(), field.bottom(),
                            alphaFocused ? appearance.cursorColor() : 0xFF505050);
                    graphics.fill(field.x() + 1, field.y() + 1, field.right() - 1, field.bottom() - 1, 0xFF202020);
                    textureText(graphics, font, field, alphaText, appearance.textColor());
                }
                textureButton(graphics, appearance.cancel(), layout.cancelButton(), localX, localY);
                textureText(graphics, font, layout.cancelButton(), appearance.cancelLabel().getString(), appearance.textColor());
                textureButton(graphics, appearance.accept(), layout.acceptButton(), localX, localY);
                UiRegions.mark(graphics, "", 0, 0, appearance.panel().width(), appearance.panel().height());
                UiRegions.markText(graphics, "hex", layout.hexField().x(), layout.hexField().y(), layout.hexField().width(), layout.hexField().height(), hex);
                for(var part : java.util.Map.of("color_area", layout.colorArea(), "hue", layout.hueBar(), "preview", layout.preview(),
                        "cancel", layout.cancelButton(), "accept", layout.acceptButton()).entrySet())
                    UiRegions.mark(graphics, part.getKey(), part.getValue().x(), part.getValue().y(), part.getValue().width(), part.getValue().height());
                if(layout.alphaField() != null) UiRegions.markText(graphics, "alpha", layout.alphaField().x(), layout.alphaField().y(),
                        layout.alphaField().width(), layout.alphaField().height(), alphaText);
            }finally{ graphics.pose().popPose(); }
        }
    }

    private static void textureButton(GuiGraphics graphics, GuiTextureRegion sprite, Region region, double mouseX, double mouseY){
        sprite.draw(graphics, region.x(), region.y(), region.width(), region.height());
        if(region.contains(mouseX, mouseY)) graphics.fill(region.x() + 1, region.y() + 1,
                region.right() - 1, region.bottom() - 1, 0x22FFFFFF);
    }

    private static void textureText(GuiGraphics graphics, Font font, Region region, String text, int color){
        int width = font.width(text);
        float factor = Math.min(1, Math.min(region.width() / (float)Math.max(1, width), region.height() / (float)font.lineHeight));
        graphics.pose().pushPose();
        try{
            graphics.pose().translate(region.x() + region.width() / 2F, region.y() + (region.height() - font.lineHeight * factor) / 2, 0);
            graphics.pose().scale(factor, factor, 1);
            graphics.drawString(font, text, -width / 2, 0, color, false);
        }finally{ graphics.pose().popPose(); }
    }

    private boolean renderHexEditor(GuiGraphics graphics, int color, int mouseX, int mouseY){
        if(hexEditor == null || !hexEditor.isOpen()) return false;
        positionHexEditor();
        drawOutline(graphics, bounds.hexX(), bounds.hexY(), bounds.hexRight() - bounds.hexX(), bounds.hexBottom() - bounds.hexY(),
                hexEditor.isValid() ? color : 0xFFFF7979);
        hexEditor.setTextColor(color);
        hexEditor.render(graphics, mouseX, mouseY, 0);
        return true;
    }

    private void positionHexEditor(){
        if(hexEditor == null || inputFont == null) return;
        int width = Math.max(1, bounds.hexRight() - bounds.hexX() - 4);
        int height = Math.max(1, bounds.hexBottom() - bounds.hexY() - 2);
        float scale = Math.min(1, Math.min(height / (float)(inputFont.lineHeight + 2),
                width / (float)Math.max(1, inputFont.width("#FFFFFFFF") + 2)));
        hexEditor.setBounds(bounds.hexX() + 2, bounds.hexY() + Math.round((bounds.hexBottom() - bounds.hexY()
                - (inputFont.lineHeight + 2) * scale) / 2), width, scale);
    }

    private void beginHexEditing(){
        if(inputFont == null) return;
        int initial = currentColor();
        hexFocused = true;
        hexEditor = new InlineTextEditor(inputFont, Component.literal("Hex color (#RRGGBB or #AARRGGBB)"), hex, 9,
                text -> {
                    hex = text;
                    applyHexIfComplete();
                    hex = toHex(currentColor());
                    hexFocused = false;
                    hexEditor = null;
                }, () -> {
                    hexFocused = false;
                    hexEditor = null;
                    setColor(initial, true);
                });
        hexEditor.setDecorated(false);
        hexEditor.setFilter(text -> text.matches("#?[0-9a-fA-F]{0,8}"));
        hexEditor.setValidator(text -> text.matches("#?(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"));
        hexEditor.setResponder(text -> { hex = text; applyHexIfComplete(); });
        positionHexEditor();
    }

    // Handle a mouse press inside this modal.
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!open || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return open;
        mouseX = (mouseX - pointerLeft) / pointerScale;
        mouseY = (mouseY - pointerTop) / pointerScale;
        if(hexEditor != null && hexEditor.isOpen() && hexEditor.mouseClicked(mouseX, mouseY, button)) return true;
        if(bounds.alphaContains(mouseX, mouseY)){
            alphaFocused = true;
            replaceAlpha = true;
            hexFocused = false;
            return true;
        }
        alphaFocused = false;
        replaceAlpha = false;
        if (bounds.colorContains(mouseX, mouseY)) {
            draggingColor = true;
            updateColor(mouseX, mouseY);
            return true;
        }
        if (bounds.hueContains(mouseX, mouseY)) {
            draggingHue = true;
            updateHue(mouseY);
            return true;
        }
        if (bounds.hexContains(mouseX, mouseY)) {
            beginHexEditing();
            return true;
        }
        hexFocused = false;
        if (bounds.acceptContains(mouseX, mouseY)) {
            accept();
            return true;
        }
        if (bounds.cancelContains(mouseX, mouseY)) {
            cancel();
            return true;
        }
        return true;
    }

    // Handle a color-area drag.
    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (!open) return false;
        mouseX = (mouseX - pointerLeft) / pointerScale;
        mouseY = (mouseY - pointerTop) / pointerScale;
        if(hexEditor != null && hexEditor.isOpen()) return hexEditor.mouseDragged(mouseX, mouseY, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingColor) {
            updateColor(mouseX, mouseY);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && draggingHue) {
            updateHue(mouseY);
        }
        return true;
    }

    // Handle a modal mouse release.
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!open) return false;
        if(hexEditor != null && hexEditor.isOpen())
            hexEditor.mouseReleased((mouseX - pointerLeft) / pointerScale, (mouseY - pointerTop) / pointerScale, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            draggingColor = false;
            draggingHue = false;
        }
        return true;
    }

    // Handle the hex field and modal shortcuts.
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!open) return false;
        if(hexEditor != null && hexEditor.isOpen()) return hexEditor.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            cancel();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            accept();
            return true;
        }
        if(alphaFocused){
            if(keyCode == GLFW.GLFW_KEY_A && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0){
                replaceAlpha = true;
            }else if(keyCode == GLFW.GLFW_KEY_BACKSPACE){
                if(replaceAlpha) alphaText = "";
                else if(!alphaText.isEmpty()) alphaText = alphaText.substring(0, alphaText.length() - 1);
                replaceAlpha = false;
                applyAlphaIfComplete();
            }
            return true;
        }
        return true;
    }

    // Handle typed hex characters.
    public boolean charTyped(char character, int modifiers) {
        if(!open) return false;
        if(hexEditor != null && hexEditor.isOpen()) return hexEditor.charTyped(character, modifiers);
        if(alphaFocused){
            if(character < '0' || character > '9') return true;
            if(replaceAlpha){ alphaText = ""; replaceAlpha = false; }
            if(alphaText.length() >= 3) return true;
            alphaText += character;
            applyAlphaIfComplete();
            return true;
        }
        return true;
    }

    // Close this picker after accepting the selected color.
    public void accept() {
        if (!open) return;
        if(hexEditor != null && hexEditor.isOpen()){
            hexEditor.accept();
            if(hexEditor != null && hexEditor.isOpen()) return;
        }
        changed.accept(currentColor());
        open = false;
        accepted.run();
    }

    // Close this picker and restore its original live preview color.
    public void cancel() {
        if (!open) return;
        hexEditor = null;
        hexFocused = false;
        changed.accept(originalColor);
        open = false;
        cancelled.run();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Build the centered modal layout.
    private static Bounds layout(int screenWidth, int screenHeight) {
        return layout(screenWidth, screenHeight, false);
    }

    private static Bounds layout(int screenWidth, int screenHeight, boolean styled){
        int width = Math.min(MODAL_WIDTH, Math.max(260, screenWidth - 16));
        int height = Math.min(MODAL_HEIGHT + (styled ? 16 : 0), Math.max(220, screenHeight - 16));
        int x = Math.max(8, (screenWidth - width) / 2);
        int y = Math.max(8, (screenHeight - height) / 2);
        int colorSize = Math.min(COLOR_AREA_SIZE, Math.max(88, height - (styled ? 132 : 116)));
        return new Bounds(x, y, width, height, colorSize, styled);
    }

    // Draw the HSV saturation/value square for the active hue.
    private void drawColorArea(GuiGraphics graphics, int x, int y, int size) {
        int step = Math.max(1, (int) Math.ceil(size / (double) COLOR_AREA_STEPS));
        for (int row = 0; row < size; row += step) {
            float brightness = 1.0F - Mth.clamp((row + step * 0.5F) / size, 0.0F, 1.0F);
            for (int column = 0; column < size; column += step) {
                float saturation = Mth.clamp((column + step * 0.5F) / size, 0.0F, 1.0F);
                graphics.fill(x + column, y + row, Math.min(x + size, x + column + step),
                        Math.min(y + size, y + row + step), hsv(hue, saturation, brightness, 0xFF));
            }
        }
    }

    // Draw the hue strip.
    private static void drawHueBar(GuiGraphics graphics, int x, int y, int width, int height) {
        int step = Math.max(1, (int) Math.ceil(height / (double) HUE_BAR_STEPS));
        for (int row = 0; row < height; row += step) {
            float hue = Mth.clamp((row + step * 0.5F) / height, 0.0F, 1.0F);
            graphics.fill(x, y + row, x + width, Math.min(y + height, y + row + step), hsv(hue, 1.0F, 1.0F, 0xFF));
        }
    }

    // Draw the saturation/value selection indicator.
    private void drawColorCursor(GuiGraphics graphics, int x, int y, int size, int color) {
        int centerX = x + Math.round(saturation * Math.max(0, size - 1));
        int centerY = y + Math.round((1.0F - value) * Math.max(0, size - 1));
        drawOutline(graphics, centerX - 5, centerY - 5, 11, 11, 0xFF000000);
        drawOutline(graphics, centerX - 4, centerY - 4, 9, 9, color);
    }

    // Draw the hue selection indicator.
    private void drawHueCursor(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        int markerY = y + Math.round(hue * Math.max(0, height - 1));
        drawOutline(graphics, x - 2, markerY - 2, width + 4, 5, 0xFF000000);
        drawOutline(graphics, x - 1, markerY - 1, width + 2, 3, color);
    }

    // Draw one picker action button.
    private static void drawButton(GuiGraphics graphics, Font font, int x, int y, int width, String label,
                                   boolean hovered, Chrome style, boolean accent) {
        int border = accent ? style.accent() : style.border();
        int fill = hovered ? style.hovered() : style.raised();
        graphics.fill(x, y, x + width, y + 18, border);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 17, fill);
        graphics.drawCenteredString(font, label, x + width / 2, y + 5,
                accent ? style.actionText() : style.primary());
    }

    // Update saturation and value from a color-area position.
    private void updateColor(double mouseX, double mouseY) {
        saturation = Mth.clamp((float) ((mouseX - bounds.colorX()) / Math.max(1, bounds.colorSize() - 1)),
                0.0F, 1.0F);
        value = 1.0F - Mth.clamp((float) ((mouseY - bounds.colorY())
                / Math.max(1, bounds.colorSize() - 1)), 0.0F, 1.0F);
        updateLiveColor();
    }

    // Update hue from a hue-bar position.
    private void updateHue(double mouseY) {
        hue = Mth.clamp((float) ((mouseY - bounds.hueY()) / Math.max(1, bounds.hueHeight() - 1)),
                0.0F, 1.0F);
        updateLiveColor();
    }

    // Update the live callback and normalized hex value.
    private void updateLiveColor() {
        int color = currentColor();
        hex = toHex(color);
        alphaText = Integer.toString(alpha);
        changed.accept(color);
    }

    // Clamp a completed alpha entry without changing the selected hue or RGB channels
    private void applyAlphaIfComplete(){
        if(alphaText.isEmpty()) return;
        alpha = Mth.clamp(Integer.parseInt(alphaText), 0, 255);
        updateLiveColor();
    }

    // Show transparency over a checkerboard instead of the modal background
    private void drawPreview(GuiGraphics graphics, int x, int y, int right, int bottom){
        for(int py = y; py < bottom; py += 4){
            for(int px = x; px < right; px += 4){
                int col = ((px - x) / 4 + (py - y) / 4) % 2 == 0 ? 0xFFAAAAAA : 0xFF666666;
                graphics.fill(px, py, Math.min(right, px + 4), Math.min(bottom, py + 4), col);
            }
        }
        graphics.fill(x, y, right, bottom, currentColor());
    }

    // Apply a complete six or eight digit hex field.
    private void applyHexIfComplete() {
        String raw = hex.startsWith("#") ? hex.substring(1) : hex;
        if (raw.length() != 6 && raw.length() != 8) return;
        try {
            long value = Long.parseLong(raw, 16);
            int color = raw.length() == 6 ? 0xFF000000 | (int) value : (int) value;
            String draft = hex;
            setColor(color, true);
            hex = draft;
        } catch (NumberFormatException ignored) {
        }
    }

    // Apply an ARGB color to the HSV state.
    private void setColor(int color, boolean notify) {
        alpha = color >>> 24 & 0xFF;
        alphaText = Integer.toString(alpha);
        float[] hsv = rgbToHsv(color);
        hue = hsv[0];
        saturation = hsv[1];
        value = hsv[2];
        hex = toHex(color);
        if (notify) changed.accept(color);
    }

    // Get the current ARGB color.
    private int currentColor() {
        return hsv(hue, saturation, value, alpha);
    }

    // Convert HSV components to an ARGB color.
    private static int hsv(float hue, float saturation, float value, int alpha) {
        float h = Mth.clamp(hue, 0.0F, 1.0F) * 6.0F;
        float s = Mth.clamp(saturation, 0.0F, 1.0F);
        float v = Mth.clamp(value, 0.0F, 1.0F);
        int sector = (int) Math.floor(h) % 6;
        float fraction = h - (float) Math.floor(h);
        float p = v * (1.0F - s);
        float q = v * (1.0F - fraction * s);
        float t = v * (1.0F - (1.0F - fraction) * s);
        float red = switch (sector) {
            case 0 -> v;
            case 1 -> q;
            case 2 -> p;
            case 3 -> p;
            case 4 -> t;
            default -> v;
        };
        float green = switch (sector) {
            case 0 -> t;
            case 1 -> v;
            case 2 -> v;
            case 3 -> q;
            case 4 -> p;
            default -> p;
        };
        float blue = switch (sector) {
            case 0 -> p;
            case 1 -> p;
            case 2 -> t;
            case 3 -> v;
            case 4 -> v;
            default -> q;
        };
        return Mth.clamp(alpha, 0, 0xFF) << 24 | Math.round(red * 255.0F) << 16
                | Math.round(green * 255.0F) << 8 | Math.round(blue * 255.0F);
    }

    // Convert an ARGB color into HSV components.
    private static float[] rgbToHsv(int color) {
        float red = (color >>> 16 & 0xFF) / 255.0F;
        float green = (color >>> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        float maximum = Math.max(red, Math.max(green, blue));
        float minimum = Math.min(red, Math.min(green, blue));
        float delta = maximum - minimum;
        float hue = 0.0F;
        if (delta > 0.00001F) {
            if (maximum == red) hue = ((green - blue) / delta + 6.0F) % 6.0F;
            else if (maximum == green) hue = (blue - red) / delta + 2.0F;
            else hue = (red - green) / delta + 4.0F;
            hue /= 6.0F;
        }
        float saturation = maximum <= 0.00001F ? 0.0F : delta / maximum;
        return new float[]{hue, saturation, maximum};
    }

    // Format an ARGB color in the theme JSON's supported hex notation.
    private static String toHex(int color) {
        int alpha = color >>> 24 & 0xFF;
        return alpha == 0xFF ? String.format("#%06X", color & 0x00FFFFFF)
                : String.format("#%08X", color);
    }

    // Draw a one-pixel outline.
    private static void drawOutline(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0) return;
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y + 1, x + 1, y + height - 1, color);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    // Pixel coordinates within a texture panel, shared by painting and interaction
    public record Region(int x, int y, int width, int height){
        public Region{
            if(x < 0 || y < 0 || width <= 0 || height <= 0) throw new IllegalArgumentException("Picker regions must have positive bounds");
        }
        public int right(){ return x + width; }
        public int bottom(){ return y + height; }
        public boolean contains(double px, double py){ return px >= x && px < right() && py >= y && py < bottom(); }
    }

    public record TextureLayout(Region title, Region colorArea, Region hueBar, Region hexLabel, Region hexField,
                                Region preview, Region cancelButton, Region acceptButton, Region alphaLabel, Region alphaField){
        // Preserve layouts created before optional alpha fields were available
        public TextureLayout(Region title, Region colorArea, Region hueBar, Region hexLabel, Region hexField,
                             Region preview, Region cancelButton, Region acceptButton){
            this(title, colorArea, hueBar, hexLabel, hexField, preview, cancelButton, acceptButton, null, null);
        }

        public TextureLayout{
            for(Region region : java.util.List.of(title, colorArea, hueBar, hexLabel, hexField, preview, cancelButton, acceptButton)){
                java.util.Objects.requireNonNull(region);
            }
            if(colorArea.width() != colorArea.height()) throw new IllegalArgumentException("The picker color area must be square");
            if((alphaLabel == null) != (alphaField == null)) throw new IllegalArgumentException("Alpha requires both a label and a field");
        }
    }

    // Texture resources and text belong to the consuming mod, independently of the picker logic
    public record TextureAppearance(GuiTextureRegion panel, GuiTextureRegion cancel, GuiTextureRegion accept,
                                    TextureLayout layout, Component title, Component hexLabel, Component cancelLabel,
                                    int backdrop, int textColor, int cursorColor, Component alphaLabel){
        // Let live-preview tools keep the scene visible while reusing the same picker artwork
        public TextureAppearance withBackdrop(int color){
            return new TextureAppearance(panel, cancel, accept, layout, title, hexLabel, cancelLabel,
                    color, textColor, cursorColor, alphaLabel);
        }

        // Retain the existing host appearance constructor
        public TextureAppearance(GuiTextureRegion panel, GuiTextureRegion cancel, GuiTextureRegion accept,
                                 TextureLayout layout, Component title, Component hexLabel, Component cancelLabel,
                                 int backdrop, int textColor, int cursorColor){
            this(panel, cancel, accept, layout, title, hexLabel, cancelLabel, backdrop, textColor, cursorColor,
                    Component.literal("Alpha (0-255)"));
        }

        public TextureAppearance{
            java.util.Objects.requireNonNull(panel);
            java.util.Objects.requireNonNull(cancel);
            java.util.Objects.requireNonNull(accept);
            java.util.Objects.requireNonNull(layout);
            java.util.Objects.requireNonNull(title);
            java.util.Objects.requireNonNull(hexLabel);
            java.util.Objects.requireNonNull(cancelLabel);
            java.util.Objects.requireNonNull(alphaLabel);
            var regions = new java.util.ArrayList<>(java.util.List.of(layout.title(), layout.colorArea(), layout.hueBar(), layout.hexLabel(),
                    layout.hexField(), layout.preview(), layout.cancelButton(), layout.acceptButton()));
            if(layout.alphaField() != null){ regions.add(layout.alphaLabel()); regions.add(layout.alphaField()); }
            for(Region region : regions){
                if(region.right() > panel.width() || region.bottom() > panel.height()){
                    throw new IllegalArgumentException("Picker regions must fit inside the texture panel");
                }
            }
        }
    }

    // Theme-neutral modal colors supplied by the host screen.
    public record Chrome(int backdrop, int panel, int title, int raised, int hovered, int border,
                         int primary, int secondary, int accent, int actionText) {
        public static final Chrome DEFAULT = new Chrome(0xA8000000, 0xFF1C242B, 0xFF252F38,
                0xFF303B45, 0xFF43505C, 0xFF68747D, 0xFFF2F5F7, 0xFFC1CBD3, 0xFF5DA7D9,
                0xFFFFFFFF);
    }

    @FunctionalInterface
    public interface PanelRenderer{
        void draw(GuiGraphics graphics, int x, int y, int width, int height);
    }

    @FunctionalInterface
    public interface ButtonRenderer{
        void draw(GuiGraphics graphics, Font font, int x, int y, int width, int height, String label, boolean hovered);
    }

    @FunctionalInterface
    public interface FieldRenderer{
        void draw(GuiGraphics graphics, int x, int y, int width, int height, boolean focused);
    }

    // Let the host own theme rendering without exposing host implementation classes.
    public record Appearance(PanelRenderer panel, ButtonRenderer button, FieldRenderer field,
                             int backdrop, int titleColor, int valueColor, int labelColor,
                             int borderColor, int cursorColor){
        public Appearance{
            java.util.Objects.requireNonNull(panel);
            java.util.Objects.requireNonNull(button);
            java.util.Objects.requireNonNull(field);
        }
    }

    // Store the computed picker hit regions.
    private record Bounds(int x, int y, int width, int height, int colorSize, boolean styled, TextureLayout texture) {
        private Bounds(int x, int y, int width, int height, int colorSize, boolean styled){
            this(x, y, width, height, colorSize, styled, null);
        }
        private static final Bounds EMPTY = new Bounds(0, 0, 0, 0, 0, false);

        private int right() {
            return x + width;
        }

        private int bottom() {
            return y + height;
        }

        private int colorX() {
            if(texture != null) return x + texture.colorArea().x();
            return styled ? x + (width - colorSize - 10 - HUE_BAR_WIDTH) / 2 : x + 14;
        }

        private int colorY() {
            if(texture != null) return y + texture.colorArea().y();
            return y + 34;
        }

        private int hueX() {
            if(texture != null) return x + texture.hueBar().x();
            return colorX() + colorSize + 10;
        }

        private int hueWidth() {
            if(texture != null) return texture.hueBar().width();
            return HUE_BAR_WIDTH;
        }

        private int hueY(){ return texture == null ? colorY() : y + texture.hueBar().y(); }
        private int hueHeight(){ return texture == null ? colorSize : texture.hueBar().height(); }

        private int hexLabelX() {
            return x + (styled ? 12 : 14);
        }

        private int hexX() {
            if(texture != null) return x + texture.hexField().x();
            return x + 38;
        }

        private int hexY() {
            if(texture != null) return y + texture.hexField().y();
            return colorY() + colorSize + 12;
        }

        private int hexRight() {
            if(texture != null) return x + texture.hexField().right();
            return x + width - 68;
        }

        private int hexBottom() {
            if(texture != null) return y + texture.hexField().bottom();
            return hexY() + (styled ? 20 : 18);
        }

        // Place alpha input beneath hex unless the host supplies its own regions
        private Region alphaField(){
            if(texture != null) return texture.alphaField();
            return new Region(x + 112, hexBottom() + 4, hexRight() - x - 112, 18);
        }

        // Keep the alpha range visible beside its numeric field
        private Region alphaLabel(){
            if(texture != null) return texture.alphaLabel();
            return new Region(hexLabelX(), hexBottom() + 4, 90, 18);
        }

        // Match alpha hit testing to the same scaled field used for painting
        private boolean alphaContains(double mouseX, double mouseY){
            Region field = alphaField();
            return field != null && field.contains(mouseX - (texture == null ? 0 : x), mouseY - (texture == null ? 0 : y));
        }

        private int previewX() {
            return hexRight() + 8;
        }

        private int previewRight() {
            return x + width - (styled ? 10 : 14);
        }

        private int buttonY() {
            return y + height - (styled ? 32 : 28);
        }

        private int buttonWidth() {
            return 76;
        }

        private int buttonHeight(){ return styled ? 20 : 18; }

        private int cancelWidth(){ return styled ? 62 : buttonWidth(); }

        private int acceptWidth(){ return styled ? 64 : buttonWidth(); }

        private int acceptX() {
            return x + width - (styled ? 10 : 14) - acceptWidth();
        }

        private int cancelX() {
            return acceptX() - cancelWidth() - (styled ? 6 : 8);
        }

        private boolean colorContains(double mouseX, double mouseY) {
            return mouseX >= colorX() && mouseX < colorX() + colorSize
                    && mouseY >= colorY() && mouseY < colorY() + colorSize;
        }

        private boolean hueContains(double mouseX, double mouseY) {
            return mouseX >= hueX() && mouseX < hueX() + hueWidth()
                    && mouseY >= hueY() && mouseY < hueY() + hueHeight();
        }

        private boolean hexContains(double mouseX, double mouseY) {
            return mouseX >= hexX() && mouseX < hexRight() && mouseY >= hexY() && mouseY < hexBottom();
        }

        private boolean acceptContains(double mouseX, double mouseY) {
            if(texture != null) return texture.acceptButton().contains(mouseX - x, mouseY - y);
            return mouseX >= acceptX() && mouseX < acceptX() + acceptWidth()
                    && mouseY >= buttonY() && mouseY < buttonY() + buttonHeight();
        }

        private boolean cancelContains(double mouseX, double mouseY) {
            if(texture != null) return texture.cancelButton().contains(mouseX - x, mouseY - y);
            return mouseX >= cancelX() && mouseX < cancelX() + cancelWidth()
                    && mouseY >= buttonY() && mouseY < buttonY() + buttonHeight();
        }
    }
}
