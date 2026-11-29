package com.rieno.gadgetsandgizmos.lib.worker;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

// Describe where a Move To order sends a worker and when it counts as arrived
public record WorkerMoveTarget(Kind kind, @Nullable UUID id, @Nullable Vec3 position, String name,
                               double stoppingDistance, boolean follow, long timeoutTicks){
    // Clamp the persisted values to usable ranges
    public WorkerMoveTarget{
        kind = kind == null ? Kind.POSITION : kind;
        name = name == null ? "" : name.strip();
        stoppingDistance = Double.isFinite(stoppingDistance) ? Math.max(0.5D, stoppingDistance) : 1.5D;
        timeoutTicks = Math.max(0L, timeoutTicks);
    }

    // Parse "x y z" or "x, y, z" coordinates, centring whole block coordinates
    public static @Nullable Vec3 parsePosition(String text){
        if(text == null || text.isBlank()) return null;
        String[] parts = text.strip().replace(",", " ").split("\\s+");
        if(parts.length != 3) return null;
        try{
            double x = Double.parseDouble(parts[0]);
            double y = Double.parseDouble(parts[1]);
            double z = Double.parseDouble(parts[2]);
            if(!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
            return new Vec3(x == Math.floor(x) ? x + 0.5D : x, y, z == Math.floor(z) ? z + 0.5D : z);
        }catch(NumberFormatException ignored){
            return null;
        }
    }

    // Read a UUID written as text, or null when the text is a name
    public static @Nullable UUID parseId(String text){
        if(text == null || text.isBlank()) return null;
        try{
            return UUID.fromString(text.strip());
        }catch(IllegalArgumentException ignored){
            return null;
        }
    }

    // Write the move target
    public CompoundTag toTag(){
        CompoundTag tag = new CompoundTag();
        tag.putString("Kind", kind.id());
        if(id != null) tag.putUUID("Id", id);
        if(position != null){
            tag.putDouble("X", position.x);
            tag.putDouble("Y", position.y);
            tag.putDouble("Z", position.z);
        }
        if(!name.isEmpty()) tag.putString("Name", name);
        tag.putDouble("StoppingDistance", stoppingDistance);
        tag.putBoolean("Follow", follow);
        tag.putLong("Timeout", timeoutTicks);
        return tag;
    }

    // Read the move target
    public static WorkerMoveTarget fromTag(CompoundTag tag){
        CompoundTag safe = tag == null ? new CompoundTag() : tag;
        Vec3 position = safe.contains("X") ? new Vec3(safe.getDouble("X"), safe.getDouble("Y"), safe.getDouble("Z")) : null;
        return new WorkerMoveTarget(Kind.byId(safe.getString("Kind")), safe.hasUUID("Id") ? safe.getUUID("Id") : null,
                position, safe.getString("Name"), safe.contains("StoppingDistance") ? safe.getDouble("StoppingDistance") : 1.5D,
                safe.getBoolean("Follow"), safe.getLong("Timeout"));
    }

    public enum Kind{
        TARGET, PLAYER, ENTITY, POSITION, HOME;

        // Get the serialized id
        public String id(){
            return name().toLowerCase(Locale.ROOT);
        }

        // Find a kind by id, defaulting to a fixed position
        public static Kind byId(String id){
            if(id != null) for(Kind kind : values()) if(kind.id().equalsIgnoreCase(id.strip())) return kind;
            return POSITION;
        }
    }
}
