package com.rieno.gadgetsandgizmos.lib.power;

import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

// Route exact FE amounts through live stores without duplicating shared members
public final class CombinedEnergyStorage implements LongEnergyStorage{
    private final Supplier<List<LongEnergyStorage>> members;
    private final boolean indexed;
    private List<LongEnergyStorage> snapshot, unique;

    public CombinedEnergyStorage(Supplier<List<LongEnergyStorage>> members){ this(members, false); }

    private CombinedEnergyStorage(Supplier<List<LongEnergyStorage>> members, boolean indexed){
        this.members = Objects.requireNonNull(members);
        this.indexed = indexed;
    }

    // Reuse identity indexing when the supplier returns immutable, replace-on-change membership snapshots
    public static CombinedEnergyStorage indexed(Supplier<List<LongEnergyStorage>> members){
        return new CombinedEnergyStorage(members, true);
    }

    private List<LongEnergyStorage> current(){
        List<LongEnergyStorage> current = members.get();
        if(!indexed) return current;
        if(current != snapshot){
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            java.util.ArrayList<LongEnergyStorage> result = new java.util.ArrayList<>();
            for(var storage : current) if(seen.add(identity(storage))) result.add(storage);
            unique = List.copyOf(result);
            snapshot = current;
        }
        return unique;
    }

    // Adapt an ordinary capability while retaining its integer transfer limits
    public static LongEnergyStorage adapt(IEnergyStorage storage){
        return new Adapter(Objects.requireNonNull(storage));
    }

    @Override public long receiveEnergy(long amount, boolean simulate){ return transfer(amount, simulate, true); }
    @Override public long extractEnergy(long amount, boolean simulate){ return transfer(amount, simulate, false); }
    @Override public long getEnergyStored(){ return total(false); }
    @Override public long getMaxEnergyStored(){ return total(true); }
    @Override public boolean canExtract(){ for(var storage : current()) if(storage.canExtract()) return true; return false; }
    @Override public boolean canReceive(){ for(var storage : current()) if(storage.canReceive()) return true; return false; }

    private long transfer(long amount, boolean simulate, boolean receive){
        if(amount <= 0) return 0;
        long moved = 0;
        Set<Object> seen = indexed ? null : Collections.newSetFromMap(new IdentityHashMap<>());
        for(var storage : current()){
            if((seen != null && !seen.add(identity(storage))) || !(receive ? storage.canReceive() : storage.canExtract())) continue;
            long remaining = amount - moved;
            long changed = receive ? storage.receiveEnergy(remaining, simulate) : storage.extractEnergy(remaining, simulate);
            moved += Math.clamp(changed, 0, remaining);
            if(moved == amount) break;
        }
        return moved;
    }

    private long total(boolean capacity){
        long total = 0;
        Set<Object> seen = indexed ? null : Collections.newSetFromMap(new IdentityHashMap<>());
        for(var storage : current()){
            if(seen != null && !seen.add(identity(storage))) continue;
            long amount = Math.max(0, capacity ? storage.getMaxEnergyStored() : storage.getEnergyStored());
            if(amount > Long.MAX_VALUE - total) return Long.MAX_VALUE;
            total += amount;
        }
        return total;
    }

    private static int bounded(long amount){ return (int)Math.clamp(amount, 0, Integer.MAX_VALUE); }
    private static Object identity(LongEnergyStorage storage){ return storage instanceof Adapter adapter ? adapter.storage() : storage; }

    private record Adapter(IEnergyStorage storage) implements LongEnergyStorage{
        @Override public long receiveEnergy(long amount, boolean simulate){ return storage.receiveEnergy(bounded(amount), simulate); }
        @Override public long extractEnergy(long amount, boolean simulate){ return storage.extractEnergy(bounded(amount), simulate); }
        @Override public long getEnergyStored(){ return storage.getEnergyStored(); }
        @Override public long getMaxEnergyStored(){ return storage.getMaxEnergyStored(); }
        @Override public boolean canExtract(){ return storage.canExtract(); }
        @Override public boolean canReceive(){ return storage.canReceive(); }
    }
}
