package com.rieno.gadgetsandgizmos.lib.graph.edit;

import net.minecraft.nbt.*;

import java.util.*;
import java.util.function.Predicate;

/** Field edits and identity-based record edits, independent of list positions and owning graph types. */
public final class GraphDocumentPatch{
    private static final int MAX_DEPTH = 64, MAX_RECORDS = 16384;
    private GraphDocumentPatch(){}

    public static CompoundTag between(CompoundTag before, CompoundTag after, Set<String> localFields){
        return difference(before, after, localFields, localFields, 0);
    }

    public static CompoundTag between(CompoundTag before, CompoundTag after){ return between(before, after, Set.of()); }

    public static void apply(CompoundTag target, CompoundTag patch){ apply(target, patch, path -> true); }

    /** Record creation can be rejected after a concurrent deletion without rejecting unrelated edits. */
    public static void apply(CompoundTag target, CompoundTag patch, Predicate<String> allowCreation){
        apply(target, patch, "", allowCreation, new int[]{0}, 0);
    }

    public static Set<String> deletedRecords(CompoundTag patch){
        Set<String> deleted = new HashSet<>(); deleted(patch, "", deleted, 0); return Set.copyOf(deleted);
    }

    /** Carry remote changes into local undo/redo snapshots so history cannot roll back another editor's work. */
    public static <T> void rebase(Collection<T> history, CompoundTag patch, java.util.function.Function<T, CompoundTag> encode, java.util.function.Function<CompoundTag, T> decode){
        if(history.isEmpty() || patch.isEmpty()) return;
        var rebased = new ArrayList<T>(history.size());
        for(T value : history){ var document = encode.apply(value).copy(); apply(document, patch); rebased.add(decode.apply(document)); }
        history.clear(); history.addAll(rebased);
    }

    private static CompoundTag difference(CompoundTag before, CompoundTag after, Set<String> localFields, Set<String> recordLocalFields, int depth){
        if(depth > MAX_DEPTH) throw new IllegalArgumentException("Graph patch nesting exceeds its limit");
        var patch = new CompoundTag(); var values = new CompoundTag(); var children = new CompoundTag(); var records = new CompoundTag(); var removed = new ListTag();
        for(String key : before.getAllKeys()) if(!localFields.contains(key) && !after.contains(key)) removed.add(StringTag.valueOf(key));
        for(String key : after.getAllKeys()){
            if(localFields.contains(key)) continue;
            Tag prev = before.get(key), next = after.get(key);
            if(Objects.equals(prev, next)) continue;
            if(prev instanceof CompoundTag a && next instanceof CompoundTag b){
                var child = difference(a, b, Set.of(), recordLocalFields, depth + 1); if(!child.isEmpty()) children.put(key, child);
            }else if(prev instanceof ListTag a && next instanceof ListTag b && indexed(a) && indexed(b)){
                var old = index(a); var current = index(b); var additions = new ListTag(); var deletions = new ListTag(); var edits = new CompoundTag();
                old.keySet().stream().filter(id -> !current.containsKey(id)).forEach(id -> deletions.add(StringTag.valueOf(id)));
                current.forEach((id, record) -> {
                    var previous = old.get(id);
                    if(previous == null) additions.add(record.copy());
                    else{
                        Set<String> ignored = new HashSet<>(recordLocalFields); ignored.add("Id");
                        var change = difference(previous, record, ignored, recordLocalFields, depth + 1); if(!change.isEmpty()) edits.put(id, change);
                    }
                });
                var change = new CompoundTag();
                if(!additions.isEmpty()) change.put("Added", additions);
                if(!deletions.isEmpty()) change.put("Removed", deletions);
                if(!edits.isEmpty()) change.put("Changed", edits);
                var previousOrder = old.keySet().stream().filter(current::containsKey).toList();
                var nextOrder = current.keySet().stream().filter(old::containsKey).toList();
                if(!previousOrder.equals(nextOrder)){
                    var order = new ListTag(); current.keySet().forEach(id -> order.add(StringTag.valueOf(id))); change.put("Order", order);
                }
                if(!change.isEmpty()) records.put(key, change);
            }else values.put(key, next.copy());
        }
        if(!values.isEmpty()) patch.put("Values", values);
        if(!children.isEmpty()) patch.put("Children", children);
        if(!records.isEmpty()) patch.put("Records", records);
        if(!removed.isEmpty()) patch.put("Removed", removed);
        return patch;
    }

