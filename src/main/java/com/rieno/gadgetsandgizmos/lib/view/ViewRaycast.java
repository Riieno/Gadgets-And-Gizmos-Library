package com.rieno.gadgetsandgizmos.lib.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.geometry.RayBounds;
import com.rieno.gadgetsandgizmos.lib.physics.EntityTelemetryApi;
import com.rieno.gadgetsandgizmos.lib.probe.LoadedTerrainAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Query loaded world and SubLevel geometry with one common hit contract
public final class ViewRaycast{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                            CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public static final double MAX_LENGTH = 1024.0D;
    public static final int MAX_RAYS = 64;

    public record Trace(Level level, Vec3 start, Vec3 end, double range, Filter filter,
                        @Nullable ViewReference excluded, boolean entities, @Nullable UUID ignored, boolean interaction){}
    public interface Provider{
        Result trace(Trace request);
        GraphValue details(Result hit, Level level, ViewPose lens, double range);
        default boolean isBearing(Level level, UUID id){ return false; }
    }
    private static final Provider VANILLA = new VanillaViewRaycast();
    private static volatile Provider provider = VANILLA;
    public static synchronized void register(Provider val){
        java.util.Objects.requireNonNull(val, "provider");
        if(provider != VANILLA && provider != val) throw new IllegalStateException("A view raycast provider is already registered");
        provider = val;
    }


/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                            FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Prevent construction of the query facade
    private ViewRaycast(){}

    // Trace a deterministic sample across the lens field of view
    public static Result trace(Level level, ViewPose pose, double length, Filter filter,
                               @Nullable ViewReference excluded, int sample, int count){
        return trace(level, pose, length, filter, excluded, sample, count, true);
    }
    // Trace surface geometry without querying entities for projected lighting
    public static Result traceBlocks(Level level, ViewPose pose, double length,
                                     @Nullable ViewReference excluded, int sample, int count){
        return trace(level, pose, length, new Filter(com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.hasSubLevels()
                        ? Set.of("blocks", "sub_levels") : Set.of("blocks"), true),
                excluded, sample, count, false);
    }
    // Confirm a candidate direction against the same filtered world and SubLevel geometry
    public static Result traceToward(Level level, Vec3 start, Vec3 target, double length, Filter filter,
                                     @Nullable ViewReference excluded){
        Vec3 dir = target.subtract(start);
        if(!Double.isFinite(dir.lengthSqr()) || dir.lengthSqr() < 1.0E-12) return Result.miss(start, 0);
        double range = Double.isFinite(length) ? Math.clamp(length, 0, MAX_LENGTH) : 0;
        Vec3 end = start.add(dir.normalize().scale(range));
        return traceSegment(level, start, end, range, filter, excluded, true);
    }
    // Share loaded terrain traversal between sensing and surface projection
    private static Result trace(Level level, ViewPose pose, double length, Filter filter,
                                @Nullable ViewReference excluded, int sample, int count, boolean entities){
        double range = Double.isFinite(length) ? Math.clamp(length, 0, MAX_LENGTH) : 0;
        Vec3 dir = sampleDirection(pose, sample, Math.clamp(count, 1, MAX_RAYS));
        Vec3 start = pose.position();
        Vec3 end = start.add(dir.scale(range));
        return traceSegment(level, start, end, range, filter, excluded, entities);
    }
    // Share the loaded-space walk without changing ordinary lens sample directions
    private static Result traceSegment(Level level, Vec3 start, Vec3 end, double range, Filter filter,
                                       @Nullable ViewReference excluded, boolean entities){
        return traceSegment(level, start, end, range, filter, excluded, entities, null);
    }

    // Omit the entity carrying a lens so its eye does not raycast against its own bounds
    public static Result trace(Level level, ViewPose pose, double length, Filter filter,
                               @Nullable ViewReference excluded, int sample, int count, @Nullable UUID ignored){
        double range = Double.isFinite(length) ? Math.clamp(length, 0, MAX_LENGTH) : 0;
        Vec3 end = pose.position().add(sampleDirection(pose, sample, Math.clamp(count, 1, MAX_RAYS)).scale(range));
        return traceSegment(level, pose.position(), end, range, filter, excluded, true, ignored);
    }

