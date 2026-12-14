package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BinaryOperator;
import java.util.function.Function;

// Merge live target-media snapshots while retaining unchanged effective results.
public final class ComputeTargetMedia<T>{
    private final Function<ItemStack, List<T>> reader;
    private final BinaryOperator<List<T>> merge;
    private List<List<T>> sources = List.of();
    private List<T> snapshot = List.of();
    private long revision;
    private boolean hasMedia;

    public ComputeTargetMedia(Function<ItemStack, List<T>> reader, BinaryOperator<List<T>> merge){
        this.reader = java.util.Objects.requireNonNull(reader);
        this.merge = java.util.Objects.requireNonNull(merge);
    }

    // Read only loaded/enabled modules supplied by the consuming controller's topology policy.
    public static List<ItemStack> stacks(List<? extends UpgradeModule> modules){
        var ordered = new ArrayList<UpgradeModule>(modules);
        ordered.sort(Comparator.comparing((UpgradeModule module) -> module instanceof BlockEntity entity && entity.getLevel() != null
                ? entity.getLevel().dimension().location().toString() : "")
                .thenComparing(module -> module instanceof BlockEntity entity ? entity.getBlockPos() : net.minecraft.core.BlockPos.ZERO));
        var stacks = new ArrayList<ItemStack>();
        for(var module : ordered){
            if(!module.enabled() || module instanceof BlockEntity entity && entity.isRemoved()) continue;
            for(ItemStack stack : module.targetMedia()) if(stack != null && !stack.isEmpty()) stacks.add(stack);
        }
        return List.copyOf(stacks);
    }

    public List<T> read(List<? extends UpgradeModule> modules){
        var media = stacks(modules);
        hasMedia = !media.isEmpty();
        var values = new ArrayList<List<T>>(media.size());
        for(ItemStack stack : media) values.add(List.copyOf(reader.apply(stack)));
        if(sources.equals(values)) return snapshot;
        sources = List.copyOf(values);
        List<T> combined = List.of();
        for(List<T> value : sources) combined = merge.apply(combined, value);
        if(!snapshot.equals(combined)){
            snapshot = List.copyOf(combined);
            revision++;
        }
        return snapshot;
    }

    public List<T> snapshot(){ return snapshot; }
    public long revision(){ return revision; }
    public boolean hasMedia(){ return hasMedia; }
}
