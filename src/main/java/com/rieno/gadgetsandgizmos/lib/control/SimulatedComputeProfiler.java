package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.graph.GraphNodeDefinition;
import java.util.HashMap;
import java.util.Map;

// Fixed reference costs are gameplay units, independent of the machine or diagnostic profiler
public final class SimulatedComputeProfiler{
    public static final long MAX_LOAD = 1_000_000_000_000L;
    public static final double DEFAULT_WORK_MULTIPLIER = 24;
    public static final int LOAD_WINDOW = 20;
    // Apply the baseline rebalance when caching, including worlds retaining an existing multiplier
    private static final double SAVED_WORK_SCALE = .15;

    // Built once from saved topology and payloads; sampling never visits a node, wire or value
    public record Workload(long work, long seed){
        public static final Workload EMPTY = new Workload(0,0);
        public long sample(long tick, double multiplier){
            if(work <= 0) return 0;
            long interval = Math.floorDiv(tick,20);
            double fraction = Math.floorMod(tick,20)/20.0;
            double blend = fraction*fraction*(3-2*fraction);
            double from = noise(seed+interval), to = noise(seed+interval+1);
            double variation = .98+.04*(from+(to-from)*blend);
            return (long)Math.min(MAX_LOAD,calibratedLoad(work,multiplier)*variation);
        }
    }
    public static Workload graphWork(int activeNodes,int passiveNodes,int connections,long dataBytes,long scriptWork,long seed){
        if(activeNodes < 0 || passiveNodes < 0 || connections < 0 || dataBytes < 0 || scriptWork < 0)
            throw new IllegalArgumentException("Invalid saved graph workload");
        long nodes = add(multiply(activeNodes,4000),multiply(passiveNodes,2000));
        long wires = multiply(connections,1000);
        long data = multiply((Math.min(MAX_LOAD,dataBytes)+31)/32,125);
        return new Workload(calibratedLoad(add(add(nodes,wires),add(data,scriptWork)),SAVED_WORK_SCALE),seed);
    }
    public static Workload scmWork(ScmWork work,long seed){ return new Workload(calibratedLoad(scmLoad(work),SAVED_WORK_SCALE),seed); }
    private static double noise(long seed){
        long value = seed+0x9E3779B97F4A7C15L;
        value = (value^(value>>>30))*0xBF58476D1CE4E5B9L;
        value = (value^(value>>>27))*0x94D049BB133111EBL;
        return ((value^(value>>>31))>>>11)*0x1.0p-53;
    }
    private static final Map<String, Long> NODE_BASELINES = new HashMap<>();
    private static final Map<String, Long> CATEGORY_BASELINES = Map.ofEntries(
            Map.entry("core", 1000L), Map.entry("events", 1000L), Map.entry("logic", 1500L),
            Map.entry("math", 2000L), Map.entry("mathematics", 2000L), Map.entry("variables", 1500L),
            Map.entry("strings", 4000L), Map.entry("collections", 8000L), Map.entry("world", 16000L),
            Map.entry("ship", 12000L), Map.entry("ship_control", 12000L), Map.entry("display", 8000L),
            Map.entry("sensors", 8000L), Map.entry("lua", 2000L));
    private long load;
    public void beginTick(){ load = 0; }
    public void instruction(long baseline){ load = add(load, Math.max(0, baseline)); }
    public long loadNanos(){ return load; }

    // Explicit integration baselines can specialize any node without sampling the local CPU
    public static synchronized void registerNodeBaseline(String id, long nanos){
        if(id == null || id.isBlank() || nanos < 0 || nanos > MAX_LOAD) throw new IllegalArgumentException("Invalid simulated node baseline");
        Long previous = NODE_BASELINES.putIfAbsent(id, nanos);
        if(previous != null && previous != nanos) throw new IllegalStateException("Conflicting simulated node baseline: " + id);
    }
    public static synchronized long nodeBaseline(GraphNodeDefinition node){
        if(node == null) return 2000;
        return NODE_BASELINES.computeIfAbsent(node.id(), id -> {
            return CATEGORY_BASELINES.getOrDefault(node.category(), 4000L);
        });
    }
    public static long add(long a, long b){ return Math.min(MAX_LOAD, Math.min(MAX_LOAD, Math.max(0, a)) + Math.min(MAX_LOAD, Math.max(0, b))); }
    // Apply gameplay calibration once after summing graph or SCM work
    public static long calibratedLoad(long work, double multiplier){
        if(!Double.isFinite(multiplier) || multiplier <= 0) throw new IllegalArgumentException("Invalid simulated work multiplier");
        return (long)Math.min(MAX_LOAD, Math.max(0, work) * multiplier);
    }
    private static long multiply(long a, long b){ return a <= 0 || b <= 0 ? 0 : a > MAX_LOAD / b ? MAX_LOAD : a * b; }

