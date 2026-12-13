package com.rieno.gadgetsandgizmos.lib.shipping;

import java.util.Optional;

// Retain a navigation request while its host docks and replenishes fuel
public final class RefuelingDiversion<C, D>{
    public interface Host<C, D>{
        boolean start(D dock);
        boolean pending();
        boolean docked();
        void replenish(D dock);
        boolean ready(C command);
        void cancel();
    }
    private C command;
    private D dock;

    public boolean active(){ return command != null; }
    public C command(){ return command; }
    public void update(C command){ if(active()) this.command = java.util.Objects.requireNonNull(command); }

    public boolean start(C command, D dock, Host<C, D> host){
        java.util.Objects.requireNonNull(command);
        java.util.Objects.requireNonNull(dock);
        if(active()) return false;
        this.command = command;
        this.dock = dock;
        if(host.start(dock)) return true;
        this.command = null;
        this.dock = null;
        return false;
    }

    // Failed docking resumes the saved request so the host can select another service dock
    public Optional<C> tick(Host<C, D> host){
        if(!active()) return Optional.empty();
        if(host.docked()){
            host.replenish(dock);
            if(!host.ready(command)) return Optional.empty();
        }else if(host.pending()) return Optional.empty();
        C resume = command;
        command = null;
        dock = null;
        return Optional.of(resume);
    }

    public void cancel(Host<C, D> host){
        if(active()) host.cancel();
        command = null;
        dock = null;
    }
}
