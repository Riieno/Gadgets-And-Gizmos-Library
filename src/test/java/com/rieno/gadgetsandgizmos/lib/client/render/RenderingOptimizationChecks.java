package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.mixin.BufferBuilderBatchAccess;
import com.rieno.gadgetsandgizmos.lib.mixin.IrisBatchMetadataAccess;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

// Compare retained geometry with its procedural baseline and verify packed submission boundaries.
public final class RenderingOptimizationChecks{
    private static int assertions;
    private static final ToIntFunction<Vec3> LIGHT = point -> ((int)Math.floor(point.x * 3) & 255)
            | ((int)Math.floor(point.z * 7) & 255) << 16;

    public static void main(String[] args) throws Exception{
        geometry();
        lifecycle();
        panelPoses();
        packedVertices();
        if(List.of(args).contains("--iris-check")) irisAttributes();
        if(List.of(args).contains("--benchmark")) benchmark();
        System.out.println("Rendering optimization checks passed: " + assertions);
    }

    private static void geometry(){
        var start = new Vec3(.5, .3, -.8);
        Vec3[] ends = { new Vec3(5, .3, -.8), new Vec3(.5, 5, -.8), new Vec3(.5, .3, 5),
                new Vec3(4.2, -2.4, 3.7), start.add(.02, 0, 0) };
        for(var first : Direction.Axis.values()) for(var second : Direction.Axis.values()) for(var end : ends){
            for(boolean far : new boolean[]{false, true}) for(float sign : new float[]{-1, 1}){
                var pose = new PoseStack();
                pose.translate(-4.5, 2.3, 9);
                pose.mulPose(new Quaternionf().rotationXYZ(.23F, -.75F, .42F));
                pose.scale(1.3F, .8F, 1.1F);
                var reference = new Recording();
                var retained = new Recording();
                var mesh = new LoopBeltMesh();
                mesh.update(start, end, first, second, .28F, far ? .09375F : .125F);
                ProceduralBeltReference.render(start, end, first, second, pose, reference, .17F, sign, far, 655367, LIGHT);
                mesh.render(pose, retained, .17F, sign, 655367, LIGHT);
                equal(reference, retained, "Belt positions, UVs, winding, lights and normals");
                check(mesh.vertexCount() == reference.vertices.size(), "Mesh retains the original vertex count");
            }
        }
    }

    private static void lifecycle(){
        var mesh = new LoopBeltMesh();
        var start = Vec3.ZERO; var end = new Vec3(4, 0, 0);
        check(mesh.update(start, end, Direction.Axis.Y, Direction.Axis.Y, .28F, .125F), "First geometry builds");
        check(!mesh.update(start, end, Direction.Axis.Y, Direction.Axis.Y, .28F, .125F), "Unchanged geometry stays cached");
        check(mesh.update(start, end.add(.1,0,0), Direction.Axis.Y, Direction.Axis.Y, .28F, .125F), "Moving endpoints rebuild");
        check(mesh.update(start, end, Direction.Axis.Z, Direction.Axis.Y, .28F, .125F), "Changing axes rebuilds");
        var first = new Recording(); var second = new Recording();
        mesh.render(new PoseStack(), first, 0, 1, 0, ignored -> 16);
        var translated = new PoseStack(); translated.translate(10, 3, -2);
        mesh.render(translated, second, .4F, 1, 12, ignored -> 240);
        near(second.vertices.getFirst()[0] - first.vertices.getFirst()[0], 10, "Cached geometry follows current pose");
        near(second.vertices.getFirst()[8], 240, "Cached geometry samples fresh light");
        near(second.vertices.getFirst()[6], 12, "Cached geometry applies current overlay");
        check(mesh.update(start, start, Direction.Axis.Y, Direction.Axis.Y, .28F, .125F), "Degenerate shape invalidates");
        check(mesh.vertexCount() == 0, "Degenerate links emit no geometry");
    }

    private static void panelPoses(){
        var origin = new BlockPos(12, -8, 300);
        var center = new Vec3(12.5, -6.5, 301);
        for(var face : Direction.Plane.HORIZONTAL){
            var old = new PoseStack();
            old.translate(center.x - origin.getX() + face.getStepX() * .002, center.y - origin.getY(),
                    center.z - origin.getZ() + face.getStepZ() * .002);
            old.mulPose(new org.joml.Matrix4f().set(face.getStepZ(),0,-face.getStepX(),0,
                    face.getStepX(),0,face.getStepZ(),0,0,-1,0,0,0,0,0,1));
            var retained = new PoseStack(); PanelRenderPose.apply(retained, origin, center, face, .002);
            check(old.last().pose().equals(retained.last().pose()), "Cached panel orientation matches original " + face);
            check(old.last().normal().equals(retained.last().normal()), "Panel normal orientation remains identical");
        }
    }

