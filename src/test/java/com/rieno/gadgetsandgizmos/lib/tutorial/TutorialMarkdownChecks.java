package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialOverlay;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import com.rieno.gadgetsandgizmos.lib.client.ui.MarkdownText;
import com.rieno.gadgetsandgizmos.lib.client.ui.InlineTextArea;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

public final class TutorialMarkdownChecks{
    private static int checks;
    private TutorialMarkdownChecks(){}
    public static void main(String[] args){ run(); }
    public static void run(){
        var blocks = MarkdownText.blocks("# Heading\n\n**Bold _both_** and ~~removed~~ and `a  b` and [Docs](https://example.com).\n\n- First\n  - Nested\n- [x] Done\n\n3. Third\n4. Fourth\n\n> Quoted\n\n```lua\n  print(1)\n  print(2)\n```\n\n| Name | Value |\n| --- | --- |\n| Test | **Two** |\n\n![Diagram](https://example.com/image.png)");
        check(styled(blocks, "Heading", Style::isBold), "Headings render as styled text");
        check(styled(blocks, "Bold", Style::isBold), "Bold formatting is retained");
        check(styled(blocks, "both", style -> style.isBold() && style.isItalic()), "Nested inline styles combine");
        check(styled(blocks, "removed", Style::isStrikethrough), "Strikethrough uses the bundled GFM extension");
        check(styled(blocks, "a  b", style -> style.getFont().getPath().equals("uniform")), "Inline code keeps spacing and its code font");
        check(styled(blocks, "Docs", style -> style.isUnderlined() && style.getClickEvent() == null), "External links render labels without navigation actions");
        check(blocks.stream().anyMatch(block -> block.text().getString().contains("Nested") && block.indent() > 0), "Nested lists retain indentation");
        check(blocks.stream().anyMatch(block -> block.text().getString().contains("[x] Done")), "Task lists show their checked state");
        check(blocks.stream().anyMatch(block -> block.text().getString().startsWith("3. Third")), "Ordered lists preserve their starting number");
        check(blocks.stream().anyMatch(block -> block.text().getString().startsWith("> Quoted")), "Block quotes are distinct from paragraphs");
        check(blocks.stream().anyMatch(block -> block.text().getString().equals("  print(1)")), "Fenced code preserves leading whitespace");
        check(blocks.stream().anyMatch(block -> block.text().getString().equals("Test | Two")), "Tables retain cell text and formatting");
        check(blocks.stream().anyMatch(block -> block.text().getString().equals("[Diagram]")), "Images use alternative text without fetching assets");
        check(MarkdownText.blocks("Escaped \\*literal\\* and **unfinished").getFirst().text().getString().equals("Escaped *literal* and **unfinished"), "Escaped and unfinished Markdown remain readable");
        var html = MarkdownText.blocks("<b>raw HTML</b><img src=\"https://example.com/tracker.png\">\n\nVisible");
        check(html.stream().anyMatch(block -> block.text().getString().contains("<b>raw HTML</b>")), "Raw HTML is escaped and displayed literally");
        check(!styled(html, "raw HTML", Style::isBold), "HTML tags cannot inject formatting into bubbles");
        var resources = MarkdownText.blocks("![Local](file:///secret.png) ![Data](data:image/png;base64,AA) ![Remote](https://example.com/tracker.png) [Run](javascript:alert(1))");
        check(resources.stream().noneMatch(block -> block.text().getString().contains("secret.png") || block.text().getString().contains("tracker.png")), "Image source locations never become render resources");
        check(styled(resources, "Run", style -> style.getClickEvent() == null), "URL schemes cannot introduce executable or external navigation actions");
        var parsed = MarkdownText.parse("**Bold words** and plain text");
        check(MarkdownText.parse("**Bold words** and plain text") == parsed, "Unchanged content reuses its parsed document");
        var font = new TestFont();
        listLayout(font);
        authoredStructure(font);
        var wide = MarkdownText.layout(font, "**Bold words** and plain text", 120);
        var narrow = MarkdownText.layout(font, "**Bold words** and plain text", 60);
        check(narrow.size() > wide.size(), "Resizing reflows formatted glyphs");
        check(MarkdownText.parse(parsed.source()) == parsed && MarkdownText.layout(font, parsed, 120) == wide, "Width changes reuse the parsed document");
        check(MarkdownText.parse("Changed **step**") != parsed, "New step content receives a new parsed document");
        var exposed = parsed.blocks();
        ((net.minecraft.network.chat.MutableComponent)exposed.getFirst().text()).append("changed");
        check(!parsed.blocks().getFirst().text().getString().contains("changed"), "API consumers cannot mutate cached parsed content");
        ((net.minecraft.network.chat.MutableComponent)exposed.getFirst().text().getSiblings().getFirst()).append("siblingchanged");
        check(!parsed.blocks().getFirst().text().getString().contains("siblingchanged"), "Nested component edits cannot mutate cached parsed content");
        check(narrow.stream().allMatch(line -> font.width(line.text()) + line.indent() <= 60), "Wrapped styled lines stay within their available width");
        check(MarkdownText.layout(font, "**Bold words** and plain text", 120) == wide, "Repeated frames reuse cached formatted layouts");
        var step = new GuidedTutorial.Step("markdown", "**Title**", "**Bold** and *italic*", "free", "button", List.of(),
                new GuidedTutorial.Bubble("fixed", null, null, null).withGuiSize(200, null), null, null, null, List.of(), List.of());
        var rendered = TutorialOverlay.layoutBubble(font, step, null, "1/1", false, 640, 480, -1, -1);
        var source = TutorialOverlay.layoutBubble(font, step, null, "1/1", false, 640, 480, -1, -1, null, null, true);
        check(String.join(" ", rendered.lines()).equals("Bold and italic"), "Bubble playback uses formatted content");
        check(String.join(" ", source.lines()).contains("**Bold**"), "Inline source editing retains Markdown markers");
        var longStep = new GuidedTutorial.Step("long", "Long", "```\n" + "line\n".repeat(30) + "```", "free", "button", List.of(),
                step.bubble().withGuiSize(200, 100), null, null, null, List.of(), List.of());
        var scrolled = TutorialOverlay.layoutBubble(font, longStep, null, "1/1", false, 640, 480, -1, -1);
        check(scrolled.maxScroll() > 0 && scrolled.bubble().height() == 100, "Long Markdown scrolls inside authored bubble heights");
        check(scrolled.body().bottom() < scrolled.hintY() && scrolled.hintY() < scrolled.buttonY(), "Formatted content stays above hints and navigation buttons");
        var old = new TutorialOverlay.BubbleLayout(new TutorialRegion(0, 0, 200, 100), source.title(), source.body(), List.of("plain"), 1, 50, 70, 44);
        check(old.formattedLines().getFirst().plainText().equals("plain"), "Existing plain BubbleLayout constructors remain supported");
        System.out.println("Tutorial Markdown checks passed: " + checks);
    }
    private static void authoredStructure(Font font){
        var soft = MarkdownText.layout(font, "First authored line\nSecond authored line\r\nThird authored line", 2000);
        check(soft.stream().map(MarkdownText.Line::plainText).toList().equals(List.of("First authored line", "Second authored line", "Third authored line")),
                "Single authored newlines remain separate lines in playback and preview");
        var hard = MarkdownText.layout(font, "First  \nSecond\\\nThird", 2000);
        check(hard.stream().map(MarkdownText.Line::plainText).toList().equals(List.of("First", "Second", "Third")),
                "Markdown hard breaks neither merge text nor add formatting whitespace");
        String response = "Response change how the input acts.\n\nramp - smoothly climbs\nstep - Increments/decrements\nlatch - Works like a lever\nmomentary - Outputs while held\ndirect - passthrough";
        var responseLines = MarkdownText.layout(font, response, 2000).stream().map(MarkdownText.Line::plainText).toList();
        for(String mode : List.of("ramp", "step", "latch", "momentary", "direct"))
            check(responseLines.stream().anyMatch(line -> line.startsWith(mode + " - ")), "Response definitions retain their own authored rows: " + mode);
        String structured = "# Heading one\n## Heading two\n### Heading three\n\n- ramp - smooth change\n- step - one change per press\n  - Nested detail\n\n| Mode | Behaviour |\n| --- | --- |\n| ramp | **Smooth** |\n| step | Discrete |";
        var parsed = MarkdownText.blocks(structured);
        for(String heading : List.of("Heading one", "Heading two", "Heading three"))
            check(styled(parsed, heading, Style::isBold), "Consecutive heading levels parse as headings: " + heading);
        check(parsed.stream().noneMatch(block -> block.text().getString().contains("#")), "Heading markers are absent from rendered text");
        check(parsed.stream().filter(block -> block.text().getString().startsWith("\u2022 ")).count() == 3,
                "Consecutive and nested list items retain separate list blocks");
        check(parsed.stream().anyMatch(block -> block.indent() > 0 && block.text().getString().contains("Nested detail")),
                "Nested list structure survives formatting");
        check(parsed.stream().anyMatch(block -> block.text().getString().equals("Mode | Behaviour"))
                && parsed.stream().anyMatch(block -> block.text().getString().equals("ramp | Smooth"))
                && parsed.stream().anyMatch(block -> block.text().getString().equals("step | Discrete")), "Tables retain separate header and data rows");
        check(parsed.stream().noneMatch(block -> block.text().getString().contains("---")), "Table delimiter rows are syntax rather than visible content");
        var json = new com.google.gson.JsonObject();
        json.addProperty("version", 2); json.addProperty("title", "Markdown"); json.addProperty("screen", "example:markdown");
        var step = new com.google.gson.JsonObject();
        step.addProperty("id", "markdown"); step.addProperty("title", "Markdown"); step.addProperty("body", structured);
        var steps = new com.google.gson.JsonArray(); steps.add(step); json.add("steps", steps);
        var data = GuidedTutorial.fromJson(json.toString());
        check(GuidedTutorial.fromJson(data.toJson()).steps().getFirst().body().equals(structured),
                "JSON import/export preserves newlines, heading markers, list markers and table delimiters");
        var draft = new java.util.concurrent.atomic.AtomicReference<>(structured);
        var editor = new InlineTextArea(font, structured, 8192, draft::set, () -> {});
        editor.setBounds(0, 0, 90, 12, 5);
        check(editor.value().equals(structured), "Opening and wrapping the source editor preserves raw Markdown");
        editor.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0);
        check(editor.value().chars().filter(character -> character == '\n').count() == structured.chars().filter(character -> character == '\n').count() + 1
                && editor.value().contains("## Heading two") && editor.value().contains("- ramp - smooth change") && editor.value().contains("| --- | --- |"),
                "Editing inserts a real newline without stripping structural Markdown characters");
        editor.finish();
        check(draft.get().equals(editor.value()), "Source editor callbacks retain exact text when returning to preview");
        var preview = TutorialOverlay.layoutBubble(font, data.steps().getFirst(), null, "1/1", false, 800, 600, -1, -1);
        check(preview.lines().stream().anyMatch(line -> line.startsWith("\u2022 ramp"))
                && preview.lines().stream().noneMatch(line -> line.startsWith("#")), "Tutorial preview and client playback consume the same structured layout");
    }

    private static void listLayout(Font font){
        String source = "- ROOT\n  - CHILD\n    - GRANDCHILD\n  - SIBLING\n- TAIL";
        var lines = MarkdownText.layout(font, source, 400);
        check(lines.size() == 5 && lines.stream().allMatch(line -> line.plainText().startsWith("\u2022 ")),
                "Unordered lists render real bullet markers rather than source hyphens");
        check(lines.get(0).indent() > 0 && lines.get(1).indent() > lines.get(0).indent()
                && lines.get(2).indent() > lines.get(1).indent(), "Each nested list level has a deeper marker column");
        check(lines.get(3).indent() == lines.get(1).indent() && lines.get(4).indent() == lines.get(0).indent(),
                "List siblings and following parent items return to the correct depth");
        check(MarkdownText.parse(source).source().equals(source), "Bullet rendering retains the original hyphenated Markdown source");
        var wrapped = MarkdownText.layout(font, "- **Bold** alpha beta gamma delta epsilon zeta eta theta", 90);
        int textColumn = wrapped.getFirst().indent() + font.width("\u2022 ");
        check(wrapped.size() > 1 && wrapped.getFirst().plainText().startsWith("\u2022 ")
                && wrapped.subList(1, wrapped.size()).stream().allMatch(line -> line.indent() == textColumn
                && !line.plainText().startsWith("\u2022 ")), "Wrapped item text hangs beneath the text instead of the bullet");
        check(wrapped.stream().allMatch(line -> line.indent() + font.width(line.text()) <= 90),
                "Hanging indentation is included in available wrapping width");
        boolean[] bold = {false};
        wrapped.getFirst().text().accept((index, style, code) -> { if(style.isBold()) bold[0] = true; return true; });
        check(bold[0], "Composing a bullet marker preserves bold styles in its item text");
        String mixed = "100. Numbered parent\n     - Nested child\n101. Next numbered parent";
        var numbered = MarkdownText.layout(font, mixed, 400);
        check(numbered.getFirst().plainText().startsWith("100. ") && numbered.getLast().plainText().startsWith("101. "),
                "Ordered lists keep their authored starting number and numbering");
        check(numbered.get(1).plainText().startsWith("\u2022 ")
                && numbered.get(1).indent() > numbered.getFirst().indent() + font.width("100. "),
                "Nested bullets sit beyond the parent text column even with wide numbered markers");
        String paragraphs = "- Parent before\n\n  - Nested child\n\n  Parent after\n\n- Next parent";
        var ordered = MarkdownText.layout(font, paragraphs, 400);
        int before = row(ordered, "Parent before"), nested = row(ordered, "Nested child"), after = row(ordered, "Parent after"), next = row(ordered, "Next parent");
        check(before >= 0 && before < nested && nested < after && after < next, "Nested lists remain in their source order between parent paragraphs");
        check(ordered.get(after).indent() == ordered.get(before).indent() + font.width("\u2022 ")
                && !ordered.get(after).plainText().startsWith("\u2022 "), "A later paragraph aligns with its item's text without adding another bullet");
        var quoted = MarkdownText.layout(font, "> - Parent before\n>\n>   - Nested child\n>\n>   Parent after", 400);
        int quotedBefore = row(quoted, "Parent before"), quotedAfter = row(quoted, "Parent after");
        check(quoted.get(quotedBefore).indent() + font.width("> \u2022 ") == quoted.get(quotedAfter).indent() + font.width("> "),
                "Quoted list paragraphs share the same text column after their different markers");
        for(int width : new int[]{45, 70, 100}){
            var narrow = MarkdownText.layout(font, "- Wide root text\n  - Nested text that wraps\n    - Deeper text that wraps again", width);
            check(narrow.stream().allMatch(line -> line.indent() + font.width(line.text()) <= width),
                    "Deeply nested text fits narrow bubble widths: " + width);
        }
        var literal = MarkdownText.layout(font, "Escaped \\- marker\n-42 is a negative number\nmode - description", 400);
        check(literal.stream().allMatch(line -> line.indent() == 0 && !line.plainText().startsWith("\u2022 ")),
                "Escaped and ordinary hyphens do not become list items");
        var exposed = MarkdownText.blocks(source);
        ((net.minecraft.network.chat.MutableComponent)exposed.getFirst().text()).append("changed");
        check(MarkdownText.blocks(source).stream().noneMatch(block -> block.text().getString().contains("changed")),
                "Public list blocks cannot mutate cached list layout content");
    }

    private static int row(List<MarkdownText.Line> lines, String text){
        for(int index = 0; index < lines.size(); index++) if(lines.get(index).plainText().contains(text)) return index;
        return -1;
    }

    private static boolean styled(List<MarkdownText.Block> blocks, String text, Predicate<Style> matches){
        return blocks.stream().anyMatch(block -> block.text().visit((style, part) -> part.contains(text) && matches.test(style)
                ? Optional.of(true) : Optional.empty(), Style.EMPTY).orElse(false));
    }
    private static void check(boolean condition, String message){ checks++; if(!condition) throw new AssertionError(message); }
    // Measure styled text without creating textures or opening a game window.
    private static final class TestFont extends Font{
        private final StringSplitter splitter = new StringSplitter((code, style) -> style.isBold() ? 7 : 5);
        TestFont(){ super(id -> null, false); }
        @Override public int width(String text){ return (int)Math.ceil(splitter.stringWidth(text)); }
        @Override public int width(FormattedCharSequence text){ return (int)Math.ceil(splitter.stringWidth(text)); }
        @Override public List<FormattedCharSequence> split(FormattedText text, int width){
            return splitter.splitLines(text, width, Style.EMPTY).stream().map(Language.getInstance()::getVisualOrder).toList();
        }
    }
}
