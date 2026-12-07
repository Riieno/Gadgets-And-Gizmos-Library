package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.color.ColorGradient;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Check material overrides, actual proxy reduction and independent detached histories.
public final class PlumeMergingChecks{
    private static int checks;
    private record Material(int type, int blend, int color){}
    private static final Material FUEL = new Material(1,1,0x00A0FF), BEAM = new Material(0,0,0x80FF20);
    private static final PlumeVolumeMerger.Materials<Material> MATERIALS = new PlumeVolumeMerger.Materials<>(){
        @Override public boolean compatible(Material a, Material b){ return a.type() == b.type() && a.blend() == b.blend(); }
        @Override public Material mix(Material a, Material b, float wa, float wb){
            return new Material(a.type(),a.blend(),ColorGradient.blend(a.color(),b.color(),wb/(wa+wb)));
        }
    };

    public static void main(String[] args){
        blending();
        merging();
        boundaries();
        coalescing();
        crowded();
        spatialDensity();
        System.out.println("Plume merging checks passed: " + checks);
    }

    private static void blending(){
        var ion=MetaballPlumeRenderer.Profile.ION;var fuel=MetaballPlumeRenderer.Profile.AFTERBURNER;
        var defaults=MetaballPlumeRenderer.BlendMode.DEFAULT;
        check(defaults.resolve(ion)==MetaballPlumeRenderer.BlendMode.ADDITIVE,"Focused default remains additive");
        check(defaults.resolve(fuel)==MetaballPlumeRenderer.BlendMode.SCREEN,"Fuel default retains screen glow");
        check(MetaballPlumeRenderer.BlendMode.ADDITIVE.resolve(fuel)==MetaballPlumeRenderer.BlendMode.ADDITIVE,"Applicator override enables additive fuel haze");
        check(MetaballPlumeRenderer.BlendMode.SCREEN.resolve(ion)==MetaballPlumeRenderer.BlendMode.SCREEN,"Profile and explicit blend are independent");
    }

