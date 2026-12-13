package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.hologram.WorldSurveyProvider;
import net.minecraft.world.level.block.entity.BlockEntity;

// Bind ordinary serializable tables without depending on ComputerCraft or an addon device
public final class WorldSurveyPeripheral<T extends BlockEntity & WorldSurveyProvider> extends ScriptBlockPeripheral<T>{
    public WorldSurveyPeripheral(T target){ super(target, "world_hologram_projector"); }

    @Override public void bindMethods(ScriptMethods methods){
        methods.bind("getData", args -> new Object[]{requireTarget().surveyData()});
        methods.bind("getHeightmap", args -> new Object[]{requireTarget().survey().heightmap()});
        methods.bind("getBlockmap", args -> new Object[]{requireTarget().survey().blockmap()});
        methods.bind("getEntities", args -> new Object[]{requireTarget().survey().entityMap()});
        methods.bind("getSublevels", args -> new Object[]{requireTarget().survey().sublevelMap()});
        methods.bind("getSubLevels", args -> new Object[]{requireTarget().survey().sublevelMap()});
        methods.bind("getChunkData", args -> {
            if(args.size() < 2 || !(args.get(0) instanceof Number x) || !(args.get(1) instanceof Number z)
                    || !Double.isFinite(x.doubleValue()) || !Double.isFinite(z.doubleValue())) throw new ScriptException("Expected chunk x and z");
            return new Object[]{requireTarget().survey().chunkData(x.intValue(), z.intValue())};
        });
    }
}
