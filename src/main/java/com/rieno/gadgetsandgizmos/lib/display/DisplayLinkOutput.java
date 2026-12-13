package com.rieno.gadgetsandgizmos.lib.display;

import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

// Retain explicit text on a link while preserving Create's destination, reservations and flap layouts
public final class DisplayLinkOutput{
    private static final String KEY = "gadgetsngizmos:display_link_output";
    private static final DisplaySource SOURCE = new DisplaySource(){
        @Override public List<MutableComponent> provideText(DisplayLinkContext ctx, DisplayTargetStats stats){
            return ctx.blockEntity().getPersistentData().getList(KEY, Tag.TAG_STRING).stream()
                    .map(Tag::getAsString).map(Component::literal).toList();
        }
    };

    private DisplayLinkOutput(){}

    // Find only the six links whose source face is attached to this block
    public static List<DisplayLinkBlockEntity> attachedLinks(BlockEntity source){
        if(source == null || source.getLevel() == null) return List.of();
        var links = new java.util.ArrayList<DisplayLinkBlockEntity>();
        for(Direction side : Direction.values()){
            var pos = source.getBlockPos().relative(side);
            if(!source.getLevel().hasChunkAt(pos)) continue;
            if(source.getLevel().getBlockEntity(pos) instanceof DisplayLinkBlockEntity link
                    && source.getBlockPos().equals(link.getSourcePosition())) links.add(link);
        }
        return List.copyOf(links);
    }

    // Store bounded plain text and deliver it immediately when the link's target is loaded
    public static boolean write(DisplayLinkBlockEntity link, List<String> lines){
        if(link == null || link.getLevel() == null || link.getLevel().isClientSide || lines == null) return false;
        ListTag data = new ListTag();
        for(String line : lines.subList(0, Math.min(lines.size(), DisplayLinkData.MAX_LINES))){
            String text = line == null ? "" : line;
            data.add(StringTag.valueOf(text.substring(0, Math.min(text.length(), DisplayLinkData.MAX_LINE_LENGTH))));
        }
        if(data.isEmpty()) data.add(StringTag.valueOf(""));
        link.getPersistentData().put(KEY, data);
        link.setChanged();
        if(!link.getLevel().hasChunkAt(link.getTargetPosition())) return false;
        DisplayTarget target = DisplayTarget.get(link.getLevel(), link.getTargetPosition());
        if(target == null) return false;
        link.activeTarget = target;
        deliver(new DisplayLinkContext(link.getLevel(), link), target, link.targetLine);
        link.sendPulseNextSync();
        link.sendData();
        return true;
    }

    // Called by the transfer hook so ordinary source refreshes cannot overwrite explicit graph output
    public static boolean transfer(DisplaySource source, DisplayLinkContext ctx, DisplayTarget target, int line){
        if(source == SOURCE || !ctx.blockEntity().getPersistentData().contains(KEY, Tag.TAG_LIST)) return false;
        deliver(ctx, target, line);
        return true;
    }

    private static void deliver(DisplayLinkContext ctx, DisplayTarget target, int line){
        DisplaySource prev = ctx.blockEntity().activeSource;
        ctx.blockEntity().activeSource = SOURCE;
        try{ SOURCE.transferData(ctx, target, line); }
        finally{ ctx.blockEntity().activeSource = prev; }
    }

    // Return the link to its configured automatic source
    public static void clear(DisplayLinkBlockEntity link){
        link.getPersistentData().remove(KEY);
        link.setChanged();
        if(link.getLevel() != null && !link.getLevel().isClientSide) link.updateGatheredData();
    }
}
