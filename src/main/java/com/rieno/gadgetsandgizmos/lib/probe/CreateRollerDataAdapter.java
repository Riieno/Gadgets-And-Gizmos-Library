package com.rieno.gadgetsandgizmos.lib.probe;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.simibubi.create.content.contraptions.actors.roller.RollerBlock;
import com.simibubi.create.content.contraptions.actors.roller.RollerBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Control native roller modes and pause paving without discarding the selected material
public final class CreateRollerDataAdapter implements BlockEntityDataAdapter<RollerBlockEntity>{
    private static final String PAUSED_MATERIAL = "gadgetsngizmos:roller_paused_material";
    private static final List<BlockEntityDataPort> PORTS = List.of(
            new BlockEntityDataPort("mode", "string", BlockEntityDataPort.Access.READ_WRITE,
                    List.of("tunnel_pave", "straight_fill", "wide_fill")),
            BlockEntityDataPort.readWrite("active", "boolean"));
    private final ScrollValueDataAdapter<RollerBlockEntity> modes = new ScrollValueDataAdapter<>(
            RollerBlockEntity.class, target -> target.mode == null ? Map.of() : Map.of("mode", target.mode));

    @Override public Class<RollerBlockEntity> targetType(){ return RollerBlockEntity.class; }
    @Override public boolean isSupplemental(){ return true; }
    @Override public List<BlockEntityDataPort> ports(RollerBlockEntity target){ return PORTS; }

    @Override public GraphValue read(RollerBlockEntity target, String port){
        return switch(port){
            case "mode" -> modes.read(target, port);
            case "active" -> GraphValue.bool(!target.getPersistentData().contains(PAUSED_MATERIAL, Tag.TAG_COMPOUND)
                    || target.filtering != null && !target.filtering.getFilter().isEmpty());
            default -> null;
        };
    }

    @Override public boolean write(RollerBlockEntity target, String port, GraphValue value){
        if(target == null || target.isRemoved() || target.getLevel() == null
                || target.getLevel().isClientSide || value == null) return false;
        if("mode".equals(port)){
            if(target.mode == null) return false;
            int previous = target.mode.getValue();
            return modes.write(target, port, value) && target.mode.getValue() != previous;
        }
        if(!"active".equals(port) || !(value.value() instanceof Boolean active) || target.filtering == null) return false;
        var data = target.getPersistentData();
        boolean paused = data.contains(PAUSED_MATERIAL, Tag.TAG_COMPOUND);
        ItemStack current = target.filtering.getFilter();
        if(active && !paused || !active && paused && current.isEmpty()) return false;
        var registries = target.getLevel().registryAccess();
        ItemStack material = active && current.isEmpty()
                ? ItemStack.parseOptional(registries, data.getCompound(PAUSED_MATERIAL)) : current.copy();
        // The native filter callback shares the material across the matching row. Save each before that callback runs.
        var row = row(target);
        for(var roller : row){
            if(active) roller.getPersistentData().remove(PAUSED_MATERIAL);
            else if(!roller.getPersistentData().contains(PAUSED_MATERIAL, Tag.TAG_COMPOUND)
                    || !roller.filtering.getFilter().isEmpty())
                roller.getPersistentData().put(PAUSED_MATERIAL, roller.filtering.getFilter().saveOptional(registries));
        }
        target.filtering.setFilter(active ? material : ItemStack.EMPTY);
        for(var roller : row){
            BlockEntityDataChanges.changed(roller);
        }
        return true;
    }

    private static List<RollerBlockEntity> row(RollerBlockEntity target){
        var row = new ArrayList<RollerBlockEntity>();
        row.add(target);
        var level = target.getLevel();
        var state = target.getBlockState();
        Direction side = state.getValue(RollerBlock.FACING).getClockWise();
        for(int sign : new int[]{-1, 1}){
            for(int offset = 1; offset < 100; offset++){
                var pos = target.getBlockPos().relative(side, sign * offset);
                if(!level.hasChunkAt(pos) || level.getBlockState(pos) != state
                        || !(level.getBlockEntity(pos) instanceof RollerBlockEntity roller) || roller.filtering == null) break;
                row.add(roller);
            }
        }
        return row;
    }
}
