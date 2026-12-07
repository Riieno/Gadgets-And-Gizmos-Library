package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.documentation.MarkdownDocument;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Styled, wrapped Markdown for small text surfaces without image loading or document navigation.
public final class MarkdownText{
    private static final int LIST_INDENT = 12;
    private static final Set<String> INLINE = Set.of("#text", "a", "strong", "b", "em", "i", "del", "s", "strike", "code", "kbd", "samp", "input", "span", "sup", "sub", "u", "ins", "img", "br");
    private static final Map<String, Document> DOCUMENTS = new LinkedHashMap<>(96, 0.75F, true){
        @Override protected boolean removeEldestEntry(Map.Entry<String, Document> entry){ return size() > 96; }
    };
    private static final Map<Key, List<Line>> LAYOUTS = new LinkedHashMap<>(96, 0.75F, true){
        @Override protected boolean removeEldestEntry(Map.Entry<Key, List<Line>> entry){ return size() > 96; }
    };
    private MarkdownText(){}

    public record Block(Component text, int indent){}
    private record BlockContent(Component text, int indent, List<String> ancestors, String marker){
        private BlockContent{ ancestors = List.copyOf(ancestors); }
        private boolean empty(){ return marker.isEmpty() && text.getString().isEmpty(); }
        private Component markedText(){ return marker.isEmpty() ? text : Component.literal(marker).append(text); }
    }
    public record Line(FormattedCharSequence text, int indent){
        public String plainText(){
            var result = new StringBuilder();
            text.accept((index, style, code) -> { result.appendCodePoint(code); return true; });
            return result.toString();
        }
    }
    private record Key(Font font, Document document, int width){}

    public static final class Document{
        private final String source;
        private final List<BlockContent> blocks;
        private Document(String source, List<BlockContent> blocks){ this.source = source; this.blocks = List.copyOf(blocks); }
        public String source(){ return source; }
        public List<Block> blocks(){ return blocks.stream().map(block -> new Block(copy(block.markedText()), block.indent())).toList(); }
    }
    // Parsing is keyed only by content. Font, width, scrolling and repeated render frames reuse the document.
    public static Document parse(String source){
        String text = source == null ? "" : source;
        synchronized(DOCUMENTS){
            return DOCUMENTS.computeIfAbsent(text, content -> {
                var blocks = new ArrayList<BlockContent>();
                blocks(MarkdownDocument.parseText(content).nodes(), 0, List.of(), blocks);
                trim(blocks);
                return new Document(content, blocks);
            });
        }
    }

    // Font splitting accounts for bold glyph widths and code fonts. Cache only finished immutable render lines.
    public static List<Line> layout(Font font, String source, int width){
        return layout(font, parse(source), width);
    }
    public static List<Line> layout(Font font, Document document, int width){
        var key = new Key(font, document, Math.max(1, width));
        synchronized(LAYOUTS){
            var previous = LAYOUTS.get(key);
            if(previous != null) return previous;
            var lines = new ArrayList<Line>();
            for(var block : document.blocks){
                int ancestors = block.ancestors().stream().mapToInt(font::width).sum();
                int markerWidth = font.width(block.marker());
                int indent = Math.min(block.indent() + ancestors, Math.max(0, key.width() - markerWidth - 10));
                int textIndent = indent + markerWidth;
                var wrapped = font.split(block.text(), Math.max(1, key.width() - textIndent));
                if(wrapped.isEmpty()) lines.add(new Line(FormattedCharSequence.forward(block.marker(), Style.EMPTY), indent));
                else for(int index = 0; index < wrapped.size(); index++){
                    var line = wrapped.get(index);
                    if(index == 0 && !block.marker().isEmpty()){
                        lines.add(new Line(FormattedCharSequence.composite(FormattedCharSequence.forward(block.marker(), Style.EMPTY), line), indent));
                    }else lines.add(new Line(line, textIndent));
                }
            }
            if(lines.isEmpty()) lines.add(new Line(FormattedCharSequence.EMPTY, 0));
            var result = List.copyOf(lines);
            LAYOUTS.put(key, result);
            return result;
        }
    }

