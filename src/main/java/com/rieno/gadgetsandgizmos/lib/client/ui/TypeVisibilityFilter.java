package com.rieno.gadgetsandgizmos.lib.client.ui;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

// Keep mutually exclusive visibility lists; an empty allowlist accepts every unblocked type
public final class TypeVisibilityFilter<T>{
    private final Set<T> allowed = new LinkedHashSet<>(), blocked = new LinkedHashSet<>();
    private final Set<T> allowedView = Collections.unmodifiableSet(allowed), blockedView = Collections.unmodifiableSet(blocked);

    public Set<T> allowed(){ return allowedView; }
    public Set<T> blocked(){ return blockedView; }
    public boolean visible(T type){ return !blocked.contains(type) && (allowed.isEmpty() || allowed.contains(type)); }
    public boolean contains(T type, boolean allowlist){ return (allowlist ? allowed : blocked).contains(type); }
    public void add(T type, boolean allowlist){
        if(type == null) return;
        (allowlist ? blocked : allowed).remove(type);
        (allowlist ? allowed : blocked).add(type);
    }
    public void remove(T type, boolean allowlist){ (allowlist ? allowed : blocked).remove(type); }
    public void clear(boolean allowlist){ (allowlist ? allowed : blocked).clear(); }

    // Return whether the visible scene needs invalidating, without copying unchanged lists
    public boolean replace(Collection<T> allowlist, Collection<T> blacklist){
        if(allowed.equals(allowlist) && blocked.equals(blacklist)) return false;
        Set<T> nextAllowed = allowlist == null ? Set.of() : new LinkedHashSet<>(allowlist);
        Set<T> nextBlocked = blacklist == null ? Set.of() : new LinkedHashSet<>(blacklist);
        allowed.clear(); allowed.addAll(nextAllowed);
        blocked.clear(); blocked.addAll(nextBlocked);
        allowed.removeAll(blocked);
        return true;
    }
}