    private static void packedVertices() throws Exception{
        var target = new PackedRecording();
        check(SodiumVertexSubmission.supports(target), "A complete supported quad buffer accepts packed data");
        var constructor = PackedVertexBatch.class.getDeclaredConstructor(); constructor.setAccessible(true);
        var batch = constructor.newInstance();
        Field delegate = PackedVertexBatch.class.getDeclaredField("target"); delegate.setAccessible(true); delegate.set(batch,target);
        var reference = new Recording();
        for(int idx = 0; idx < 290; idx++){
            vertex(batch, idx); vertex(reference, idx);
        }
        batch.close();
        equal(reference, target, "Packed bytes preserve vanilla entity attributes");
        check(target.pushes == 2, "Complete quads batch across capacity boundaries");
        check(target.tail == 2, "Incomplete tail replays through ordinary attributes");
        target.format = DefaultVertexFormat.POSITION_COLOR;
        check(!SodiumVertexSubmission.supports(target), "Unknown or incomplete formats keep the original path");
        target.format = DefaultVertexFormat.NEW_ENTITY; target.vertices = 3;
        check(!SodiumVertexSubmission.supports(target), "Existing partial quads keep the original path");
        target.vertices = 0; target.mode = VertexFormat.Mode.TRIANGLES;
        check(!SodiumVertexSubmission.supports(target), "Non-quad consumers keep the original path");
    }

    private static void vertex(VertexConsumer target, int idx){
        target.addVertex(idx * .1F, idx % 7, -idx).setColor(14,157,231,79).setUv(-.25F,idx * .003F)
                .setUv1(5,12).setUv2(240,16).setNormal(0,1,-1);
    }

