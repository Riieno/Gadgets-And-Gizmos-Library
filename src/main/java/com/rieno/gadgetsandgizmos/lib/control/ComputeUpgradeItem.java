package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.item.Item;
import java.util.function.BooleanSupplier;

// Describe computing hardware without depending on addon registries; CPU capacity is its clock speed in MHz
public class ComputeUpgradeItem extends Item{
    public enum Kind{ CPU, RAM, SSD, MINIDISK }
    private final Kind kind;
    private final int tier;
    private final long capacity;
    private final int cores;
    private final int color;
    private final BooleanSupplier enabled;

    public ComputeUpgradeItem(Properties properties, Kind kind, int tier, long capacity, int color, BooleanSupplier enabled){
        this(properties, kind, tier, capacity, 1, color, enabled);
    }

    public ComputeUpgradeItem(Properties properties, Kind kind, int tier, long capacity, int cores, int color, BooleanSupplier enabled){
        super(properties);
        if(cores < 1) throw new IllegalArgumentException("Hardware needs at least one core");
        this.kind = java.util.Objects.requireNonNull(kind);
        this.tier = tier;
        this.capacity = capacity;
        this.cores = cores;
        this.color = color;
        this.enabled = java.util.Objects.requireNonNull(enabled);
    }
    public Kind kind(){ return kind; }
    public int tier(){ return tier; }
    public long capacity(){ return capacity; }
    public int cores(){ return cores; }
    public int color(){ return color; }
    public boolean enabled(){ return enabled.getAsBoolean(); }
    public boolean media(){ return kind == Kind.SSD || kind == Kind.MINIDISK; }
}
