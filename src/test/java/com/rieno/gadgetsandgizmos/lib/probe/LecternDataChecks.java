package com.rieno.gadgetsandgizmos.lib.probe;

import com.rieno.gadgetsandgizmos.lib.graph.GraphStringOperations;
import com.rieno.gadgetsandgizmos.lib.graph.GraphStringOperations.SplitMode;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

import java.util.List;
import java.util.Map;

// Exercise real book components, dynamic target discovery and explicit line boundaries
public final class LecternDataChecks{
    private static int checks;

    public static void main(String[] args){
        check(GraphStringOperations.split("a\r\nb\nc\r\n", "ignored", SplitMode.LINE_FEED).equals(List.of("a", "b", "c", "")), "One line-feed mode accepts mixed CRLF and LF without retaining carriage returns");
        check(GraphStringOperations.splitLines("\n\r\nx\n").equals(List.of("", "", "x", "")), "Blank leading, internal and trailing lines remain separate strings");
        check(GraphStringOperations.splitLines("").equals(List.of("")), "An empty page has one empty line");
        check(GraphStringOperations.splitLines(null).equals(List.of("")), "Missing input is empty text");
        check(GraphStringOperations.splitLines("a\rb").equals(List.of("a\rb")), "A lone carriage return is not treated as a line feed");
        check(GraphStringOperations.split("a.b.", ".", SplitMode.DELIMITER).equals(List.of("a", "b", "")), "Existing literal delimiters retain their behavior");
        check(GraphStringOperations.split("x12y34", "\\d+", SplitMode.REGEX).equals(List.of("12", "34")), "Regex mode still returns complete matches");
        check(SplitMode.optionIds().contains("CRLF / LF"), "The shared dropdown advertises line-feed splitting");
        check(SplitMode.fromId("CRLF / LF") == SplitMode.LINE_FEED, "Saved line-feed selections round trip");
        check(SplitMode.fromId("unknown") == SplitMode.DELIMITER && SplitMode.fromId(null) == SplitMode.DELIMITER, "Legacy fallback choices remain literal delimiters");

        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var adapter = new LecternDataAdapter();
        BlockEntityDataAdapterRegistry.register(100, adapter);
        var lectern = new SelectedLectern();
        var ports = BlockEntityDataAdapterRegistry.readableData(lectern);
        check(ports.equals(Map.of("page", "number", "lines", "map", "page_text", "string")), "Get Data discovers typed lectern output ports");
        check(BlockEntityDataAdapterRegistry.writableData(lectern).isEmpty(), "Book outputs are read only");
        check(adapter.schemaRevision(lectern) != 0, "Previously cached generic target schemas can refresh");
        check(read(lectern, "page").asNumber() == 0 && read(lectern, "page_text").asString().isEmpty(), "Empty lecterns have no selected page");
        check(((Map<?, ?>) read(lectern, "lines").value()).isEmpty(), "Empty lecterns expose an empty lines map");

        ItemStack written = new ItemStack(Items.WRITTEN_BOOK);
        Component first = Component.literal("one\r\n").append(Component.literal("two").withStyle(ChatFormatting.BOLD)).append("\n");
        written.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Title"), "Author", 0,
                List.of(Filterable.passThrough(first), Filterable.passThrough(Component.literal("next\npage"))), true));
        lectern.setBook(written);
        check(read(lectern, "page").asNumber() == 1, "The first displayed page is numbered one");
        check(read(lectern, "page_text").asString().equals("one\r\ntwo\n"), "Signed page text includes all component siblings without JSON or formatting metadata");
        GraphValue lines = read(lectern, "lines");
        check("map".equals(lines.type()) && ((Map<?, ?>) lines.value()).size() == 3, "Signed page lines use the MAP datatype");
        check(lines.member("1").asString().equals("one") && lines.member("2").asString().equals("two") && lines.member("3").asString().isEmpty(), "Numbered map entries contain individual strings, including trailing blanks");
        lectern.selectedPage = 1;
        check(read(lectern, "page").asNumber() == 2 && read(lectern, "page_text").asString().equals("next\npage"), "Reads follow the currently selected page");

        ItemStack writable = new ItemStack(Items.WRITABLE_BOOK);
        writable.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.of(Filterable.passThrough("left\r\n\n\u03c0\ud83d\ude00\n"))));
        lectern.selectedPage = 0;
        lectern.setBook(writable);
        check(read(lectern, "page_text").asString().equals("left\r\n\n\u03c0\ud83d\ude00\n"), "Writable books preserve the complete original page string");
        lines = read(lectern, "lines");
        check(((Map<?, ?>) lines.value()).size() == 4 && lines.member("2").asString().isEmpty() && lines.member("3").asString().equals("\u03c0\ud83d\ude00"), "Writable books preserve blank lines and Unicode");
        lectern.selectedPage = 99;
        check(read(lectern, "page").asNumber() == 0 && ((Map<?, ?>) read(lectern, "lines").value()).isEmpty(), "A stale out-of-range page remains safe");
        lectern.selectedPage = 0;
        lectern.setBook(ItemStack.EMPTY);
        check(BlockEntityDataAdapterRegistry.readableData(lectern).equals(ports) && read(lectern, "page_text").asString().isEmpty(), "Removing a book clears values while retaining connected ports");
        check(adapter.read(lectern, "missing") == null && !adapter.write(lectern, "page", GraphValue.number(2)), "The adapter rejects unknown reads and writes");
        System.out.println("Lectern and line-feed checks passed: " + checks);
    }

    private static GraphValue read(LecternBlockEntity target, String port){ return BlockEntityDataAdapterRegistry.read(target, port); }
    private static void check(boolean val, String message){
        if(!val) throw new AssertionError(message);
        checks++;
    }

    private static final class SelectedLectern extends LecternBlockEntity{
        private int selectedPage;
        private SelectedLectern(){ super(BlockPos.ZERO, Blocks.LECTERN.defaultBlockState()); }
        @Override public int getPage(){ return selectedPage; }
    }
}
