package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

// Let a component item update its existing host while retaining normal placement permissions and consumption
public final class MountedComponentPlacement extends BlockPlaceContext{
    private final BlockState host;
    private final BlockState component;
    public MountedComponentPlacement(UseOnContext ctx, BlockState host, BlockState component){
        super(ctx);
        this.host = host;
        this.component = component;
        replaceClicked = true;
    }
    public BlockState host(){ return host; }
    public BlockState component(){ return component; }
}
