package com.rieno.gadgetsandgizmos.lib.graph;

// Distinguish an explicit execution pulse from an internal update to a retained request
public enum CommandSubmission{
    PULSE,
    REFRESH;

    public boolean retainsExisting(boolean sameRequest, boolean active, boolean completed){
        return this == REFRESH && sameRequest && (active || completed);
    }
}
