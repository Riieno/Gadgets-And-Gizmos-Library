package com.rieno.gadgetsandgizmos.lib.config;

// Reconcile two editable aliases while a parent feature can force both off
public final class LinkedBooleanSettings{
    private boolean initialized;
    private boolean value;

    // Initial enabled aliases are retained; subsequent edits on either side propagate
    public synchronized boolean resolve(boolean parentEnabled, boolean first, boolean second){
        boolean next = parentEnabled && (!initialized ? first || second : first != value ? first : second);
        initialized = true;
        value = next;
        return next;
    }

    public synchronized void reset(){ initialized = false; value = false; }
}
