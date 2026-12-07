package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialColors;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import com.rieno.gadgetsandgizmos.lib.client.ui.InlineTextArea;
import com.rieno.gadgetsandgizmos.lib.client.ui.MarkdownText;
import net.minecraft.util.FormattedCharSequence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

// Shared spotlight, outline and bubble painting for playback and authoring tools.
public final class TutorialOverlay{
    public static final GuidedTutorial.Overlay DEFAULTS = new GuidedTutorial.Overlay("#000000", 0.62, "#C6873F", 2, 3, true,
            "#11181B", "#59666B", "#E8E0CD", "#C6873F", "#C7C0B2", true);
    private TutorialOverlay(){}

    // Fully resolved colors and sizes for one step
    public record Style(int dim, int highlight, int thickness, int padding, boolean pulse, int panel, int border, int text, int title, int muted){
        public static Style of(GuidedTutorial tutorial, GuidedTutorial.Step step){
            return of(DEFAULTS.merge(tutorial.overlay()).merge(step == null ? null : step.overlay()));
        }
        public static Style of(GuidedTutorial.Overlay overlay){
            var res = DEFAULTS.merge(overlay);
            int alpha = res.dim() ? (int)Math.round(Math.clamp(res.dimOpacity(), 0, 1)*255) : 0;
            return new Style((alpha << 24) | (TutorialColors.parse(res.dimColor()) & 0xFFFFFF), TutorialColors.parse(res.highlightColor()),
                    res.highlightThickness(), res.highlightPadding(), res.highlightPulse(), TutorialColors.parse(res.panelColor()),
                    TutorialColors.parse(res.borderColor()), TutorialColors.parse(res.textColor()), TutorialColors.parse(res.titleColor()),
                    TutorialColors.parse(res.mutedColor()));
        }
        public int highlight(GuidedTutorial.Highlight entry){ return entry.color() == null ? highlight : TutorialColors.parse(entry.color()); }
        public int padding(GuidedTutorial.Highlight entry){ return entry.padding() == null ? padding : entry.padding(); }
    }

    // One highlight resolved to screen pixels with its padding applied
    public record Focus(GuidedTutorial.Highlight highlight, TutorialRegion region){}

    public static List<Focus> focus(GuidedTutorial.Step step, Style style, java.util.Map<String, TutorialRegion> targets, int width, int height){
        var res = new ArrayList<Focus>();
        for(var entry : step.highlights()){
            var region = TutorialTargets.resolve(targets, entry, width, height);
            if(region != null) res.add(new Focus(entry, region.inflate(style.padding(entry)).clip(width, height)));
        }
        return res;
    }

