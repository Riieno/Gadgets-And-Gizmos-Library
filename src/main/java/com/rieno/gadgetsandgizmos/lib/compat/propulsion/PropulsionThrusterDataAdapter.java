package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapter;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataPort;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.ArrayList;
import java.util.List;

// Expose native Propulsion controls without adding contracts to another mod's block entities
public final class PropulsionThrusterDataAdapter implements BlockEntityDataAdapter<BlockEntity>{
    @Override public Class<BlockEntity> targetType(){ return BlockEntity.class; }

    @Override public List<BlockEntityDataPort> ports(BlockEntity target){
        var control = PropulsionThrusterControl.of(target);
        if(control == null) return List.of();
        var ports = new ArrayList<BlockEntityDataPort>();
        for(String field : List.of("throttle", "power", "direct_signal")) ports.add(BlockEntityDataPort.readWrite(field, "number"));
        for(String field : List.of("current_thrust", "max_thrust", "obstruction", "fuel_amount", "fuel_capacity", "energy_stored", "energy_capacity"))
            ports.add(BlockEntityDataPort.readable(field, "number"));
        ports.add(BlockEntityDataPort.readable("active", "boolean"));
        if(PropulsionThrusterControl.vector(target) != null){
            ports.add(BlockEntityDataPort.readWrite("vector_angle_x", "number"));
            ports.add(BlockEntityDataPort.readWrite("vector_angle_y", "number"));
            ports.add(BlockEntityDataPort.readable("current_vector_angle_x", "number"));
            ports.add(BlockEntityDataPort.readable("current_vector_angle_y", "number"));
        }
        return List.copyOf(ports);
    }

    @Override public GraphValue read(BlockEntity target, String field){
        var control = PropulsionThrusterControl.of(target);
        if(control == null || field == null) return null;
        Object owner = control.target();
        return switch(field){
            case "throttle", "direct_signal" -> GraphValue.number(number(owner, "getPower"));
            case "power" -> GraphValue.number(number(owner, "getPower") * 15);
            case "current_thrust" -> GraphValue.number(PropulsionThrusterAccess.currentThrust(owner));
            case "max_thrust" -> GraphValue.number(PropulsionThrusterAccess.maximumThrust(owner));
            case "obstruction" -> GraphValue.number(number(owner, "getUnobstructedBlocks"));
            case "fuel_amount" -> GraphValue.number(number(owner, "getFuelAmountMb"));
            case "fuel_capacity" -> GraphValue.number(number(owner, "getFuelCapacityMb"));
            case "energy_stored" -> GraphValue.number(number(owner, "getEnergyStoredFe", "getEnergyAmountFe"));
            case "energy_capacity" -> GraphValue.number(number(owner, "getTotalEnergyCapacityForComputer", "getEnergyCapacity", "getEnergyCapacityFe"));
            case "active" -> GraphValue.bool(Boolean.TRUE.equals(PropulsionThrusterAccess.call(owner, "isActive")));
            case "vector_angle_x", "vector_angle_y", "current_vector_angle_x", "current_vector_angle_y" -> {
                var vector = PropulsionThrusterControl.vector(target);
                if(vector == null) yield null;
                String key = switch(field){ case "vector_angle_x" -> "targetX"; case "vector_angle_y" -> "targetY";
                    case "current_vector_angle_x" -> "currentX"; default -> "currentY"; };
                yield GraphValue.of(vector.getVectorAngles().get(key));
            }
            default -> null;
        };
    }

    @Override public boolean write(BlockEntity target, String field, GraphValue value){
        if(value == null || !"number".equals(value.type()) || !Double.isFinite(value.asNumber())) return false;
        var control = PropulsionThrusterControl.of(target);
        if(control == null || field == null) return false;
        switch(field){
            case "throttle", "direct_signal" -> control.setThrottle(value.asNumber());
            case "power" -> control.setThrottle(value.asNumber() / 15);
            case "vector_angle_x", "vector_angle_y" -> {
                var vector = PropulsionThrusterControl.vector(target);
                if(vector == null) return false;
                var angles = vector.getVectorAngles();
                vector.setVectorAngles("vector_angle_x".equals(field) ? value.asNumber() : ((Number)angles.get("targetX")).doubleValue(),
                        "vector_angle_y".equals(field) ? value.asNumber() : ((Number)angles.get("targetY")).doubleValue());
            }
            default -> { return false; }
        }
        control.target().setChanged();
        PropulsionThrusterAccess.call(control.target(), "dirtyThrust");
        PropulsionThrusterAccess.call(control.target(), "sendData");
        return true;
    }

    private static double number(Object owner, String... methods){
        for(String method : methods){
            Object value = PropulsionThrusterAccess.call(owner, method);
            if(value instanceof Number number && Double.isFinite(number.doubleValue())) return number.doubleValue();
        }
        return 0;
    }
}