    private static Result traceSegment(Level level, Vec3 start, Vec3 end, double range, Filter filter,
                                       @Nullable ViewReference excluded, boolean entities, @Nullable UUID ignored){
        return traceSegment(level, start, end, range, filter, excluded, entities, ignored, false);
    }
    // Include native interaction shapes such as wheel rims without changing sensor or light rays
    public static Result traceInteraction(Level level, ViewPose pose, double length, Filter filter,
                                          @Nullable ViewReference excluded, @Nullable UUID ignored){
        double range = Double.isFinite(length) ? Math.clamp(length, 0, MAX_LENGTH) : 0;
        return traceSegment(level, pose.position(), pose.position().add(pose.forward().scale(range)), range,
                filter, excluded, true, ignored, true);
    }
    private static Result traceSegment(Level level, Vec3 start, Vec3 end, double range, Filter filter,
                                       @Nullable ViewReference excluded, boolean entities, @Nullable UUID ignored, boolean interaction){
        return provider.trace(new Trace(level, start, end, range, filter, excluded, entities, ignored, interaction));
    }

    // Distribute additional rays around the central lens ray
    public static Vec3 sampleDirection(ViewPose pose, int sample, int count){
        if(sample <= 0 || count <= 1) return pose.forward();
        double radius = Math.sqrt(sample / (double) Math.max(1, count - 1));
        double angle = sample * 2.399963229728653D;
        double spread = Math.tan(Math.toRadians(pose.fov() * 0.5D)) * radius;
        var dir = pose.orientation().transform(new org.joml.Vector3d(
                Math.cos(angle) * spread, Math.sin(angle) * spread, -1)).normalize();
        return new Vec3(dir.x, dir.y, dir.z);
    }

    // Compare shape and entity hits in one loaded coordinate space


