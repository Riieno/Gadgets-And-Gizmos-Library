package com.rieno.gadgetsandgizmos.lib.power.powergrid;

import com.rieno.gadgetsandgizmos.lib.power.ElectricalConsumer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;
import java.util.WeakHashMap;

// Split one connected load across its placed Device Connectors without adding an energy store
public final class PowerGridConsumers{
    private static final Map<net.minecraft.world.level.Level, Map<net.minecraft.core.BlockPos, Stamp>> UPDATED = new WeakHashMap<>();
    private record Stamp(long tick, double watts){}
    private PowerGridConsumers(){}

    public static ElectricalConsumer host(BlockEntity connector){
        var level = connector.getLevel();
        if(level == null || !connector.getBlockState().hasProperty(DeviceConnectorBlock.FACING)) return null;
        var pos = connector.getBlockPos().relative(connector.getBlockState().getValue(DeviceConnectorBlock.FACING));
        return level.isLoaded(pos) ? ElectricalConsumer.find(level.getBlockEntity(pos)) : null;
    }

    public static void synchronize(ElectricalConsumer consumer){
        var members = consumer.electricalMembers();
        if(members.isEmpty()) return;
        var level = members.getFirst().getLevel();
        if(level == null || level.isClientSide) return;
        var anchor = members.stream().map(BlockEntity::getBlockPos).min(net.minecraft.core.BlockPos::compareTo).orElseThrow();
        var updated = UPDATED.computeIfAbsent(level, ignored -> new HashMap<>());
        var stamp = new Stamp(level.getGameTime(), consumer.demandWatts());
        if(stamp.equals(updated.put(anchor, stamp))) return;
        var connections = new ArrayList<PowerGridDeviceConnectorBehaviour>();
        var seen = new HashSet<net.minecraft.core.BlockPos>();
        for(var member : members){
            if(member.getLevel() != level || member.isRemoved()) continue;
            for(var face : Direction.values()){
                var pos = member.getBlockPos().relative(face);
                if(!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof DeviceConnectorBlockEntity connector)
                        || connector.getBlockState().getValue(DeviceConnectorBlock.FACING) != face.getOpposite() || !seen.add(pos)) continue;
                if(connector.getBehaviour(ElectricBehaviour.TYPE) instanceof PowerGridDeviceConnectorBehaviour bridge && host(connector) != null){
                    connections.add(bridge);
                }
            }
        }
        int count = (int)connections.stream().filter(bridge -> !bridge.getConnections().isEmpty()).count();
        for(var bridge : connections){
            var target = host(bridge.blockEntity);
            if(target == null) continue;
            bridge.settle(target);
            bridge.configureConsumer(target, bridge.getConnections().isEmpty() ? 0 : consumer.demandWatts() / Math.max(1, count));
        }
    }
}