    // Images use alternative text and links use labels; no source can load resources or create navigation actions.
    public static List<Block> blocks(String source){ return parse(source).blocks(); }
    private static void blocks(List<MarkdownDocument.Node> nodes, int indent, List<String> ancestors, List<BlockContent> result){
        var pending = new ArrayList<MarkdownDocument.Node>();
        for(var node : nodes){
            if(INLINE.contains(node.tag())){ pending.add(node); continue; }
            flush(pending, indent, ancestors, result);
            switch(node.tag()){
                case "p" -> { add(result, inline(node, Style.EMPTY), indent, ancestors); gap(result); }
                case "h1", "h2", "h3", "h4", "h5", "h6", "summary" -> {
                    gap(result); add(result, inline(node, Style.EMPTY.withBold(true)), indent, ancestors); gap(result);
                }
                case "ul", "ol" -> { list(node, indent + LIST_INDENT, ancestors, result); gap(result); }
                case "blockquote" -> {
                    int first = result.size();
                    blocks(node.children(), indent + 8, ancestors, result);
                    for(int idx = first; idx < result.size(); idx++){
                        var block = result.get(idx);
                        if(!block.empty()) result.set(idx, new BlockContent(block.text(), block.indent(), block.ancestors(), "> " + block.marker()));
                    }
                    gap(result);
                }
                case "pre" -> {
                    gap(result);
                    String code = node.plainText().replaceFirst("\\n$", "");
                    for(String line : code.split("\n", -1)) result.add(new BlockContent(Component.literal(line).withStyle(codeStyle(Style.EMPTY)), indent + 4, ancestors, ""));
                    gap(result);
                }
                case "hr" -> { gap(result); result.add(new BlockContent(Component.literal("────────────"), indent, ancestors, "")); gap(result); }
                case "tr" -> {
                    var row = Component.empty();
                    for(var cell : node.children()) if(cell.tag().equals("td") || cell.tag().equals("th")){
                        if(!row.getString().isEmpty()) row.append(" | ");
                        row.append(inline(cell, Style.EMPTY.withBold(cell.tag().equals("th"))));
                    }
                    add(result, row, indent, ancestors);
                }
                default -> blocks(node.children(), indent, ancestors, result);
            }
        }
        flush(pending, indent, ancestors, result);
    }
    private static void list(MarkdownDocument.Node node, int indent, List<String> ancestors, List<BlockContent> result){
        int number = 1;
        try{ if(!node.attribute("start").isEmpty()) number = Integer.parseInt(node.attribute("start")); }
        catch(NumberFormatException ignored){}
        for(var item : node.children()){
            if(!item.tag().equals("li")) continue;
            String marker = node.tag().equals("ol") ? number++ + ". " : "\u2022 ";
            var bodyAncestors = new ArrayList<>(ancestors);
            bodyAncestors.add(marker);
            var body = new ArrayList<BlockContent>();
            blocks(item.children(), indent, bodyAncestors, body);
            trim(body);
            int first = 0;
            while(first < body.size() && body.get(first).empty()) first++;
            if(first < body.size() && body.get(first).marker().isEmpty() && body.get(first).indent() == indent
                    && body.get(first).ancestors().equals(bodyAncestors)){
                var block = body.get(first);
                body.set(first, new BlockContent(block.text(), indent, ancestors, marker));
            }else body.addFirst(new BlockContent(Component.empty(), indent, ancestors, marker));
            result.addAll(body);
        }
    }
    private static MutableComponent inline(MarkdownDocument.Node node, Style inherited){
        Style style = switch(node.tag()){
            case "strong", "b" -> inherited.withBold(true);
            case "em", "i" -> inherited.withItalic(true);
            case "del", "s", "strike" -> inherited.withStrikethrough(true);
            case "u", "ins" -> inherited.withUnderlined(true);
            case "code", "kbd", "samp" -> codeStyle(inherited);
            case "a" -> inherited.withUnderlined(true);
            default -> inherited;
        };
        if(node.tag().equals("#text")) return Component.literal(node.text().replaceAll("\\s+", " ")).withStyle(style);
        if(node.tag().equals("code")) return Component.literal(node.plainText()).withStyle(style);
        if(node.tag().equals("br")) return Component.literal("\n").withStyle(style);
        if(node.tag().equals("img")) return Component.literal("[" + (node.attribute("alt").isBlank() ? "Image" : node.attribute("alt")) + "]").withStyle(style);
        if(node.tag().equals("input")) return Component.literal(node.attributes().containsKey("checked") ? "[x]" : "[ ]").withStyle(style);
        var result = Component.empty();
        node.children().forEach(child -> result.append(inline(child, style)));
        return result;
    }
    private static MutableComponent copy(Component component){
        var result = component.plainCopy().setStyle(component.getStyle());
        component.getSiblings().forEach(sibling -> result.append(copy(sibling)));
        return result;
    }
    private static Style codeStyle(Style inherited){ return inherited.withFont(ResourceLocation.withDefaultNamespace("uniform")); }
    private static void flush(List<MarkdownDocument.Node> nodes, int indent, List<String> ancestors, List<BlockContent> result){
        if(nodes.isEmpty()) return;
        var text = Component.empty();
        nodes.forEach(node -> text.append(inline(node, Style.EMPTY)));
        add(result, text, indent, ancestors);
        nodes.clear();
    }
    private static void add(List<BlockContent> result, Component text, int indent, List<String> ancestors){
        if(!text.getString().isBlank()) result.add(new BlockContent(text, indent, ancestors, ""));
    }
    private static void trim(List<BlockContent> blocks){
        while(!blocks.isEmpty() && blocks.getLast().empty()) blocks.removeLast();
    }
    private static void gap(List<BlockContent> result){
        if(!result.isEmpty() && !result.getLast().empty()) result.add(new BlockContent(Component.empty(), 0, List.of(), ""));
    }
}
