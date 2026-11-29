package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.physics.archive.SubLevelSchematicFiles;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

// Convert Toolgun, Photomancy and other sub-level schematic layouts with the library's archive decoder. Needs Sable;
// only loaded by name through OptionalModules when it is installed.
public final class TutorialSchematicImports{
    private TutorialSchematicImports(){}

    // Make this converter available to TutorialSchematic
    public static void register(){
        TutorialSchematic.registerSubLevelImporter(TutorialSchematicImports::convert);
    }

    public static TutorialSchematic convert(ResourceLocation id, CompoundTag tag){
        var decoded = SubLevelSchematicFiles.decode(BuiltInRegistries.BLOCK.asLookup(), tag.copy(), TutorialSchematic.MAX_BODIES, TutorialSchematic.MAX_BLOCKS);
        var bodies = decoded.bodies().stream().map(body -> new TutorialSchematic.Body(body.id(), new Vec3(body.corner().x, body.corner().y, body.corner().z),
                new Quaternionf((float)body.orientation().x, (float)body.orientation().y, (float)body.orientation().z, (float)body.orientation().w), body.size(),
                body.blocks().stream().map(block -> new TutorialSchematic.Block(block.pos(), block.state(), block.data().isEmpty() ? null : block.data())).toList())).toList();
        return TutorialSchematic.ofBodies(id, bodies);
    }
}
