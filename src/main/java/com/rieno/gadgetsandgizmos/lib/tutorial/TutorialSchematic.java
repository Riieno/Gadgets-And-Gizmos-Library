package com.rieno.gadgetsandgizmos.lib.tutorial;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;

// A datapack schematic. Plain structures (vanilla and Create) are one body; Sable and Digisable schematics keep each
// sub-level as its own posed body. Toolgun, Photomancy and other sub-level layouts are converted with the library's archive decoder when Sable is installed. Sandboxed screens build practice scenes from it; nothing is placed in the world.
public record TutorialSchematic(ResourceLocation id, Vec3i size, List<Block> blocks, List<CompoundTag> entities, List<Body> bodies){
    public static final int MAX_BLOCKS = 65536, MAX_BODIES = 64;

    // One block; nbt is the saved block entity data without its position, or null
    public record Block(BlockPos pos, BlockState state, @Nullable CompoundTag nbt){}
    // A rigid body: world position of its local origin, its rotation, its local size and its blocks in local coordinates
    public record Body(UUID id, Vec3 corner, Quaternionf orientation, Vec3i size, List<Block> blocks){
        public Body{
            orientation = new Quaternionf(orientation);
            blocks = List.copyOf(blocks);
        }
        @Override public Quaternionf orientation(){ return new Quaternionf(orientation); }
    }

    public TutorialSchematic{
        blocks = List.copyOf(blocks);
        entities = List.copyOf(entities);
        bodies = List.copyOf(bodies);
    }
    // A plain single-body structure
    public TutorialSchematic(ResourceLocation id, Vec3i size, List<Block> blocks, List<CompoundTag> entities){
        this(id, size, blocks, entities, blocks.isEmpty() ? List.of()
                : List.of(new Body(bodyId(id, "root"), Vec3.ZERO, new Quaternionf(), size, blocks)));
    }

    // Converter for foreign sub-level layouts, registered while Sable is installed
    private static volatile BiFunction<ResourceLocation, CompoundTag, TutorialSchematic> subLevelImporter;

    // Register the converter for Toolgun, Photomancy and other foreign sub-level layouts
    public static void registerSubLevelImporter(BiFunction<ResourceLocation, CompoundTag, TutorialSchematic> importer){
        subLevelImporter = Objects.requireNonNull(importer, "importer");
    }

    public static TutorialSchematic fromTag(ResourceLocation id, CompoundTag tag){
        // Toolgun, Photomancy and other foreign layouts are converted to Sable bodies first when a converter is available
        if(foreign(tag)){
            // Load the Sable importer by name so tutorials and the client bootstrap never depend on Sable
            if(subLevelImporter == null) com.rieno.gadgetsandgizmos.lib.compat.OptionalModules.invoke(
                    "com.rieno.gadgetsandgizmos.lib.tutorial.TutorialSchematicImports", "register");
            var importer = subLevelImporter;
            var converted = importer == null ? null : importer.apply(id, tag);
            if(converted == null) throw new IllegalArgumentException("Schematic " + id + " uses a sub-level format that needs Sable");
            return converted;
        }
        var bodies = new ArrayList<Body>();
        var root = readBlocks(id, tag, 0);
        var size = readPos(tag.getList("size", Tag.TAG_INT));
        if(!root.isEmpty()) bodies.add(new Body(bodyId(id, "root"), Vec3.ZERO, new Quaternionf(), size, root));
        int count = root.size();
        ListTag subLevels = tag.getList("sub_levels", Tag.TAG_COMPOUND);
        if(subLevels.size() > MAX_BODIES) throw new IllegalArgumentException("Schematic " + id + " exceeds " + MAX_BODIES + " bodies");
        for(int idx = 0; idx < subLevels.size(); idx++){
            var body = subLevels.getCompound(idx);
            var blocks = readBlocks(id, body, count);
            count += blocks.size();
            if(blocks.isEmpty()) continue;
            var pos = body.getCompound("position");
            var turn = body.getCompound("orientation");
            var orientation = turn.contains("w") ? new Quaternionf(turn.getDouble("x"), turn.getDouble("y"), turn.getDouble("z"), turn.getDouble("w")).normalize() : new Quaternionf();
            bodies.add(new Body(body.hasUUID("uuid") ? body.getUUID("uuid") : bodyId(id, String.valueOf(idx)),
                    new Vec3(pos.getDouble("x"), pos.getDouble("y"), pos.getDouble("z")), orientation, readPos(body.getList("size", Tag.TAG_INT)), blocks));
        }
        var entities = new ArrayList<CompoundTag>();
        tag.getList("entities", Tag.TAG_COMPOUND).forEach(entry -> entities.add(((CompoundTag)entry).copy()));
        var main = bodies.isEmpty() ? null : bodies.getFirst();
        return new TutorialSchematic(id, root.isEmpty() && main != null ? main.size() : size, main == null ? List.of() : main.blocks(), entities, bodies);
    }

