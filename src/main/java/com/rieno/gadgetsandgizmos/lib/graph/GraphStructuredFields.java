package com.rieno.gadgetsandgizmos.lib.graph;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.function.Function;
import java.util.function.Supplier;

// Decode only one selected child without materializing unrelated sibling values
public final class GraphStructuredFields{
    private GraphStructuredFields(){}

    // The decoder owns copying the selected child; no payload or result is retained
    public static <V> V select(CompoundTag payload, Collection<String> keys, String key,
            Function<Tag, V> decoder, Supplier<V> missing){
        if(key == null || !keys.contains(key) || !payload.contains(key)) return missing.get();
        return decoder.apply(payload.get(key));
    }

    // Preserve literal object keys and canonical zero-based array keys, including JSON null
    public static <V> V selectJson(String text, String key, Function<JsonElement, V> decoder, Supplier<V> missing){
        if(text == null || text.isBlank() || key == null) return missing.get();
        try{
            JsonElement root = JsonParser.parseString(text);
            JsonElement child = null;
            if(root.isJsonObject()) child = root.getAsJsonObject().get(key);
            else if(root.isJsonArray()){
                int idx = Integer.parseInt(key);
                if(idx >= 0 && idx < root.getAsJsonArray().size() && Integer.toString(idx).equals(key))
                    child = root.getAsJsonArray().get(idx);
            }
            if(child != null) return decoder.apply(child);
        }catch(RuntimeException ignored){}
        return missing.get();
    }
}
