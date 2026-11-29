package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector;
import com.rieno.gadgetsandgizmos.lib.util.ReflectionMethods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// Read and configure Propulsion lidars without linking the nightly's implementation classes
public final class PropulsionLidarAccess{
    private static final String LIDAR = "dev.propulsionteam.propulsionsimulated.content.lidar.LidarBlockEntity";
    // LidarDetection flags in their native bit order
    public static final List<String> DETECTIONS = List.of("blocks", "fluids", "non_solid", "see_through",
            "entities", "players", "ships", "own_ship", "precise");
    public static final int FILTER_SLOTS = 14;
    public static final double RANGE = 64.0D;
    // A cached hit older than this has stopped being refreshed, such as a lidar that detects nothing
    private static final long STALE_TICKS = 2L;

    private static volatile Boolean available;
    // On-demand sweeps, kept for the tick they ran in so several ports read one ray
    private static final Map<BlockEntity, Sweep> SWEEPS = new WeakHashMap<>();

    private record Sweep(long tick, @Nullable Object hit){}

    private PropulsionLidarAccess(){}

    // True when the installed Propulsion has lidars
    public static boolean available(){
        Boolean res = available;
        if(res != null) return res;
        try{
            Class.forName(LIDAR, false, PropulsionLidarAccess.class.getClassLoader());
            res = true;
        }catch(ClassNotFoundException | LinkageError ignored){ res = false; }
        available = res;
        return res;
    }

    public record Settings(int detection, boolean exclude, boolean binary, boolean inverted){
        public boolean detects(String id){
            int bit = DETECTIONS.indexOf(id);
            return bit >= 0 && (detection & 1 << bit) != 0;
        }

        public Settings withDetection(String id, boolean enabled){
            int bit = DETECTIONS.indexOf(id);
            if(bit < 0) return this;
            return new Settings(enabled ? detection | 1 << bit : detection & ~(1 << bit), exclude, binary, inverted);
        }

        public Settings withExclude(boolean value){ return new Settings(detection, value, binary, inverted); }
        public Settings withBinary(boolean value){ return new Settings(detection, exclude, value, inverted); }
        public Settings withInverted(boolean value){ return new Settings(detection, exclude, binary, value); }
    }

    // One lidar detection; the type is block, subLevel, player or an entity kind
    public record Hit(double distance, Vec3 position, String type, @Nullable BlockPos blockPos, @Nullable String id,
                      @Nullable String name, @Nullable UUID entityId, @Nullable UUID shipId, @Nullable String shipName){}

    public static boolean isLidar(@Nullable Object target){
        for(Class<?> type = target == null ? null : target.getClass(); type != null; type = type.getSuperclass()){
            if(type.getName().equals(LIDAR)) return true;
        }
        return false;
    }

    // Every lidar on a Sable sublevel
    public static List<BlockEntity> lidars(@Nullable Object subLevel){
        return SubLevelBlockEntityCollector.getBlockEntities(subLevel, PropulsionLidarAccess::isLidar);
    }

    public static Settings settings(BlockEntity lidar){
        return new Settings((int)number(call(lidar, "getDetection"), 0), bool(call(lidar, "isExclude")),
                bool(call(lidar, "isBinary")), bool(call(lidar, "isInverted")));
    }

    public static boolean apply(BlockEntity lidar, Settings settings){
        if(!isLidar(lidar) || lidar.getLevel() == null || lidar.getLevel().isClientSide) return false;
        Method method = ReflectionMethods.find(lidar.getClass(), "applySettings", int.class, boolean.class, boolean.class, boolean.class);
        return invoke(lidar, method, settings.detection(), settings.exclude(), settings.binary(), settings.inverted());
    }

    // The lidar's redstone strength, worked out from the same sweep the hit ports report
    public static int signal(BlockEntity lidar){
        if(ownSweepFresh(lidar)) return (int)number(call(lidar, "getSignal"), 0);
        Level level = lidar.getLevel();
        if(level == null || level.isClientSide) return (int)number(call(lidar, "getSignal"), 0);
        Settings settings = settings(lidar);
        Hit hit = lastHit(lidar);
        int strength = hit == null ? 0 : settings.binary() ? 15 : Mth.clamp(15 - (int)(15.0D * hit.distance() / RANGE), 1, 15);
        return settings.inverted() ? 15 - strength : strength;
    }

    public static @Nullable Direction facing(BlockEntity lidar){
        return call(lidar, "getFacing") instanceof Direction facing ? facing : null;
    }

    public static List<ItemStack> filter(BlockEntity lidar){
        List<ItemStack> res = new ArrayList<>();
        Method method = ReflectionMethods.find(lidar.getClass(), "getFilterStack", int.class);
        for(int slot = 0; slot < FILTER_SLOTS; slot++){
            if(get(lidar, method, slot) instanceof ItemStack stack && !stack.isEmpty()) res.add(stack.copy());
        }
        return res;
    }