    // Build from converted bodies, keeping the first one as the main body
    public static TutorialSchematic ofBodies(ResourceLocation id, List<Body> bodies){
        if(bodies.isEmpty()) throw new IllegalArgumentException("Schematic " + id + " contains no blocks");
        var main = bodies.getFirst();
        return new TutorialSchematic(id, main.size(), main.blocks(), List.of(), bodies);
    }

    // Blocks that are not air in the main body
    public List<Block> solidBlocks(){ return blocks.stream().filter(block -> !block.state().isAir()).toList(); }
    // Blocks of the main body that saved block entity data
    public List<Block> blockEntities(){ return blocks.stream().filter(block -> block.nbt() != null).toList(); }
    public int blockCount(){ return bodies.stream().mapToInt(body -> body.blocks().size()).sum(); }
    // Short description for authoring lists: the size of a plain structure, or the bodies and blocks of a sub-level schematic
    public String describe(){
        return bodies.size() > 1 ? bodies.size() + " bodies, " + blockCount() + " blocks" : size.getX() + "x" + size.getY() + "x" + size.getZ();
    }

    static UUID bodyId(ResourceLocation id, String body){
        return UUID.nameUUIDFromBytes(("guided_tutorial_schematic:" + id + ":" + body).getBytes(StandardCharsets.UTF_8));
    }
    // Sable's own layout keeps a structure palette in each sub-level; anything else needs a converter
    private static boolean foreign(CompoundTag tag){
        if(tag.contains("format", Tag.TAG_STRING) || tag.contains("sublevels", Tag.TAG_LIST)) return true;
        var subLevels = tag.getList("sub_levels", Tag.TAG_COMPOUND);
        return !subLevels.isEmpty() && subLevels.getCompound(0).contains("block_palette");
    }
    private static List<Block> readBlocks(ResourceLocation id, CompoundTag tag, int counted){
        ListTag palette = tag.contains("palettes", Tag.TAG_LIST) ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        var states = new ArrayList<BlockState>();
        for(int idx = 0; idx < palette.size(); idx++) states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(idx)));
        var list = tag.getList("blocks", Tag.TAG_COMPOUND);
        if(counted + list.size() > MAX_BLOCKS) throw new IllegalArgumentException("Schematic " + id + " exceeds " + MAX_BLOCKS + " blocks");
        var blocks = new ArrayList<Block>();
        for(int idx = 0; idx < list.size(); idx++){
            var entry = list.getCompound(idx);
            int state = entry.getInt("state");
            if(state < 0 || state >= states.size()) continue;
            blocks.add(new Block(readPos(entry.getList("pos", Tag.TAG_INT)), states.get(state),
                    entry.contains("nbt", Tag.TAG_COMPOUND) ? entry.getCompound("nbt").copy() : null));
        }
        return blocks;
    }
    private static BlockPos readPos(ListTag pos){
        return pos.size() < 3 ? BlockPos.ZERO : new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
    }
}