    public record ScmWork(int actuators, int bearings, int sublevels, int routes, boolean initializing, int aerodynamicSurfaces){
        public ScmWork(int actuators, int bearings, int sublevels, int routes, boolean initializing){
            this(actuators,bearings,sublevels,routes,initializing,0);
        }
    }
    public static long scmLoad(ScmWork work){
        long load = work.initializing() ? 20000 : 5000;
        load = add(load, multiply(Math.max(0, work.actuators()), 8000));
        load = add(load, multiply(Math.max(0, work.bearings()), 12000));
        load = add(load, multiply(Math.max(0, work.sublevels()), 4000));
        load = add(load, multiply(Math.max(0, work.aerodynamicSurfaces()), 4000));
        return add(load, multiply(Math.max(0, work.routes()), 32000));
    }

    public record LuaComplexity(long instructions, long calls, long loadNanos){}
    // Scan source once when it changes; bounded loop estimates add work without multiplying nested bodies
    public static LuaComplexity luaComplexity(String source){
        if(source == null || source.isBlank()) return new LuaComplexity(0, 0, 0);
        long tokens = 0, calls = 0, loops = 0;
        int length = source.length();
        for(int idx = 0; idx < length;){
            char chr = source.charAt(idx);
            if(chr == '-' && idx + 1 < length && source.charAt(idx + 1) == '-'){
                idx += 2;
                while(idx < length && source.charAt(idx) != '\n') idx++;
            }else if(chr == '\'' || chr == '"'){
                tokens++; char quote = chr; idx++;
                while(idx < length){
                    char next = source.charAt(idx++);
                    if(next == '\\' && idx < length) idx++;
                    else if(next == quote) break;
                }
            }else if(Character.isLetterOrDigit(chr) || chr == '_'){
                int start = idx++;
                while(idx < length && (Character.isLetterOrDigit(source.charAt(idx)) || source.charAt(idx) == '_')) idx++;
                tokens++;
                if(source.regionMatches(start,"for",0,3) && idx - start == 3) loops += loopIterations(source,idx);
                else if(source.regionMatches(start,"while",0,5) && idx - start == 5
                        || source.regionMatches(start,"repeat",0,6) && idx - start == 6) loops += 32;
            }else{
                if(!Character.isWhitespace(chr)){ tokens++; if(chr == '(') calls++; }
                idx++;
            }
        }
        long load = add(1000, add(multiply(tokens,125), add(multiply(calls,1000),multiply(loops,500))));
        return new LuaComplexity(tokens,calls,load);
    }
    private static long loopIterations(String source,int start){
        String header = source.substring(start,Math.min(source.length(),start+128));
        int body = header.indexOf("do"), equals = header.indexOf('=');
        if(body < 0 || equals < 0 || equals > body) return 32;
        String[] bounds = header.substring(equals+1,body).split(",",3);
        if(bounds.length < 2) return 32;
        try{
            double first = Double.parseDouble(bounds[0].trim()), last = Double.parseDouble(bounds[1].trim());
            double step = bounds.length > 2 ? Double.parseDouble(bounds[2].trim()) : 1;
            if(!Double.isFinite(first) || !Double.isFinite(last) || !Double.isFinite(step) || step == 0) return 32;
            return (long)Math.clamp(Math.floor((last-first)/step)+1,0,256);
        }catch(NumberFormatException error){ return 32; }
    }
}
