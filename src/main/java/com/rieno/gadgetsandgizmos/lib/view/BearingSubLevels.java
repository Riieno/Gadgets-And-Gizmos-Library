package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityPresence;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

// Identify loaded bearing head bodies through their mounted link blocks
public final class BearingSubLevels{
    public static final TagKey<Block> HEADS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "view_bearing_heads"));
    private static final SubLevelBlockEntityPresence HEAD_BLOCKS =
            new SubLevelBlockEntityPresence(be -> be.getBlockState().is(HEADS));

    private BearingSubLevels(){}

    // The presence cache follows moving link blocks without retaining their bodies
    public static boolean contains(SubLevel body){ return HEAD_BLOCKS.matches(body); }
}