    // Keep neighboring shape reads inside immediately available chunks
    static record LoadedBlocks(Level level, LoadedTerrainAccess terrain) implements BlockGetter{
        // Read block entities only after their owning chunk is available
        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos){
            return terrain.blockState(pos) == null ? null : level.getBlockEntity(pos);
        }
        // Treat unavailable neighbors as empty geometry
        @Override
        public BlockState getBlockState(BlockPos pos){
            BlockState state = terrain.blockState(pos);
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }
        // Resolve fluid geometry from the same loaded state
        @Override
        public FluidState getFluidState(BlockPos pos){ return getBlockState(pos).getFluidState(); }
        // Retain the owning level's build height
        @Override
        public int getHeight(){ return level.getHeight(); }
        // Retain the owning level's minimum build height
        @Override
        public int getMinBuildHeight(){ return level.getMinBuildHeight(); }
    }

    // Identify independently selectable ray target categories
    public enum Category{
        SUB_LEVELS("sub_levels", "Sub-levels"),
        BEARINGS("bearings", "Bearings"),
        PASSIVE_MOBS("passive_mobs", "Passive Mobs"),
        HOSTILE_MOBS("hostile_mobs", "Hostile Mobs"),
        PLAYERS("players", "Players"),
        BLOCKS("blocks", "Blocks");

        private final String id;
        private final String label;
        // Retain the saved category identifier and its selector label
        Category(String id, String label){ this.id = id; this.label = label; }
        // Get the stable graph and saved filter identifier
        public String id(){ return id; }
        // Get the category's selector label
        public String label(){ return label; }
        // List selector identifiers in their presentation order
        public static java.util.List<String> optionIds(){
            return java.util.Arrays.stream(values())
                    .filter(val -> (val != SUB_LEVELS && val != BEARINGS) || com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.hasSubLevels())
                    .map(Category::id).toList();
        }
        // Resolve a saved identifier or a human readable category name
        public static @Nullable Category find(String val){
            for(Category category : values()){
                if(category.id.equalsIgnoreCase(val) || category.label.equalsIgnoreCase(val)) return category;
            }
            return null;
        }
    }

    // Match independent allow/deny rules while retaining legacy filter entries
    public record Filter(Set<String> entries, boolean allowlist){
        public Filter{ entries = Set.copyOf(entries); }

        // Accept text and graph lists, including saved category labels
        public static Filter fromValue(GraphValue val, boolean allowlist){
            Set<String> entries = new java.util.LinkedHashSet<>();
            Iterable<?> values = val.value() instanceof Iterable<?> list ? list : java.util.List.of(val.asString());
            for(Object item : values){
                String text = item instanceof GraphValue entry ? entry.asString() : String.valueOf(item);
                for(String part : text.split("[,;]+")){
                    String entry = part.strip();
                    String prefix = entry.startsWith("allow:") ? "allow:" : entry.startsWith("deny:") ? "deny:" : "";
                    Category category = Category.find(entry.substring(prefix.length()));
                    if(category != null){ entries.add(prefix + category.id()); continue; }
                    for(String token : entry.split("\\s+")) if(!token.isBlank()) entries.add(token);
                }
            }
            return new Filter(entries, allowlist);
        }

        // Report the effective category choice, including old allowlists and blacklists
        public boolean allowsCategory(Category category){
            Boolean rule = rule(category.id());
            if(rule != null) return rule;
            if(category == Category.BEARINGS && !entries.contains(category.id())) return allowsCategory(Category.SUB_LEVELS);
            return allowlist == entries.contains(category.id());
        }

        // Change one choice without dropping custom IDs, tags or old filter settings
        public Filter withCategory(Category category, boolean allow){
            Set<String> next = new java.util.LinkedHashSet<>(entries);
            next.remove("allow:" + category.id());
            next.remove("deny:" + category.id());
            next.add((allow ? "allow:" : "deny:") + category.id());
            return new Filter(next, allowlist);
        }

        public String asText(){ return entries.stream().sorted().collect(java.util.stream.Collectors.joining(",")); }

        private @Nullable Boolean rule(String entry){
            if(entries.contains("deny:" + entry)) return false;
            return entries.contains("allow:" + entry) ? Boolean.TRUE : null;
        }

        // Bearing choices take precedence over the broader Sub-levels category
        private boolean accepts(java.util.function.Predicate<String> match, boolean bearing){
            Boolean bearingRule = bearing ? rule(Category.BEARINGS.id()) : null;
            boolean allowed = false, legacy = false;
            for(String entry : entries){
                boolean allow = entry.startsWith("allow:"), deny = entry.startsWith("deny:");
                String key = allow ? entry.substring(6) : deny ? entry.substring(5) : entry;
                if(bearingRule != null && key.equals(Category.SUB_LEVELS.id())) continue;
                if(!match.test(key)) continue;
                if(deny) return false;
                if(allow) allowed = true;
                else if(rule(key) == null) legacy = true;
            }
            if(legacy && !allowlist) return false;
            return allowed || allowlist == legacy;
        }

        public boolean accepts(BlockState state, @Nullable UUID subLevelId){ return accepts(state, subLevelId, false); }

        // Resolve the whole bearing head body rather than only its link block
        public boolean accepts(Level level, BlockState state, @Nullable UUID subLevelId){
            return accepts(state, subLevelId, isBearing(level, subLevelId));
        }

        boolean accepts(BlockState state, @Nullable UUID subLevelId, boolean bearing){
            return accepts(entry -> entry.equals(subLevelId == null ? Category.BLOCKS.id() : Category.SUB_LEVELS.id())
                    || bearing && entry.equals(Category.BEARINGS.id())
                    || entry.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())
                    || subLevelId != null && entry.equals(subLevelId.toString())
                    || blockTag(state, entry), bearing);
        }

        private static boolean blockTag(BlockState state, String entry){
            ResourceLocation id = entry.startsWith("#") ? ResourceLocation.tryParse(entry.substring(1)) : null;
            return id != null && state.is(TagKey.create(net.minecraft.core.registries.Registries.BLOCK, id));
        }

        public boolean accepts(Entity entity, @Nullable UUID subLevelId){ return accepts(entity, subLevelId, false); }

        public boolean accepts(Level level, Entity entity, @Nullable UUID subLevelId){
            return accepts(entity, subLevelId, isBearing(level, subLevelId));
        }

        private boolean accepts(Entity entity, @Nullable UUID subLevelId, boolean bearing){
            boolean hostile = entity.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER;
            return accepts(entry -> entity instanceof net.minecraft.world.entity.player.Player && entry.equals(Category.PLAYERS.id())
                    || entity instanceof net.minecraft.world.entity.Mob
                    && entry.equals(hostile ? Category.HOSTILE_MOBS.id() : Category.PASSIVE_MOBS.id())
                    || bearing && entry.equals(Category.BEARINGS.id())
                    || subLevelId != null && entry.equals(Category.SUB_LEVELS.id())
                    || entry.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString())
                    || entry.equals(entity.getUUID().toString())
                    || subLevelId != null && entry.equals(subLevelId.toString())
                    || entityTag(entity, entry), bearing);
        }

        private static boolean entityTag(Entity entity, String entry){
            ResourceLocation id = entry.startsWith("#") ? ResourceLocation.tryParse(entry.substring(1)) : null;
            return id != null && entity.getType().is(TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, id));
        }

        private static boolean isBearing(Level level, @Nullable UUID id){
            return id != null && provider.isBearing(level, id);
        }
    }

    // Carry the nearest accepted hit with world and plot coordinates
    public record Result(String kind, Vec3 position, double distance, BlockPos localBlockPos,
                         @Nullable BlockState blockState, @Nullable UUID subLevelId,
                         String entityType, String entityId, String face){
        // Retain a separate immutable local hit position
        public Result{ localBlockPos = localBlockPos.immutable(); }
        // Build an explicit miss at the ray endpoint
        public static Result miss(Vec3 end, double length){
            return new Result("miss", end, length, BlockPos.containing(end), null, null, "", "", "");
        }
        // Check whether a block or entity was hit
        public boolean hit(){ return !"miss".equals(kind); }
        // Export detailed hit data through the existing immutable graph value API
        public GraphValue details(){
            Map<String, GraphValue> vals = new LinkedHashMap<>();
            vals.put("type", GraphValue.string(kind));
            vals.put("distance", GraphValue.number(distance));
            vals.put("position", vector(position));
            vals.put("local_block_position", vector(Vec3.atLowerCornerOf(localBlockPos)));
            if(com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.hasSubLevels()){
                vals.put("is_sub_level", GraphValue.bool(subLevelId != null));
                vals.put("sub_level", GraphValue.string(subLevelId == null ? "" : subLevelId.toString()));
            }
            vals.put("face", GraphValue.string(face));
            vals.put("entity_type", GraphValue.string(entityType));
            vals.put("entity_uuid", GraphValue.string(entityId));
            vals.put("block", GraphValue.string(blockState == null ? ""
                    : BuiltInRegistries.BLOCK.getKey(blockState.getBlock()).toString()));
            Map<String, GraphValue> properties = new LinkedHashMap<>();
            if(blockState != null) blockState.getValues().forEach((key, val) ->
                    properties.put(key.getName(), GraphValue.string(val instanceof StringRepresentable serialized
                            ? serialized.getSerializedName() : val.toString())));
            vals.put("block_state", GraphValue.map(properties));
            return GraphValue.map(vals);
        }
        // Include the loaded body's transform and physics without retaining its implementation
        public GraphValue details(Level level){
            return details(level, new ViewPose(position, new org.joml.Quaterniond(), 70), MAX_LENGTH);
        }
        // Sample entity telemetry relative to the observing lens while retaining the hit coordinates
        public GraphValue details(Level level, ViewPose lens, double range){
            return provider.details(this, level, lens, range);
        }

        // Publish the common camera outputs from the same detailed sample
        public Map<String, GraphValue> values(Level level, ViewPose lens, double range){
            GraphValue details = details(level, lens, range);
            Map<String, GraphValue> vals = new LinkedHashMap<>();
            ((Map<?, ?>)details.value()).forEach((key, val) -> vals.put(key.toString(), (GraphValue)val));
            vals.put("hit", GraphValue.bool(hit()));
            vals.put("hit_x", GraphValue.number(position.x));
            vals.put("hit_y", GraphValue.number(position.y));
            vals.put("hit_z", GraphValue.number(position.z));
            vals.put("hit_details", details);
            return Map.copyOf(vals);
        }
    }

    // Retain saved camera outputs while exposing the shared entity telemetry ports
    public static Map<String, String> ports(){
        return EntityTelemetryApi.availableFields(com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder.ports(
                "ray_cast", "list", "hit", "boolean", "hit_x", "number", "hit_y", "number", "hit_z", "number",
                "hit_details", "map", "is_sub_level", "boolean"));
    }

    // Describe MAP fields without promoting them into separate camera outputs
    public static Map<String, String> detailPorts(){
        Map<String, String> fields = new LinkedHashMap<>(EntityTelemetryApi.detailPorts());
        fields.putAll(com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder.ports("type", "string", "local_block_position", "map",
                "local_hit_position", "map", "is_sub_level", "boolean", "face", "string", "block", "string", "block_state", "map",
                "entity_details", "map", "sub_level_details", "map"));
        return com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder.copy(EntityTelemetryApi.availableFields(fields));
    }

    // Keep offline camera MAP fields correctly typed for saved breakout wires
    public static GraphValue unavailableDetails(){
        Map<String, GraphValue> vals = new LinkedHashMap<>();
        detailPorts().forEach((port, type) -> vals.put(port, switch(type){
            case "boolean" -> GraphValue.bool(false);
            case "number" -> GraphValue.number(0);
            case "string" -> GraphValue.string("");
            default -> GraphValue.map(Map.of());
        }));
        var entity = EntityTelemetryApi.sampleEntity(null, Vec3.ZERO, new Vec3(0, 0, -1), new Vec3(0, 1, 0), "", 0);
        vals.putAll(entity); vals.put("entity_details", GraphValue.map(entity));
        return GraphValue.map(vals);
    }

    // Keep hit geometry and block state separate from entity and player telemetry
    public static java.util.List<com.rieno.gadgetsandgizmos.lib.graph.GraphNodePresentationRegistry.Section> detailSections(){
        var sections = new java.util.ArrayList<com.rieno.gadgetsandgizmos.lib.graph.GraphNodePresentationRegistry.Section>();
        sections.add(new com.rieno.gadgetsandgizmos.lib.graph.GraphNodePresentationRegistry.Section("hit", "Hit", java.util.List.of("type", "distance", "position", "local_hit_position")));
        sections.add(new com.rieno.gadgetsandgizmos.lib.graph.GraphNodePresentationRegistry.Section("block", "Block", java.util.List.of("block", "block_state", "face", "local_block_position")));
        for(var section : EntityTelemetryApi.sections()){
            sections.add(new com.rieno.gadgetsandgizmos.lib.graph.GraphNodePresentationRegistry.Section(section.id(), section.label(),
                    section.ports().stream().filter(port -> !port.equals("position") && !port.equals("distance")).toList()));
        }
        return java.util.List.copyOf(sections);
    }

    // Export one vector as typed coordinate values
    public static GraphValue vector(Vec3 pos){
        return GraphValue.map(Map.of("x", GraphValue.number(pos.x),
                "y", GraphValue.number(pos.y), "z", GraphValue.number(pos.z)));
    }
}