    private static void irisAttributes() throws Exception{
        Class<?> formats = Class.forName("net.irisshaders.iris.vertices.IrisVertexFormats");
        Class<?> helper = Class.forName("net.irisshaders.iris.vertices.NormalHelper");
        Class<?> quad = Class.forName("net.irisshaders.iris.vertices.views.QuadView");
        Class<?> tri = Class.forName("net.irisshaders.iris.vertices.views.TriView");
        Object polygon = Class.forName("net.irisshaders.iris.vertices.BufferBuilderPolygonView").getConstructor().newInstance();
        var immediate = Class.forName("net.irisshaders.iris.vertices.ImmediateState").getField("isRenderingLevel");
        var hooksField = IrisVertexSubmission.class.getDeclaredField("HOOKS"); hooksField.setAccessible(true);
        var hooks = (IrisVertexSubmission.Hooks)hooksField.get(null);
        check(hooks != null,"Installed Iris helpers resolve for packed rendering");
        long src = MemoryUtil.nmemAlloc(144), dst = MemoryUtil.nmemAlloc(256);
        try{
            float[][] points = {{-.4F,.2F,.1F},{1.3F,.4F,-.2F},{1.5F,1.6F,.1F},{-.2F,1.3F,.5F}};
            for(int idx=0;idx<4;idx++){
                long at=src+idx*36L;MemoryUtil.memSet(at,0,36);
                MemoryUtil.memPutFloat(at,points[idx][0]);MemoryUtil.memPutFloat(at+4,points[idx][1]);MemoryUtil.memPutFloat(at+8,points[idx][2]);
                MemoryUtil.memPutInt(at+12,0x79A28C47);
                MemoryUtil.memPutFloat(at+16,idx==1||idx==2?.8F:.2F);MemoryUtil.memPutFloat(at+20,idx>=2?.9F:.1F);
                MemoryUtil.memPutInt(at+24,655367);MemoryUtil.memPutInt(at+28,15728880);
                MemoryUtil.memPutInt(at+32,0x007F0000);
            }
            polygon.getClass().getMethod("setup",long.class,long[].class,int.class,int.class).invoke(polygon,src,new long[]{0,36,72,108},36,4);
            var normal = new org.joml.Vector3f();
            helper.getMethod("computeFaceNormal",org.joml.Vector3f.class,quad).invoke(null,normal,polygon);
            int expectedTangent=(int)helper.getMethod("computeTangent",float.class,float.class,float.class,tri).invoke(null,normal.x,normal.y,normal.z,polygon);
            int expectedNormal=(int)Class.forName("net.caffeinemc.mods.sodium.api.util.NormI8").getMethod("pack",float.class,float.class,float.class).invoke(null,normal.x,normal.y,normal.z);
            for(String name:new String[]{"ENTITY","TERRAIN"}) for(boolean rendering:new boolean[]{true,false}){
                immediate.setBoolean(null,rendering);
                var format=(VertexFormat)formats.getField(name).get(null);
                var metadata=new MetadataRecording();
                check(IrisVertexSubmission.supports(metadata,format),"Known Iris format has required material context");
                String serializer=name.equals("ENTITY")?"ModelToEntityVertexSerializer":"EntityToTerrainVertexSerializer";
                Object converter=Class.forName("net.irisshaders.iris.vertices.sodium."+serializer).getConstructor().newInstance();
                converter.getClass().getMethod("serialize",long.class,long.class,int.class).invoke(converter,src,dst,4);
                long reference = MemoryUtil.nmemAlloc(256);
                try{
                    MemoryUtil.memCopy(dst,reference,format.getVertexSize()*4L);
                    IrisVertexSubmission.copyBase(src,dst,4,format,hooks);
                    for(int idx=0;idx<4;idx++){
                        long a=dst+idx*(long)format.getVertexSize(), b=reference+idx*(long)format.getVertexSize();
                        for(int byteIdx=0;byteIdx<24;byteIdx++) check(MemoryUtil.memGetByte(a+byteIdx)==MemoryUtil.memGetByte(b+byteIdx),"Packed position, color and UV match Iris serializer");
                        int light=format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV2);
                        check(MemoryUtil.memGetInt(a+light)==MemoryUtil.memGetInt(b+light),"Packed light matches Iris serializer");
                        if(name.equals("ENTITY")){
                            int ids=format.getOffset(hooks.entityIds());
                            for(int byteIdx=0;byteIdx<6;byteIdx++) check(MemoryUtil.memGetByte(a+ids+byteIdx)==MemoryUtil.memGetByte(b+ids+byteIdx),"Packed entity ids match Iris serializer");
                        }
                    }
                }finally{MemoryUtil.nmemFree(reference);}
                IrisVertexSubmission.extend(metadata,src,dst,4,format,hooks);
                for(int idx=0;idx<4;idx++){
                    long at=dst+idx*(long)format.getVertexSize();
                    check(MemoryUtil.memGetInt(at+format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.NORMAL))
                            ==(rendering?expectedNormal:0x007F0000),"Packed Iris normals match ordinary quad completion");
                    check(MemoryUtil.memGetInt(at+format.getOffset(hooks.tangent()))==expectedTangent,"Iris tangent is preserved");
                    near(MemoryUtil.memGetFloat(at+format.getOffset(hooks.midUv())),.5F,"Iris midpoint U is preserved");
                    near(MemoryUtil.memGetFloat(at+format.getOffset(hooks.midUv())+4),.5F,"Iris midpoint V is preserved");
                    check(MemoryUtil.memGetInt(at+12)==0x79A28C47,"Iris color and alpha are unchanged");
                    if(name.equals("TERRAIN")){
                        check(MemoryUtil.memGetShort(at+format.getOffset(hooks.entity()))==123,"Terrain material id survives packed submission");
                        check(MemoryUtil.memGetShort(at+format.getOffset(hooks.entity())+2)==7,"Terrain render type survives packed submission");
                        int middle=(int)Class.forName("net.irisshaders.iris.vertices.ExtendedDataHelper")
                                .getMethod("computeMidBlock",float.class,float.class,float.class,int.class,int.class,int.class)
                                .invoke(null,points[idx][0],points[idx][1],points[idx][2],2,4,6);
                        check(MemoryUtil.memGetInt(at+format.getOffset(hooks.middle()))==(middle|0xFF000000),"Mid-block coordinates and emissive sentinel survive");
                    }
                }
            }
        }finally{MemoryUtil.nmemFree(src);MemoryUtil.nmemFree(dst);immediate.setBoolean(null,false);}
        System.out.println("Installed Iris packed-attribute checks passed");
    }

    private static void equal(Recording expected, Recording actual, String message){
        check(expected.vertices.size() == actual.vertices.size(), message + " vertex count");
        for(int idx = 0; idx < expected.vertices.size(); idx++){
            float[] a = expected.vertices.get(idx), b = actual.vertices.get(idx);
            for(int field = 0; field < a.length; field++){
                if(Float.floatToRawIntBits(a[field]) == Float.floatToRawIntBits(b[field]) || Math.abs(a[field]-b[field])<.00002F) assertions++;
                else near(a[field], b[field], message + " vertex " + idx + " field " + field);
            }
        }
    }

    private static void benchmark(){
        var bean = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        var mesh = new LoopBeltMesh();
        var start = Vec3.ZERO; var end = new Vec3(6,1,2); var pose = new PoseStack();
        var sink = new Sink();
        mesh.update(start,end,Direction.Axis.Y,Direction.Axis.Z,.28F,.125F);
        for(int idx=0;idx<2000;idx++){
            ProceduralBeltReference.render(start,end,Direction.Axis.Y,Direction.Axis.Z,pose,sink,.2F,1,false,0,LIGHT);
            mesh.render(pose,sink,.2F,1,0,LIGHT);
        }
        for(int round=0;round<4;round++) for(boolean retained:new boolean[]{false,true}){
            long thread = Thread.currentThread().threadId();
            long bytes = bean.getThreadAllocatedBytes(thread), time = System.nanoTime();
            for(int idx=0;idx<5000;idx++){
                if(retained) mesh.render(pose,sink,.2F,1,0,LIGHT);
                else ProceduralBeltReference.render(start,end,Direction.Axis.Y,Direction.Axis.Z,pose,sink,.2F,1,false,0,LIGHT);
            }
            System.out.println("BELT_BENCH," + retained + ",ns_per_draw=" + (System.nanoTime()-time)/5000
                    + ",bytes_per_draw="+(bean.getThreadAllocatedBytes(thread)-bytes)/5000 + ",checksum="+sink.checksum);
        }
    }

    static class Recording implements VertexConsumer{
        final List<float[]> vertices = new ArrayList<>(); private float[] current;
        @Override public VertexConsumer addVertex(float x,float y,float z){ current = new float[13]; vertices.add(current); current[0]=x;current[1]=y;current[2]=z;return this; }
        @Override public VertexConsumer setColor(int r,int g,int b,int a){current[3]=Float.intBitsToFloat(a<<24|r<<16|g<<8|b);return this;}
        @Override public VertexConsumer setUv(float u,float v){current[4]=u;current[5]=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){current[6]=u;current[7]=v;return this;}
        @Override public VertexConsumer setUv2(int u,int v){current[8]=u;current[9]=v;return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){current[10]=x;current[11]=y;current[12]=z;return this;}
    }

    static class PackedRecording extends Recording implements VertexBufferWriter, BufferBuilderBatchAccess{
        int pushes,tail,vertices;
        VertexFormat format=DefaultVertexFormat.NEW_ENTITY;
        VertexFormat.Mode mode=VertexFormat.Mode.QUADS;
        boolean pushing;
        @Override public VertexConsumer addVertex(float x,float y,float z){if(!pushing)tail++;return super.addVertex(x,y,z);}
        @Override public void sodium$push(MemoryStack stack,long ptr,int count,VertexFormat format){
            check(count%4==0,"Packed submissions end at quad boundaries");
            pushes++;pushing=true;PackedVertexReplay.replay(this,ptr,count,format);pushing=false;
        }
        @Override public VertexFormat gadgetsngizmos$format(){return format;}
        @Override public VertexFormat.Mode gadgetsngizmos$mode(){return mode;}
        @Override public int gadgetsngizmos$vertices(){return vertices;}
    }

    static final class MetadataRecording extends PackedRecording implements IrisBatchMetadataAccess{
        @Override public int gadgetsngizmos$block(){return 123;}
        @Override public byte gadgetsngizmos$renderType(){return 7;}
        @Override public int gadgetsngizmos$localX(){return 2;}
        @Override public int gadgetsngizmos$localY(){return 4;}
        @Override public int gadgetsngizmos$localZ(){return 6;}
    }

    static final class Sink implements VertexConsumer{
        volatile float checksum;
        @Override public VertexConsumer addVertex(float x,float y,float z){checksum=x+y+z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer setUv(float u,float v){return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setUv2(int u,int v){return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){return this;}
    }
    private static void near(float a,float b,String message){check(Float.floatToRawIntBits(a)==Float.floatToRawIntBits(b)
            || Math.abs(a-b)<.00002F,message+": "+a+" != "+b);}
    private static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
}
