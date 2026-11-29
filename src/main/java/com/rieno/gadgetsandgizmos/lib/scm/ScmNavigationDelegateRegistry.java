package com.rieno.gadgetsandgizmos.lib.scm;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

// Let an integration's own autopilot fly an SCM navigation command instead of the SCM's control loop
public final class ScmNavigationDelegateRegistry{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Map<ResourceLocation, Delegate> ENTRIES = new LinkedHashMap<>();
    // Delegate currently flying for each host
    private static final Map<BlockEntity, Delegate> OWNERS = new WeakHashMap<>();

    private ScmNavigationDelegateRegistry(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Register one optional autopilot under its owning namespace
    public static synchronized void register(ResourceLocation id, Delegate delegate){
        if(ENTRIES.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(delegate)) != null){
            throw new IllegalStateException("Duplicate navigation delegate: " + id);
        }
    }

    // Hand the request to the delegate already flying for this host, or to the first one that accepts it
    public static synchronized State navigate(Request request){
        if(request == null || request.host() == null) return State.UNSUPPORTED;
        Delegate owner = OWNERS.get(request.host());
        if(owner != null){
            State res = owner.navigate(request);
            if(res != State.UNSUPPORTED) return res;
            owner.release(request.host());
            OWNERS.remove(request.host());
        }
        for(Delegate delegate : List.copyOf(ENTRIES.values())){
            if(delegate == owner) continue;
            State res = delegate.navigate(request);
            if(res == State.UNSUPPORTED) continue;
            OWNERS.put(request.host(), delegate);
            return res;
        }
        return State.UNSUPPORTED;
    }

    // Stop any delegated flight for this host
    public static synchronized void release(BlockEntity host){
        if(host == null) return;
        Delegate owner = OWNERS.remove(host);
        if(owner != null) owner.release(host);
    }

    // Check whether a delegate is currently flying for this host
    public static synchronized boolean isDelegated(BlockEntity host){
        return host != null && OWNERS.containsKey(host);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // An autopilot able to take over flight toward a world position
    public interface Delegate{
        // Start or continue flying toward the target, or report that this craft is not supported
        State navigate(Request request);

        // Cancel the delegated flight and return control to the host
        void release(BlockEntity host);
    }

    // One navigation command and the bodies that make up the controlled craft
    public record Request(BlockEntity host, ServerLevel level, Collection<UUID> bodyIds, Vec3 target,
                          double maxSpeed, double tolerance){
        public Request{
            bodyIds = bodyIds == null ? List.of() : List.copyOf(bodyIds);
        }
    }

    // ACTIVE: the delegate drives its own actuators, so the host releases them
    // STEERING: the delegate publishes its wrench through ScmWrenchSourceRegistry, so the host keeps allocating it
    public enum State{ UNSUPPORTED, ACTIVE, STEERING, ARRIVED }
}