    // Dim everything except the spotlight regions, merging overlapping cutouts per horizontal band
    public static void dim(GuiGraphics graphics, int width, int height, List<TutorialRegion> holes, int argb){
        if((argb >>> 24) == 0) return;
        var visible = holes.stream().map(val -> val.clip(width, height)).filter(val -> !val.empty()).toList();
        if(visible.isEmpty()){ graphics.fill(0, 0, width, height, argb); return; }
        var edges = new TreeSet<Integer>();
        edges.add(0); edges.add(height);
        visible.forEach(val -> { edges.add(val.y()); edges.add(val.bottom()); });
        Integer top = null;
        for(int edge : edges){
            if(top != null && edge > top){
                int y0 = top, y1 = edge;
                var spans = visible.stream().filter(val -> val.y() < y1 && val.bottom() > y0)
                        .sorted(Comparator.comparingInt(TutorialRegion::x)).toList();
                int x = 0;
                for(var span : spans){
                    if(span.x() > x) graphics.fill(x, y0, span.x(), y1, argb);
                    x = Math.max(x, span.right());
                }
                if(x < width) graphics.fill(x, y0, width, y1, argb);
            }
            top = edge;
        }
    }
    public static void outline(GuiGraphics graphics, TutorialRegion region, int argb, int thickness){
        if(thickness <= 0 || region.empty()) return;
        int x = region.x(), y = region.y(), r = region.right(), b = region.bottom();
        graphics.fill(x, y, r, y + thickness, argb); graphics.fill(x, b - thickness, r, b, argb);
        graphics.fill(x, y, x + thickness, b, argb); graphics.fill(r - thickness, y, r, b, argb);
    }
    // Gently fade outline alpha so the focus stays visible without hiding the target
    public static int pulse(int argb, boolean enabled){
        if(!enabled) return argb;
        double wave = 0.72 + 0.28*Math.sin(Util.getMillis()/260.0);
        int alpha = (int)Math.round((argb >>> 24)*wave);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
    public static void paint(GuiGraphics graphics, int width, int height, Style style, List<Focus> focus){
        dim(graphics, width, height, focus.stream().filter(val -> val.highlight().spotlight()).map(Focus::region).toList(), style.dim());
        for(var entry : focus){
            if(entry.highlight().outlined()) outline(graphics, entry.region(), pulse(style.highlight(entry.highlight()), style.pulse()), style.thickness());
        }
    }

    // Place a bubble beside the focused area, falling back to its fixed position when no side fits
    public static TutorialRegion place(GuidedTutorial.Bubble bubble, TutorialRegion anchor, int bubbleWidth, int bubbleHeight, int width, int height){
        int margin = 6;
        int fixedX = (int)Math.round(bubble.x()*width - bubbleWidth/2.0), fixedY = (int)Math.round(bubble.y()*height - bubbleHeight/2.0);
        var fixed = fit(fixedX, fixedY, bubbleWidth, bubbleHeight, width, height);
        if(bubble.side().equals("fixed") || anchor == null || anchor.empty()) return fixed;
        var sides = bubble.side().equals("auto") ? List.of("below", "above", "right", "left") : List.of(bubble.side());
        for(String side : sides){
            int x = switch(side){
                case "right" -> anchor.right() + margin;
                case "left" -> anchor.x() - margin - bubbleWidth;
                default -> anchor.x() + anchor.width()/2 - bubbleWidth/2;
            };
            int y = switch(side){
                case "below" -> anchor.bottom() + margin;
                case "above" -> anchor.y() - margin - bubbleHeight;
                default -> anchor.y() + anchor.height()/2 - bubbleHeight/2;
            };
            boolean fits = switch(side){
                case "below" -> y + bubbleHeight <= height - 2;
                case "above" -> y >= 2;
                case "right" -> x + bubbleWidth <= width - 2;
                default -> x >= 2;
            };
            if(fits || !bubble.side().equals("auto")) return fit(x, y, bubbleWidth, bubbleHeight, width, height);
        }
        // Nothing fits beside a large target, so use the roomiest edge to cover as little of it as possible
        int below = height - anchor.bottom(), above = anchor.y(), right = width - anchor.right(), left = anchor.x();
        int best = Math.max(Math.max(below, above), Math.max(right, left));
        if(best == below) return fit(anchor.x() + anchor.width()/2 - bubbleWidth/2, height, bubbleWidth, bubbleHeight, width, height);
        if(best == above) return fit(anchor.x() + anchor.width()/2 - bubbleWidth/2, 0, bubbleWidth, bubbleHeight, width, height);
        if(best == right) return fit(width, anchor.y() + anchor.height()/2 - bubbleHeight/2, bubbleWidth, bubbleHeight, width, height);
        return fit(0, anchor.y() + anchor.height()/2 - bubbleHeight/2, bubbleWidth, bubbleHeight, width, height);
    }
    public static int bubbleWidth(GuidedTutorial.Bubble bubble, int width){
        return Math.max(1, Math.min(bubble.widthInGui(), width - 4));
    }
    // Reserve the hint row so completing an action never changes the authored bubble size.
    public static int bubbleHeight(GuidedTutorial.Bubble bubble, int lineCount, int height){
        Integer authored = bubble.heightInGui();
        int requested = authored == null ? 70 + Math.max(1, lineCount)*BUBBLE_LINE : authored;
        return Math.clamp(requested, 80, Math.max(80, height - 4));
    }
    public static void panel(GuiGraphics graphics, TutorialRegion region, Style style){
        graphics.fill(region.x(), region.y(), region.right(), region.bottom(), style.border());
        graphics.fill(region.x() + 1, region.y() + 1, region.right() - 1, region.bottom() - 1, style.panel());
    }
    // Plain source wrapping for inline Markdown editing and existing callers
    public static List<String> lines(Font font, String text, int width){
        return InlineTextArea.wrapText(font, text, Math.max(20, width));
    }

    // Where every part of a bubble sits, shared by playback and authoring so both draw the same bubble
    public record BubbleLayout(TutorialRegion bubble, TutorialRegion title, TutorialRegion body, List<String> lines,
                               int shownLines, int hintY, int buttonY, int buttonWidth, List<MarkdownText.Line> formattedLines){
        public BubbleLayout{ lines = List.copyOf(lines); formattedLines = List.copyOf(formattedLines); }
        // Preserve the constructor used by consumers that supply plain lines themselves.
        public BubbleLayout(TutorialRegion bubble, TutorialRegion title, TutorialRegion body, List<String> lines,
                            int shownLines, int hintY, int buttonY, int buttonWidth){
            this(bubble, title, body, lines, shownLines, hintY, buttonY, buttonWidth, plainLines(lines));
        }
        public int maxScroll(){ return Math.max(0, lines.size() - shownLines); }
    }
    public record BubbleButtons(TutorialRegion back, TutorialRegion skip, TutorialRegion next){}
    public static final int BUBBLE_LINE = 10;

    // Size the bubble to its text, or to the authored height; left and top override placement when at least zero
    public static BubbleLayout layoutBubble(Font font, GuidedTutorial.Step step, TutorialRegion anchor, String counter, boolean hint,
                                            int width, int height, int left, int top){
        return layoutBubble(font, step, anchor, counter, hint, width, height, left, top, null, null);
    }
    // Player size overrides affect this playback only; authored tutorial data is retained.
    public static BubbleLayout layoutBubble(Font font, GuidedTutorial.Step step, TutorialRegion anchor, String counter, boolean hint,
                                            int width, int height, int left, int top, Integer guiWidth, Integer guiHeight){
        return layoutBubble(font, step, anchor, counter, hint, width, height, left, top, guiWidth, guiHeight, false);
    }
    // Source editors use literal Markdown and its own wrapping; playback and preview use formatted text.
    public static BubbleLayout layoutBubble(Font font, GuidedTutorial.Step step, TutorialRegion anchor, String counter, boolean hint,
                                            int width, int height, int left, int top, Integer guiWidth, Integer guiHeight, boolean sourceText){
        var bubble = guiWidth == null ? step.bubble() : step.bubble().withGuiSize(guiWidth, guiHeight);
        int bw = bubbleWidth(bubble, width);
        var formatted = sourceText ? plainLines(lines(font, step.body(), bw - 20)) : MarkdownText.layout(font, step.body(), bw - 20);
        var lines = formatted.stream().map(MarkdownText.Line::plainText).toList();
        int chrome = 70, bh = bubbleHeight(bubble, lines.size(), height);
        int shown = Math.max(1, (bh - chrome)/BUBBLE_LINE);
        var region = left >= 0 ? new TutorialRegion(Math.clamp(left, 2, Math.max(2, width - bw - 2)), Math.clamp(top, 2, Math.max(2, height - bh - 2)), bw, bh)
                : place(bubble, anchor, bw, bh, width, height);
        int x = region.x(), y = region.y();
        var title = new TutorialRegion(x + 9, y + 7, Math.max(10, bw - 24 - font.width(counter)), font.lineHeight);
        var body = new TutorialRegion(x + 9, y + 26, bw - 18, shown*BUBBLE_LINE);
        return new BubbleLayout(region, title, body, lines, shown, y + 30 + shown*BUBBLE_LINE, region.bottom() - 22, Math.max(44, (bw - 32)/3), formatted);
    }

    public static boolean resizeHandle(TutorialRegion bubble, double x, double y){
        return bubble != null && x >= bubble.right() - 8 && x < bubble.right() && y >= bubble.bottom() - 8 && y < bubble.bottom();
    }
    public static void resizeGrip(GuiGraphics graphics, TutorialRegion bubble, Style style, int mouseX, int mouseY, boolean resizing){
        int color = resizing || resizeHandle(bubble, mouseX, mouseY) ? style.text() : style.muted();
        for(int idx = 0; idx < 3; idx++){
            int x = bubble.right() - 3 - idx*2, y = bubble.bottom() - 3;
            graphics.fill(x, y, x + 1, y + 1, color);
            if(idx > 0) graphics.fill(bubble.right() - 3, y - idx*2, bubble.right() - 2, y - idx*2 + 1, color);
        }
    }

    // Draw the bubble frame, counter, progress, title, body and hint; title and body can be left to an inline editor
    public static void drawBubble(GuiGraphics graphics, Font font, BubbleLayout layout, Style style, String title, String counter,
                                  double progress, int scroll, String hint, boolean hintAccent, boolean drawTitle, boolean drawBody){
        var bubble = layout.bubble();
        int x = bubble.x(), y = bubble.y(), bw = bubble.width();
        panel(graphics, bubble, style);
        graphics.drawString(font, counter, x + bw - 8 - font.width(counter), y + 7, style.muted(), false);
        if(drawTitle){
            var heading = MarkdownText.layout(font, title, layout.title().width()).getFirst();
            graphics.drawString(font, heading.text(), layout.title().x(), layout.title().y(), style.title(), false);
        }
        int barWidth = bw - 18;
        graphics.fill(x + 9, y + 19, x + 9 + barWidth, y + 20, style.border());
        graphics.fill(x + 9, y + 19, x + 9 + (int)Math.round(barWidth*Math.clamp(progress, 0, 1)), y + 20, style.title());
        if(drawBody){
            int start = Math.clamp(scroll, 0, layout.maxScroll());
            graphics.enableScissor(layout.body().x(), layout.body().y(), layout.body().right(), layout.body().bottom());
            try{
                for(int idx = 0; idx < layout.shownLines() && start + idx < layout.formattedLines().size(); idx++){
                    var line = layout.formattedLines().get(start + idx);
                    graphics.drawString(font, line.text(), layout.body().x() + line.indent(), layout.body().y() + idx*BUBBLE_LINE, style.text(), false);
                }
                if(layout.maxScroll() > 0) graphics.drawString(font, start < layout.maxScroll() ? "v" : "^", x + bw - 12, layout.body().y() + (layout.shownLines() - 1)*BUBBLE_LINE, style.muted(), false);
            }finally{ graphics.disableScissor(); }
        }
        if(hint != null && !hint.isEmpty()) graphics.drawString(font, font.plainSubstrByWidth(hint, bw - 18), x + 9, layout.hintY(), hintAccent ? style.title() : style.muted(), false);
    }

    // Back, Skip and Next or Finish in their playback positions
    public static BubbleButtons drawButtons(GuiGraphics graphics, Font font, BubbleLayout layout, Style style, boolean back, String next,
                                            boolean nextEnabled, int mouseX, int mouseY){
        var bubble = layout.bubble();
        int bw = layout.buttonWidth(), y = layout.buttonY(), x = bubble.x() + 9;
        var backRegion = back ? button(graphics, font, "Back", x, y, bw, true, new TutorialRegion(x, y, bw, 16).contains(mouseX, mouseY), style) : null;
        int skipX = x + (back ? bw + 6 : 0);
        var skipRegion = button(graphics, font, "Skip", skipX, y, bw, true, new TutorialRegion(skipX, y, bw, 16).contains(mouseX, mouseY), style);
        int nextX = bubble.right() - 9 - bw;
        var nextRegion = next == null ? null : button(graphics, font, next, nextX, y, bw, nextEnabled, new TutorialRegion(nextX, y, bw, 16).contains(mouseX, mouseY), style);
        return new BubbleButtons(backRegion, skipRegion, nextRegion);
    }
    // Draw a flat action button and return its region for hit testing
    public static TutorialRegion button(GuiGraphics graphics, Font font, String label, int x, int y, int width, boolean enabled,
                                        boolean hovered, Style style){
        var region = new TutorialRegion(x, y, width, 16);
        graphics.fill(x, y, x + width, y + 16, enabled && hovered ? style.title() : style.border());
        graphics.fill(x + 1, y + 1, x + width - 1, y + 15, enabled && hovered ? mix(style.panel(), style.title()) : style.panel());
        graphics.drawCenteredString(font, label, x + width/2, y + 4, enabled ? style.text() : style.border());
        return region;
    }
    private static List<MarkdownText.Line> plainLines(List<String> lines){
        return lines.stream().map(line -> new MarkdownText.Line(FormattedCharSequence.forward(line, net.minecraft.network.chat.Style.EMPTY), 0)).toList();
    }
    private static int mix(int a, int b){
        int r = (((a >> 16) & 0xFF)*3 + ((b >> 16) & 0xFF))/4, g = (((a >> 8) & 0xFF)*3 + ((b >> 8) & 0xFF))/4, bl = ((a & 0xFF)*3 + (b & 0xFF))/4;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
    private static TutorialRegion fit(int x, int y, int w, int h, int width, int height){
        return new TutorialRegion(Math.clamp(x, 2, Math.max(2, width - w - 2)), Math.clamp(y, 2, Math.max(2, height - h - 2)), w, h);
    }
}