    private static boolean indexed(ListTag list){
        if(list.size() > MAX_RECORDS) return false;
        Set<String> ids = new HashSet<>();
        for(Tag value : list) if(!(value instanceof CompoundTag record) || record.getString("Id").isBlank() || !ids.add(record.getString("Id"))) return false;
        return true;
    }

    private static LinkedHashMap<String, CompoundTag> index(ListTag list){
        var records = new LinkedHashMap<String, CompoundTag>();
        for(Tag value : list){ var record = (CompoundTag)value; records.put(record.getString("Id"), record); }
        return records;
    }

    private static String field(String path, String key){ return path + "/" + key.replace("~", "~0").replace("/", "~1"); }

    private static void apply(CompoundTag target, CompoundTag patch, String path, Predicate<String> allowCreation, int[] operations, int depth){
        if(depth > MAX_DEPTH || ++operations[0] > MAX_RECORDS) throw new IllegalArgumentException("Graph patch exceeds its limits");
        for(Tag key : patch.getList("Removed", Tag.TAG_STRING)) target.remove(key.getAsString());
        var values = patch.getCompound("Values");
        for(String key : values.getAllKeys()){
            if(target.get(key) instanceof ListTag prev && values.get(key) instanceof ListTag next && indexed(prev) && indexed(next))
                throw new IllegalArgumentException("Indexed graph records require identity edits");
            target.put(key, values.get(key).copy());
        }
        var children = patch.getCompound("Children");
        for(String key : children.getAllKeys()){
            // Editing a deleted record or compound cannot restore it implicitly.
            if(target.get(key) instanceof CompoundTag child) apply(child, children.getCompound(key), field(path, key), allowCreation, operations, depth + 1);
        }
        var lists = patch.getCompound("Records");
        for(String key : lists.getAllKeys()){
            if(++operations[0] > MAX_RECORDS) throw new IllegalArgumentException("Too many graph record edits");
            if(!(target.get(key) instanceof ListTag source) || !indexed(source)) continue;
            var records = index(source); var edits = lists.getCompound(key); String listPath = field(path, key);
            for(Tag id : edits.getList("Removed", Tag.TAG_STRING)) records.remove(id.getAsString());
            var changes = edits.getCompound("Changed");
            for(String id : changes.getAllKeys()){
                var record = records.get(id);
                if(record != null) apply(record, changes.getCompound(id), field(listPath, id), allowCreation, operations, depth + 1);
            }
            for(Tag item : edits.getList("Added", Tag.TAG_COMPOUND)){
                if(++operations[0] > MAX_RECORDS) throw new IllegalArgumentException("Too many graph record additions");
                var record = (CompoundTag)item; String id = record.getString("Id");
                if(id.isBlank() || id.length() > 256) throw new IllegalArgumentException("Invalid graph record identity");
                if(!records.containsKey(id) && allowCreation.test(field(listPath, id))) records.put(id, record.copy());
            }
            if(records.size() > MAX_RECORDS) throw new IllegalArgumentException("Too many graph records");
            var result = new ListTag();
            for(Tag item : edits.getList("Order", Tag.TAG_STRING)){
                var record = records.remove(item.getAsString()); if(record != null) result.add(record);
            }
            records.values().forEach(result::add); target.put(key, result);
        }
    }

    private static void deleted(CompoundTag patch, String path, Set<String> result, int depth){
        if(depth > MAX_DEPTH) throw new IllegalArgumentException("Graph patch nesting exceeds its limit");
        var children = patch.getCompound("Children");
        for(String key : children.getAllKeys()) deleted(children.getCompound(key), field(path, key), result, depth + 1);
        var lists = patch.getCompound("Records");
        for(String key : lists.getAllKeys()){
            var edits = lists.getCompound(key); String listPath = field(path, key);
            for(Tag id : edits.getList("Removed", Tag.TAG_STRING)) result.add(field(listPath, id.getAsString()));
            var changes = edits.getCompound("Changed");
            for(String id : changes.getAllKeys()) deleted(changes.getCompound(id), field(listPath, id), result, depth + 1);
        }
    }
}
