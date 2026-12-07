package com.rieno.gadgetsandgizmos.lib.graph.edit;

import net.minecraft.nbt.CompoundTag;
import java.lang.ref.WeakReference;
import java.util.*;

/** Keep open editor callbacks attached to record data when a remote revision replaces record objects.
 * References are weak; deleted records discard their callbacks' edits rather than recreating records.
 * Call capture before serializing local intent, and bind when replacing an existing record's data.
 */
public final class GraphDocumentReferences{
    private static final class Alias{
        final String key;
        final WeakReference<CompoundTag> reference;
        CompoundTag baseline;
        Alias(String key, CompoundTag data){ this.key = key; reference = new WeakReference<>(data); baseline = data.copy(); }
    }
    private final List<Alias> aliases = new ArrayList<>();
    public void bind(String key, CompoundTag previous, CompoundTag next){
        if(previous == next) return;
        aliases.removeIf(alias -> alias.reference.get() == null);
        for(var alias : aliases) if(alias.reference.get() == previous) return;
        var alias = new Alias(key, previous); aliases.add(alias);
        replace(previous, next); alias.baseline = next.copy();
    }
    public void capture(Map<String, CompoundTag> current){
        aliases.removeIf(alias -> alias.reference.get() == null || !current.containsKey(alias.key));
        for(var alias : aliases){
            var reference = alias.reference.get(); var target = current.get(alias.key);
            if(reference == null || reference == target) continue;
            GraphDocumentPatch.apply(target, GraphDocumentPatch.between(alias.baseline, reference));
        }
        for(var alias : aliases){
            var reference = alias.reference.get(); var target = current.get(alias.key);
            if(reference == null || reference == target) continue;
            if(!reference.equals(target)) replace(reference, target);
            alias.baseline = target.copy();
        }
    }
    public void clear(){ aliases.clear(); }
    private static void replace(CompoundTag target, CompoundTag source){
        for(String key : Set.copyOf(target.getAllKeys())) target.remove(key);
        target.merge(source.copy());
    }
}
