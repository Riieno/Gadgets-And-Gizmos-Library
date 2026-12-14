package com.rieno.gadgetsandgizmos.lib.shipping;

// Shared connector handoff, native capture telemetry and progress rules for automated and interactive docking
public final class ConnectorCapture{
    public static final long STALL_TICKS = 1200;
    public static final long PROCEDURE_TICKS = 6000;
    public static final double MAGNETIC_RANGE = 4;
    public static final double MAGNETIC_ALIGNMENT = 0.5;
    public static final int RETRIES_PER_CONNECTOR = 3;
    public static final long RETRY_COOLDOWN_TICKS = 600;

    private ConnectorCapture(){}

    public record Observation(boolean accepted, boolean waiting, boolean powered, boolean paired,
                              boolean locked, double distance, double alignment){
        public boolean magnetic(){ return powered && paired && distance <= MAGNETIC_RANGE && alignment >= MAGNETIC_ALIGNMENT; }
        public static Observation unavailable(){ return new Observation(true, true, false, false, false, Double.POSITIVE_INFINITY, -1); }
        public static Observation rejected(){ return new Observation(false, false, false, false, false, Double.POSITIVE_INFINITY, -1); }
    }

    public interface Host{
        boolean ready();
        boolean prepare();
        boolean issueControl();
        Observation powerAndObserve();
        void magnetic(boolean active);
    }

    // Replace transit before powering a connector can change its geometry or begin magnetic capture
    public static Observation tick(Host host){
        if(!host.ready() || !host.prepare()) return Observation.unavailable();
        if(!host.issueControl()) return Observation.rejected();
        Observation observation = host.powerAndObserve();
        host.magnetic(observation.magnetic());
        return observation;
    }

    public static final class Progress{
        private long started = Long.MIN_VALUE;
        private long progressed = Long.MIN_VALUE;
        private double distance = Double.POSITIVE_INFINITY;
        private double alignment = -1;

        public void reset(){ started = progressed = Long.MIN_VALUE; distance = Double.POSITIVE_INFINITY; alignment = -1; }

        // Alignment is progress too; slow heavy ships must not time out while rotating toward a connector
        public boolean expired(long tick, Observation observation, long stallTicks, long procedureTicks){
            if(started == Long.MIN_VALUE || tick < started){ started = progressed = tick; }
            if(observation.waiting()){ started = progressed = tick; return false; }
            if(Double.isFinite(observation.distance()) && observation.distance() + 0.05 < distance){
                distance = observation.distance(); progressed = tick;
            }
            if(Double.isFinite(observation.alignment()) && observation.alignment() > alignment + 0.01){
                alignment = observation.alignment(); progressed = tick;
            }
            return !observation.locked() && (tick - progressed > stallTicks || tick - started > procedureTicks);
        }
    }
}