    // Replace the filter, clearing the slots past the given stacks
    public static boolean setFilter(BlockEntity lidar, List<ItemStack> stacks){
        if(!isLidar(lidar) || lidar.getLevel() == null || lidar.getLevel().isClientSide) return false;
        Method method = ReflectionMethods.find(lidar.getClass(), "setFilterStack", int.class, ItemStack.class);
        if(method == null) return false;
        for(int slot = 0; slot < FILTER_SLOTS; slot++){
            ItemStack stack = slot < stacks.size() && stacks.get(slot) != null ? stacks.get(slot) : ItemStack.EMPTY;
            invoke(lidar, method, slot, stack);
        }
        return true;
    }

    // The latest hit from the lidar's own settings and filter, or null when it currently sees nothing
    public static @Nullable Hit lastHit(BlockEntity lidar){
        Level level = lidar.getLevel();
        if(level == null || !isLidar(lidar)) return null;
        if(ownSweepFresh(lidar)) return convert(((LidarHitCache)lidar).gadgetsngizmos$lidarHit());
        // The lidar's own sweep has not been seen lately, so cast its redstone ray now on the server thread
        if(level.isClientSide || level.getServer() == null || !level.getServer().isSameThread()) return null;
        long now = level.getGameTime();
        Sweep sweep;
        synchronized(SWEEPS){ sweep = SWEEPS.get(lidar); }
        if(sweep == null || sweep.tick() != now){
            sweep = new Sweep(now, sweep(lidar));
            synchronized(SWEEPS){ SWEEPS.put(lidar, sweep); }
        }
        return convert(sweep.hit());
    }

    // The lidar's own tick recorded its sweep within the last couple of ticks
    private static boolean ownSweepFresh(BlockEntity lidar){
        if(!(lidar instanceof LidarHitCache cache) || lidar.getLevel() == null) return false;
        long tick = cache.gadgetsngizmos$lidarHitTick();
        return tick != Long.MIN_VALUE && lidar.getLevel().getGameTime() - tick <= STALE_TICKS;
    }

    // Cast the ray the lidar's redstone output uses, with its detection settings and filter
    private static @Nullable Object sweep(BlockEntity lidar){
        Settings settings = settings(lidar);
        if(!settings.detects("blocks") && !settings.detects("entities") && !settings.detects("players")) return null;
        Object options = call(lidar, "redstoneOptions");
        if(options == null) return null;
        return get(lidar, ReflectionMethods.find(lidar.getClass(), "raycast", options.getClass()), options);
    }

    private static @Nullable Hit convert(@Nullable Object raw){
        if(raw == null) return null;
        double distance = number(call(raw, "distance"), Double.NaN);
        if(!(call(raw, "position") instanceof Vec3 position) || !Double.isFinite(distance)) return null;
        BlockPos blockPos = call(raw, "blockPos") instanceof BlockPos pos ? pos.immutable() : null;
        Object subLevel = call(raw, "subLevel");
        UUID shipId = call(subLevel, "getUniqueId") instanceof UUID id ? id : null;
        String shipName = call(subLevel, "getName") instanceof String name ? name : null;
        boolean ship = bool(call(raw, "ship"));
        if(call(raw, "state") instanceof BlockState state){
            String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            return new Hit(distance, position, ship ? "subLevel" : "block", blockPos, id, null, null, shipId, shipName);
        }
        Object entity = call(raw, "entity");
        if(entity != null){
            String kind = call(entity, "kind") instanceof String value ? value : "entity";
            String type = call(entity, "type") instanceof String value ? value : null;
            String name = call(entity, "name") instanceof String value ? value : null;
            UUID entityId = call(entity, "id") instanceof UUID value ? value : null;
            return new Hit(distance, position, kind, blockPos, type, name, entityId, shipId, shipName);
        }
        return new Hit(distance, position, ship ? "subLevel" : "unknown", blockPos, null, null, null, shipId, shipName);
    }

    private static @Nullable Object call(@Nullable Object target, String name){
        if(target == null) return null;
        return get(target, ReflectionMethods.find(target.getClass(), name, 0));
    }

    private static @Nullable Object get(Object target, @Nullable Method method, Object... args){
        if(method == null) return null;
        try{ return method.invoke(target, args); }
        catch(ReflectiveOperationException | IllegalArgumentException ignored){ return null; }
    }

    private static boolean invoke(Object target, @Nullable Method method, Object... args){
        if(method == null) return false;
        try{
            method.invoke(target, args);
            return true;
        }catch(ReflectiveOperationException | IllegalArgumentException ignored){ return false; }
    }

    private static double number(@Nullable Object value, double fallback){ return value instanceof Number num ? num.doubleValue() : fallback; }
    private static boolean bool(@Nullable Object value){ return value instanceof Boolean flag && flag; }
}
