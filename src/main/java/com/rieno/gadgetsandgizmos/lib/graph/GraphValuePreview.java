package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

// Bound display work before visiting large text, arrays or nested collections
public final class GraphValuePreview{
    private GraphValuePreview(){}

    public static String text(Tag tag, int limit){
        if(limit <= 0) return "";
        StringBuilder text = new StringBuilder(Math.min(limit, 512));
        append(text, tag, limit, 0);
        return text.toString();
    }

    // Read child schemas directly without decoding or copying their values
    public static Map<String, String> entryTypes(CompoundTag payload, Collection<String> keys, int limit){
        Map<String, String> types = new LinkedHashMap<>();
        for(String key : keys){
            if(types.size() >= limit) break;
            Tag tag = payload.get(key);
            if(tag != null) types.put(key, type(tag));
        }
        return GraphPortOrder.copy(types);
    }

    private static String type(Tag tag){
        if(tag instanceof CompoundTag compound){
            if(compound.contains("Type", Tag.TAG_STRING) && compound.contains("Payload", Tag.TAG_COMPOUND)) return compound.getString("Type");
            return "map";
        }
        if(tag instanceof ListTag) return "list";
        if(tag instanceof ByteTag) return "boolean";
        if(tag instanceof NumericTag) return "number";
        return "string";
    }

    private static void append(StringBuilder text, Tag tag, int limit, int depth){
        if(text.length() >= limit) return;
        if(depth >= 16){ add(text, "...", limit); return; }
        if(tag instanceof CompoundTag compound){
            add(text, "{", limit);
            boolean first = true;
            for(String key : compound.getAllKeys()){
                if(text.length() >= limit) break;
                if(!first) add(text, ",", limit);
                first = false;
                add(text, key, limit); add(text, ":", limit);
                append(text, compound.get(key), limit, depth + 1);
            }
            add(text, "}", limit);
        }else if(tag instanceof ListTag list){
            add(text, "[", limit);
            for(int idx = 0; idx < list.size() && text.length() < limit; idx++){
                if(idx > 0) add(text, ",", limit);
                append(text, list.get(idx), limit, depth + 1);
            }
            add(text, "]", limit);
        }else if(tag instanceof ByteArrayTag array) add(text, "byte[" + array.size() + "]", limit);
        else if(tag instanceof IntArrayTag array) add(text, "int[" + array.size() + "]", limit);
        else if(tag instanceof LongArrayTag array) add(text, "long[" + array.size() + "]", limit);
        else if(tag != null) add(text, tag.getAsString(), limit);
    }

    private static void add(StringBuilder text, String value, int limit){
        int count = Math.min(value.length(), limit - text.length());
        if(count > 0) text.append(value, 0, count);
    }
}
