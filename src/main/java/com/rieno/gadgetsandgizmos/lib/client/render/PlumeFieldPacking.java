package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.nio.FloatBuffer;
import java.util.List;

// Encode density fields relative to the quantized draw frame, before world coordinates lose precision.
final class PlumeFieldPacking{
    private PlumeFieldPacking(){}
    private static Vector3f local(Vector3f value, Vector3f side, Vector3f up, Vector3f axis){
        return new Vector3f(value.dot(side),value.dot(up),value.dot(axis));
    }

    static void write(FloatBuffer data, int offset, List<PlumeVolumeMerger.Field> fields, Matrix4f matrix, Vector3f start,
                      Vector3f axis, Vector3f side, Vector3f up, float scale, float opacity, Vec3 fieldOrigin, Vec3 drawOrigin){
        for(var field : fields){
            Vector3f sourceAxis = matrix.transformDirection(field.axis().toVector3f()).normalize();
            Vector3f sourceSide = matrix.transformDirection(PlumeVolumeMerger.side(field.axis()).toVector3f()).normalize();
            Vector3f origin = local(matrix.transformPosition(field.from().subtract(fieldOrigin).add(drawOrigin).toVector3f()).sub(start),side,up,axis);
            Vector3f direction = local(sourceAxis,side,up,axis), cross = local(sourceSide,side,up,axis);
            float[] values = {origin.x,origin.y,origin.z,field.radiusX()*scale,
                    direction.x,direction.y,direction.z,field.radiusY()*scale,
                    cross.x,cross.y,cross.z,(float)field.from().distanceTo(field.to())*scale,
                    field.start(),field.end(),field.opacity()/Math.max(opacity,.00001F),0};
            for(float value : values) data.put(offset++,value);
        }
    }
}
