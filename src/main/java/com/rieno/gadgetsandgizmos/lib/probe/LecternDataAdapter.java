package com.rieno.gadgetsandgizmos.lib.probe;

import com.rieno.gadgetsandgizmos.lib.graph.GraphStringOperations;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Read the selected lectern page without changing the book or its current page
public final class LecternDataAdapter implements BlockEntityDataAdapter<LecternBlockEntity>{
    private static final List<BlockEntityDataPort> PORTS = List.of(
            BlockEntityDataPort.readable("page", "number"),
            BlockEntityDataPort.readable("lines", "map"),
            BlockEntityDataPort.readable("page_text", "string"));
    private static final Page EMPTY = new Page(0, "");

    @Override
    public Class<LecternBlockEntity> targetType(){ return LecternBlockEntity.class; }

    @Override
    public boolean isSupplemental(){ return true; }

    // Keep the same ports when the book is removed or replaced
    @Override
    public List<BlockEntityDataPort> ports(LecternBlockEntity target){ return PORTS; }

    // Refresh targets which previously exposed only generic block entity data
    @Override
    public long schemaRevision(LecternBlockEntity target){ return 1L; }

    @Override
    public GraphValue read(LecternBlockEntity target, String port){
        if(target == null || target.isRemoved() || port == null) return null;
        Page page = page(target);
        return switch(port){
            case "page" -> GraphValue.number(page.number());
            case "page_text" -> GraphValue.string(page.text());
            case "lines" -> {
                Map<String, GraphValue> lines = new LinkedHashMap<>();
                if(page.number() > 0){
                    List<String> values = GraphStringOperations.splitLines(page.text());
                    for(int idx = 0; idx < values.size(); idx++) lines.put(Integer.toString(idx + 1), GraphValue.string(values.get(idx)));
                }
                yield GraphValue.map(lines);
            }
            default -> null;
        };
    }

    // Signed pages contain chat components; writable pages already contain plain text
    private static Page page(LecternBlockEntity target){
        if(!target.hasBook()) return EMPTY;
        int idx = target.getPage();
        if(idx < 0) return EMPTY;
        WrittenBookContent written = target.getBook().get(DataComponents.WRITTEN_BOOK_CONTENT);
        if(written != null){
            return idx < written.pages().size() ? new Page(idx + 1, written.pages().get(idx).get(false).getString()) : EMPTY;
        }
        WritableBookContent writable = target.getBook().get(DataComponents.WRITABLE_BOOK_CONTENT);
        return writable != null && idx < writable.pages().size() ? new Page(idx + 1, writable.pages().get(idx).get(false)) : EMPTY;
    }

    private record Page(int number, String text){}
}
