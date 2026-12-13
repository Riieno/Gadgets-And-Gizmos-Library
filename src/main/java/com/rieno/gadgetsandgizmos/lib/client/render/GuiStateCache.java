package com.rieno.gadgetsandgizmos.lib.client.render;

import java.util.Objects;
import java.util.function.IntSupplier;

// Sample expensive GUI state only at its update cadence, retaining the value between world draws
public final class GuiStateCache{
    private Object source;
    private long next = Long.MIN_VALUE;
    private int value;

    public int sample(long now, long intervalMillis, Object source, IntSupplier supplier){
        if(now >= next || !Objects.equals(this.source, source)){
            value = supplier.getAsInt();
            this.source = source;
            next = now + Math.max(1, intervalMillis);
        }
        return value;
    }

    public void invalidate(){ next = Long.MIN_VALUE; }
}
