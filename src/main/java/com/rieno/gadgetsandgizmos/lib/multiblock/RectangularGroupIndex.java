package com.rieno.gadgetsandgizmos.lib.multiblock;

import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

// Re-form loaded, filled cuboids without retaining levels, block entities or resource contents.
public final class RectangularGroupIndex<K>{
    private static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
    private final int limit;
    private final Map<BlockPos, Group<K>> membership = new HashMap<>();

    public RectangularGroupIndex(int limit){
        if(limit < 1 || limit > 16) throw new IllegalArgumentException("Cuboid limit must be between 1 and 16");
        this.limit = limit;
    }

    public record Group<K>(K key, BlockPos origin, int sizeX, int sizeY, int sizeZ, List<BlockPos> members){
        public Group{ origin = origin.immutable(); members = List.copyOf(members); }
        public int size(){ return members.size(); }
    }

    public Group<K> group(BlockPos pos){ return membership.get(pos); }

    // A null lookup result means unavailable or incompatible; the caller never needs to load chunks.
    public List<Group<K>> rebuild(BlockPos changed, Function<BlockPos, K> lookup){
        Set<BlockPos> candidates = new LinkedHashSet<>();
        Set<Group<K>> previous = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for(int x = 1 - limit; x < limit; x++) for(int y = 1 - limit; y < limit; y++) for(int z = 1 - limit; z < limit; z++){
            BlockPos pos = changed.offset(x,y,z).immutable();
            candidates.add(pos);
            var group = membership.get(pos);
            if(group != null) previous.add(group);
        }
        for(var group : previous) for(var pos : group.members()){
            membership.remove(pos);
            candidates.add(pos);
        }
        Map<K, Set<BlockPos>> families = new LinkedHashMap<>();
        List<BlockPos> sorted = new ArrayList<>(candidates); sorted.sort(ORDER);
        for(var pos : sorted){
            K key = lookup.apply(pos);
            if(key != null) families.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(pos);
        }
        List<Group<K>> result = new ArrayList<>();
        families.forEach((key, positions) -> {
            for(var origin : sorted){
                if(!positions.contains(origin)) continue;
                int bx = 1, by = 1, bz = 1, best = 1;
                for(int x = 1; x <= limit; x++) for(int y = 1; y <= limit; y++) for(int z = 1; z <= limit; z++){
                    int size = x * y * z;
                    if(size <= best || !filled(positions, origin, x,y,z)) continue;
                    bx = x; by = y; bz = z; best = size;
                }
                List<BlockPos> members = new ArrayList<>(best);
                for(int x = 0; x < bx; x++) for(int y = 0; y < by; y++) for(int z = 0; z < bz; z++){
                    BlockPos pos = origin.offset(x,y,z).immutable(); positions.remove(pos); members.add(pos);
                }
                var group = new Group<>(key, origin, bx, by, bz, members);
                for(var pos : members) membership.put(pos, group);
                result.add(group);
            }
        });
        return result;
    }

    private static boolean filled(Set<BlockPos> positions, BlockPos origin, int sx, int sy, int sz){
        for(int x = 0; x < sx; x++) for(int y = 0; y < sy; y++) for(int z = 0; z < sz; z++){
            if(!positions.contains(origin.offset(x,y,z))) return false;
        }
        return true;
    }
}
