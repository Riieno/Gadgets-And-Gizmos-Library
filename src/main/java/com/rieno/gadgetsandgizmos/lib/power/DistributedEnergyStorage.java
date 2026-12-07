package com.rieno.gadgetsandgizmos.lib.power;

import java.util.List;
import java.util.Objects;
import java.util.function.LongUnaryOperator;
import java.util.function.ObjLongConsumer;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

// Keep exact totals while the owning mod persists energy on individual multiblock members
public final class DistributedEnergyStorage<T> implements LongEnergyStorage{
    private final Supplier<List<T>> members;
    private final ToLongFunction<T> read;
    private final ObjLongConsumer<T> write;
    private final LongUnaryOperator capacity;
    private List<T> snapshot;
    private long stored, maximum, space, memberCapacity;
    private int receiveCursor, extractCursor;

    // Membership must be an immutable snapshot replaced whenever a member loads, unloads or reforms
    public DistributedEnergyStorage(Supplier<List<T>> members, ToLongFunction<T> read,
                                    ObjLongConsumer<T> write, LongUnaryOperator capacity){
        this.members = Objects.requireNonNull(members);
        this.read = Objects.requireNonNull(read);
        this.write = Objects.requireNonNull(write);
        this.capacity = Objects.requireNonNull(capacity);
    }

    // Call after an external saved-data change; ordinary mutations go through this storage
    public void invalidate(){ snapshot = null; }

    private List<T> refresh(){
        List<T> current = members.get();
        if(current == snapshot) return current;
        maximum = current.isEmpty() ? 0 : Math.max(0, capacity.applyAsLong(current.size()));
        memberCapacity = current.isEmpty() ? 0 : maximum / current.size() + (maximum % current.size() == 0 ? 0 : 1);
        long total = 0, available = 0;
        for(T member : current){
            long amount = Math.max(0, read.applyAsLong(member));
            total = amount > Long.MAX_VALUE - total ? Long.MAX_VALUE : total + amount;
            long room = Math.max(0, memberCapacity - amount);
            available = room > Long.MAX_VALUE - available ? Long.MAX_VALUE : available + room;
        }
        stored = total;
        space = available;
        receiveCursor = extractCursor = 0;
        snapshot = current;
        return current;
    }

    @Override public long getEnergyStored(){ refresh(); return stored; }
    @Override public long getMaxEnergyStored(){ refresh(); return maximum; }
    @Override public boolean canExtract(){ return true; }
    @Override public boolean canReceive(){ return true; }

    @Override public long receiveEnergy(long amount, boolean simulate){
        if(amount <= 0) return 0;
        List<T> current = refresh();
        long accepted = Math.min(amount, Math.min(space, Math.max(0, maximum - stored)));
        if(simulate || accepted == 0) return accepted;
        long remaining = accepted;
        for(int idx = receiveCursor; idx < current.size(); idx++){
            T member = current.get(idx);
            long energy = Math.max(0, read.applyAsLong(member));
            long inserted = Math.min(remaining, Math.max(0, memberCapacity - energy));
            if(inserted == 0){ receiveCursor = idx + 1; continue; }
            stored += inserted;
            space -= inserted;
            extractCursor = Math.min(extractCursor, idx);
            receiveCursor = energy + inserted >= memberCapacity ? idx + 1 : idx;
            write.accept(member, energy + inserted);
            remaining -= inserted;
            if(remaining == 0) break;
        }
        return accepted - remaining;
    }

    @Override public long extractEnergy(long amount, boolean simulate){
        if(amount <= 0) return 0;
        List<T> current = refresh();
        long requested = Math.min(amount, stored);
        if(simulate || requested == 0) return requested;
        long remaining = requested;
        for(int idx = extractCursor; idx < current.size(); idx++){
            T member = current.get(idx);
            long energy = Math.max(0, read.applyAsLong(member));
            long removed = Math.min(remaining, energy);
            if(removed == 0){ extractCursor = idx + 1; continue; }
            stored -= removed;
            space += Math.max(0, memberCapacity - (energy - removed)) - Math.max(0, memberCapacity - energy);
            receiveCursor = Math.min(receiveCursor, idx);
            extractCursor = energy == removed ? idx + 1 : idx;
            write.accept(member, energy - removed);
            remaining -= removed;
            if(remaining == 0) break;
        }
        return requested - remaining;
    }
}
