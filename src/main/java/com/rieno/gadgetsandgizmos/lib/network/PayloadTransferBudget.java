package com.rieno.gadgetsandgizmos.lib.network;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Reserve bounded transport bytes and allow at most one outstanding update for a publication key. */
public final class PayloadTransferBudget<K>{
    private final long limit;
    private final Map<K, Integer> pending = new HashMap<>();
    private long bytes;

    public PayloadTransferBudget(long limit){
        if(limit < 1) throw new IllegalArgumentException("A positive transfer budget is required");
        this.limit = limit;
    }

    public boolean ready(K key){ return !pending.containsKey(key) && bytes < limit; }

    public boolean canReserve(K key, int size){ return size >= 0 && size <= limit && !pending.containsKey(key) && bytes <= limit - size; }

    public boolean reserve(K key, int size){
        Objects.requireNonNull(key, "key");
        if(!canReserve(key, size)) return false;
        pending.put(key, size);
        bytes += size;
        return true;
    }

    public void release(K key){ Integer size = pending.remove(key); if(size != null) bytes -= size; }
    public long bytes(){ return bytes; }
    public int pending(){ return pending.size(); }
    public void clear(){ pending.clear(); bytes = 0; }
}