    private static void merging(){
        for(Vec3 axis:List.of(new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1))){
            Vec3 side=PlumeVolumeMerger.side(axis),up=axis.cross(side);
            for(Material material:List.of(FUEL,BEAM)){
                List<PlumeVolumeMerger.Volume<Material>> grid=new ArrayList<>();
                for(int x=0;x<4;x++)for(int y=0;y<4;y++){
                    float radius=material.type()==0?.54F:.65F;
                    Vec3 origin=side.scale(x).add(up.scale(y));
                    grid.add(new PlumeVolumeMerger.Volume<>(origin,origin.add(axis.scale(7.5)),radius,radius,0,1,.9F,radius*radius,1,material));
                }
                var result=PlumeVolumeMerger.merge(grid,MATERIALS);
                check(result.size()==1,"A 4x4 bank of matching nozzles becomes one shader volume on every axis");
                check(result.stream().mapToInt(PlumeVolumeMerger.Volume::sources).sum()==16,"Every source contributes exactly once");
                check(result.stream().anyMatch(v->v.radiusX()>.65F||v.radiusY()>.65F),"Merged plume is larger");
                var sorted=new ArrayList<>(result);Collections.reverse(grid);
                check(PlumeVolumeMerger.merge(grid,MATERIALS).equals(sorted),"Input render order does not change merged geometry");
                var single=PlumeVolumeMerger.merge(List.of(grid.getFirst()),MATERIALS);
                check(single.size()==1&&single.getFirst().sources()==1,"Removing neighbours cannot retain a stale merged emitter");
            }
        }
        var a=volume(Vec3.ZERO,new Vec3(0,0,1),7.5F,new Material(1,1,0xFF0000));
        var b=volume(new Vec3(1,0,0),new Vec3(0,0,1),7.5F,new Material(1,1,0x0000FF));
        var result=PlumeVolumeMerger.merge(List.of(a,b),MATERIALS);
        check(result.size()==1,"Different dyes of the same type still interact");
        check(result.getFirst().material().color()==0x800080,"Merged plume mixes both dyes without introducing white");
        check(result.getFirst().radiusX()>result.getFirst().radiusY(),"Side-by-side plumes use an ellipse instead of inflating both axes");
    }

    private static void boundaries(){
        Vec3 axis=new Vec3(0,0,1);var a=volume(Vec3.ZERO,axis,7.5F,FUEL);
        check(PlumeVolumeMerger.merge(List.of(a,volume(new Vec3(1,0,0),axis,7.5F,BEAM)),MATERIALS).size()==2,"Fuel and focused beams never merge");
        check(PlumeVolumeMerger.merge(List.of(a,volume(new Vec3(1,0,0),axis,7.5F,new Material(1,0,FUEL.color()))),MATERIALS).size()==2,"Different blend overrides retain independent compositing");
        check(PlumeVolumeMerger.merge(List.of(a,volume(new Vec3(5,0,0),axis,7.5F,FUEL)),MATERIALS).size()==2,"Separated plumes stay separate");
        check(PlumeVolumeMerger.merge(List.of(a,volume(Vec3.ZERO,axis.scale(-1),7.5F,FUEL)),MATERIALS).size()==2,"Opposing jets do not create a false forward beam");
        check(PlumeVolumeMerger.merge(List.of(a,volume(new Vec3(1,0,0),axis,1,FUEL)),MATERIALS).size()==2,"Greatly different powers keep their own fade length");
        var overlapping=volume(new Vec3(.2,0,0),axis,7.5F,FUEL);
        check(PlumeVolumeMerger.merge(List.of(a,overlapping),MATERIALS).size()==1,"Overlapping matching volumes fuse");
    }

    private static void coalescing(){
        Vec3 axis=new Vec3(0,0,1);
        PlumeVolumeMerger.Volume<Material> whole=null;
        for(int idx=0;idx<10;idx++){
            var part=new PlumeVolumeMerger.Volume<>(axis.scale(idx*.75),axis.scale((idx+1)*.75),.65F,.65F,idx*.1F,(idx+1)*.1F,.9F,.65F*.65F,1,FUEL);
            whole=whole==null?part:PlumeVolumeMerger.coalesce(whole,part);
            check(whole!=null,"Consecutive stable trail slices collapse to one volume");
        }
        check(whole.to().distanceTo(axis.scale(7.5))<1e-6&&whole.start()==0&&whole.end()==1,"Compaction retains total length and fade range");
        var tail=new PlumeVolumeMerger.Volume<>(whole.to(),whole.to().add(axis),.65F,.65F,1,1.1F,.9F,.65F*.65F,1,FUEL);
        var gap=new PlumeVolumeMerger.Volume<>(tail.from().add(0,0,.1),tail.to().add(0,0,.1),.65F,.65F,1,1.1F,.9F,.65F*.65F,1,FUEL);
        check(PlumeVolumeMerger.coalesce(whole,gap)==null,"Compaction never bridges collision gaps");
        var bend=new PlumeVolumeMerger.Volume<>(tail.from(),tail.from().add(1,0,0),.65F,.65F,1,1.1F,.9F,.65F*.65F,1,FUEL);
        check(PlumeVolumeMerger.coalesce(whole,bend)==null,"World-space trail bends are preserved");
        var changedRate=new PlumeVolumeMerger.Volume<>(whole.to(),whole.to().add(axis.scale(2)),.65F,.65F,1,1.1F,.9F,.65F*.65F,1,FUEL);
        check(PlumeVolumeMerger.coalesce(whole,changedRate)==null,"Different travel distances per fade range remain separate");
        var unstyledA=new PlumeVolumeMerger.Volume<>(Vec3.ZERO,axis,.65F,.65F,0,.1F,.9F,.65F*.65F,1,(Material)null);
        var unstyledB=new PlumeVolumeMerger.Volume<>(axis,axis.scale(2),.65F,.65F,.1F,.2F,.9F,.65F*.65F,1,(Material)null);
        check(PlumeVolumeMerger.coalesce(unstyledA,unstyledB)!=null,"The existing overload still accepts matching null materials");
    }

    private static void crowded(){
        List<PlumeVolumeMerger.Volume<Material>> input=new ArrayList<>();
        for(int idx=0;idx<512;idx++)input.add(volume(Vec3.ZERO,new Vec3(0,0,1),7.5F,FUEL));
        var result=PlumeVolumeMerger.merge(input,MATERIALS);
        check(result.size()==32,"512 overlapping jets use 32 bounded volumes rather than 512");
        check(result.stream().allMatch(v->v.sources()<=16),"Cluster source count stays bounded");
        System.out.println("Plume volume reduction: 512 -> " + result.size());
    }

    private static void spatialDensity(){
        var materials = new PlumeVolumeMerger.Materials<Material>(){
            @Override public boolean spatialFields(Material material){ return material.type() == 0; }
            @Override public boolean compatible(Material a, Material b){ return MATERIALS.compatible(a,b); }
            @Override public Material mix(Material a, Material b, float wa, float wb){ return MATERIALS.mix(a,b,wa,wb); }
        };
        for(Vec3 axis : List.of(new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1))){
            Vec3 cross = PlumeVolumeMerger.side(axis);
            var first = volume(axis.scale(-3),axis,6,BEAM);
            var second = volume(cross.scale(-3),cross,6,BEAM);
            var joined = PlumeVolumeMerger.merge(List.of(first,second),materials);
            check(joined.size() == 1 && joined.getFirst().fields().size() == 2,"Crossing ion plumes share one proxy on every facing");
            var fields = joined.getFirst().fields();
            check(fields.contains(first.fields().getFirst()) && fields.contains(second.fields().getFirst()),"Merging retains exact nozzle axes, widths and fade ranges");
            double alone = density(first.fields(),axis.scale(2)), outside = density(fields,axis.scale(2));
            check(Math.abs(outside-alone) < 1E-8,"Crossing never increases density along a non-overlapping part of either plume");
            check(density(fields,Vec3.ZERO) > density(first.fields(),Vec3.ZERO)*1.99,"Two overlapping fields add density only at the intersection");
            var coincident = PlumeVolumeMerger.merge(List.of(first,first,first),materials).getFirst();
            check(Math.abs(density(coincident.fields(),Vec3.ZERO)/density(first.fields(),Vec3.ZERO)-3) < 1E-6,"Three coincident plumes retain three density contributions");
        }
        var longBeam = volume(new Vec3(0,0,-5),new Vec3(0,0,1),10,BEAM);
        var shortBeam = volume(new Vec3(-1,0,0),new Vec3(1,0,0),2,BEAM);
        var joined = PlumeVolumeMerger.merge(List.of(longBeam,shortBeam),materials);
        check(joined.size() == 1 && density(joined.getFirst().fields(),new Vec3(0,0,3)) == density(longBeam.fields(),new Vec3(0,0,3)),
                "Different reach and power do not extend density beyond a source's own plume");
        var grid = new ArrayList<PlumeVolumeMerger.Volume<Material>>();
        for(int x=0;x<4;x++) for(int y=0;y<4;y++) grid.add(volume(new Vec3(x,y,0),new Vec3(0,0,1),7.5F,BEAM));
        check(PlumeVolumeMerger.merge(grid,materials).size() == 1,"Preserving local density still batches a sixteen-nozzle bank");
        for(Vec3 axis : List.of(new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1))){
            Vec3 side = PlumeVolumeMerger.side(axis);
            var bank = new ArrayList<PlumeVolumeMerger.Volume<Material>>();
            for(int idx=0;idx<3;idx++){
                Vec3 from = side.scale(idx);
                bank.add(new PlumeVolumeMerger.Volume<>(from,from.add(axis.scale(12)),.54F,.54F,0,1,.35F,.54F*.54F,1,BEAM));
            }
            var fused = PlumeVolumeMerger.merge(bank,materials);
            check(fused.size() == 1 && fused.getFirst().sources() == 3,"Actual ion nozzle radii merge across a three-thruster bank on every facing");
            check(fused.getFirst().fields().size() == 1,"Parallel nozzles form one continuous haze and one central beam, not separate beams inside a common draw box");
            var field = fused.getFirst().fields().getFirst();
            check(field.from().distanceTo(side) < 1E-6 && Math.max(field.radiusX(),field.radiusY()) > 1.5,
                    "The fused field covers the complete bank around its shared centre");
            double original = bank.stream().mapToDouble(v -> v.opacity()*v.radiusX()*v.radiusY()).sum();
            check(Math.abs(field.opacity()*field.radiusX()*field.radiusY()-original) < 1E-6,
                    "Fusing parallel beams preserves their total density contribution");
            var crossing = volume(axis.scale(6).subtract(side.scale(2)),side,6,BEAM);
            var crossed = PlumeVolumeMerger.merge(List.of(fused.getFirst(),crossing),materials).getFirst();
            check(crossed.fields().size() == 2,"A beam crossing a fused bank retains its own local density field");
        }
    }

    private static double density(List<PlumeVolumeMerger.Field> fields, Vec3 point){
        double sum = 0;
        for(var field : fields){
            Vec3 local = field.localPosition(point);
            if(local.z < 0 || local.z > field.from().distanceTo(field.to()) || Math.abs(local.x)>field.radiusX() || Math.abs(local.y)>field.radiusY()) continue;
            sum += field.opacity()*Math.exp(-3*(local.x*local.x/(field.radiusX()*field.radiusX())+local.y*local.y/(field.radiusY()*field.radiusY())));
        }
        return sum;
    }

    private static PlumeVolumeMerger.Volume<Material> volume(Vec3 origin,Vec3 axis,float length,Material material){
        return new PlumeVolumeMerger.Volume<>(origin,origin.add(axis.scale(length)),.65F,.65F,0,1,.9F,.65F*.65F,1,material);
    }
    private static void check(boolean result,String message){checks++;if(!result)throw new AssertionError(message);}
}
