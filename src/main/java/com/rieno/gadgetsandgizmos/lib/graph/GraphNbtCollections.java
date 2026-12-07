package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/** Transform encoded graph collections without decoding and re-encoding every sibling value. */
public final class GraphNbtCollections{
    private GraphNbtCollections(){}

    public static List<String> listKeys(CompoundTag payload){
        List<String> keys = new ArrayList<>();
        for(String key : payload.getAllKeys()){
            try{ Integer.parseInt(key); keys.add(key); }catch(NumberFormatException ignored){}
        }
        keys.sort(Comparator.comparingInt(Integer::parseInt));
        return keys;
    }

    public static int length(CompoundTag payload){
        int count = 0;
        for(String key : payload.getAllKeys()){
            try{ Integer.parseInt(key); count++; }catch(NumberFormatException ignored){}
        }
        return count;
    }

    /** The factory must detach the supplied encoded snapshot before returning it to callers. */
    public static <V> V append(CompoundTag first, CompoundTag second, Function<CompoundTag, V> freeze){
        List<CompoundTag> values = entries(first);
        values.addAll(entries(second));
        return finish(values, freeze);
    }

    public static <V> V add(CompoundTag source, CompoundTag item, boolean unique, Function<CompoundTag, V> freeze){
        List<CompoundTag> values = entries(source);
        if(!unique || values.stream().noneMatch(value -> value.getString("Type").equals(item.getString("Type"))
                && value.getCompound("Payload").equals(item.getCompound("Payload")))) values.add(item);
        return finish(values, freeze);
    }

    public static <V> V insert(CompoundTag source, CompoundTag item, double requested, Function<CompoundTag, V> freeze){
        List<CompoundTag> values = entries(source);
        int index = finiteIndex(requested);
        if(index < 0) index = Math.max(0, values.size() + index);
        values.add(Math.min(index, values.size()), item);
        return finish(values, freeze);
    }

    public static <V> V remove(CompoundTag source, double requested, Function<CompoundTag, V> freeze){
        List<CompoundTag> values = entries(source);
        int index = finiteIndex(requested);
        if(index < 0) index += values.size();
        if(index >= 0 && index < values.size()) values.remove(index);
        return finish(values, freeze);
    }

    public static <V> V slice(CompoundTag source, double start, double end, Function<CompoundTag, V> freeze){
        List<CompoundTag> values = entries(source);
        int first = sliceIndex(start, values.size()), last = Math.max(first, sliceIndex(end, values.size()));
        return finish(values.subList(first, last), freeze);
    }

    public static <V> V merge(CompoundTag first, CompoundTag second, Function<CompoundTag, V> freeze){
        CompoundTag result = new CompoundTag();
        for(String key : first.getAllKeys()) result.put(key, first.get(key));
        for(String key : second.getAllKeys()) result.put(key, second.get(key));
        return freeze.apply(result);
    }

    private static List<CompoundTag> entries(CompoundTag source){
        List<CompoundTag> result = new ArrayList<>();
        for(String key : listKeys(source)){
            CompoundTag value = source.getCompound(key);
            if(canonical(value)){
                result.add(value);
                continue;
            }
            CompoundTag entry = new CompoundTag();
            String type = value.getString("Type").trim();
            entry.putString("Type", type);
            entry.put("Payload", value.getCompound("Payload"));
            if("map".equals(type) || "list".equals(type) || "player".equals(type)){
                List<String> order = GraphPortOrder.keys(value.getCompound("Payload").getAllKeys(), GraphPortOrder.read(value, GraphPortOrder.ENTRY_ORDER));
                if(!order.isEmpty()) GraphPortOrder.write(entry, GraphPortOrder.ENTRY_ORDER, order);
            }
            result.add(entry);
        }
        return result;
    }

    private static boolean canonical(CompoundTag value){
        if(!value.contains("Type", Tag.TAG_STRING) || !value.contains("Payload", Tag.TAG_COMPOUND)) return false;
        String type = value.getString("Type");
        if(!type.equals(type.trim())) return false;
        CompoundTag payload = value.getCompound("Payload");
        boolean ordered = ("map".equals(type) || "list".equals(type) || "player".equals(type)) && !payload.isEmpty();
        if(value.size() != (ordered ? 3 : 2)) return false;
        if(!ordered) return !value.contains(GraphPortOrder.ENTRY_ORDER);
        if(!value.contains(GraphPortOrder.ENTRY_ORDER, Tag.TAG_LIST)) return false;
        var order = value.getList(GraphPortOrder.ENTRY_ORDER, Tag.TAG_STRING);
        if(order.size() != payload.size()) return false;
        java.util.Set<String> seen = order.size() > 16 ? new java.util.HashSet<>() : null;
        for(int index = 0; index < order.size(); index++){
            String key = order.getString(index);
            if(!payload.contains(key)) return false;
            if(seen != null){ if(!seen.add(key)) return false; }
            else for(int previous = 0; previous < index; previous++) if(key.equals(order.getString(previous))) return false;
        }
        return true;
    }

    private static <V> V finish(List<CompoundTag> values, Function<CompoundTag, V> freeze){
        CompoundTag payload = new CompoundTag();
        for(int index = 0; index < values.size(); index++) payload.put(Integer.toString(index), values.get(index));
        return freeze.apply(payload);
    }

    private static int finiteIndex(double value){ return Double.isFinite(value) ? (int)value : 0; }
    private static int sliceIndex(double value, int size){
        int index = finiteIndex(value);
        if(index < 0) index = size + index;
        return Math.max(0, Math.min(index, size));
    }
}
