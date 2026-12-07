package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

// Exercise the production material and mesher with real, independently phased rainbow emission histories.
public final class PlumePipelineChecks{
    public static void main(String[] args){
        temporalBanks();
        for(var axis : List.of(new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1))){
            Vec3 side=PlumeVolumeMerger.side(axis), up=axis.cross(side);
            var input=new ArrayList<PlumeVolumeMerger.Volume<PlumeAppearance>>();
            for(int nozzle=0;nozzle<9;nozzle++){
                var trail=new WorldPlumeTrail<PlumeAppearance>();
                Vec3 origin=side.scale(nozzle%3).add(up.scale(nozzle/3));
                double born=nozzle*.037;
                for(int frame=0;frame<=400;frame++){
                    double time=born+frame*.1;
                    trail.update(time,origin,axis,1,25,appearance(time),null);
                }
                double now=41;
                trail.update(now,origin,axis,1,25,appearance(now),null);
                WorldPlumeMesh.append(input,trail,now,origin,PlumeAppearance::radius,PlumeAppearance::opacity,
                        PlumeAppearance::reach,PlumeAppearance.MATERIALS,null);
            }
            System.out.println("Rainbow bank: " + input.size() + " trail volumes for 9 nozzles on " + axis);
            if(input.size()!=9) throw new AssertionError("Each straight rainbow history must become one nozzle volume before spatial merging");
            var result=PlumeVolumeMerger.merge(input,PlumeAppearance.MATERIALS);
            if(result.size()!=1 || result.getFirst().sources()!=9 || result.getFirst().fields().size()!=1)
                throw new AssertionError("Nine rainbow thrusters must render as one merged field; got " + result.size()
                        + ": " + result.stream().map(volume -> volume.sources()+" sources/"+volume.fields().size()+" fields").toList());
            var interrupted=new ArrayList<>(input);
            var centre=interrupted.get(4);
            interrupted.set(4,new PlumeVolumeMerger.Volume<>(centre.from(),centre.from().add(axis.scale(1.5)),
                    .54F,.54F,0,.06F,.35F,.54F*.54F,1,centre.material()));
            var aroundWall=PlumeVolumeMerger.merge(interrupted,PlumeAppearance.MATERIALS);
            long longFields=aroundWall.stream().flatMap(volume -> volume.fields().stream())
                    .filter(field -> field.from().distanceTo(field.to())>10).count();
            if(longFields!=1) throw new AssertionError("A clipped centre plume must not prevent the other eight from fusing; got " + longFields);
        }
        System.out.println("Plume pipeline checks passed: six nine-nozzle banks with independent emission phases");
    }

    private static void temporalBanks(){
        int checked=0;
        for(var axis : List.of(new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1))){
            for(double phase : new double[]{0,.037}){
                Vec3 side=PlumeVolumeMerger.side(axis), up=axis.cross(side), base=new Vec3(1214,83,-900);
                var trails=new ArrayList<WorldPlumeTrail<PlumeAppearance>>();
                for(int nozzle=0;nozzle<9;nozzle++){
                    var trail=new WorldPlumeTrail<PlumeAppearance>(); trails.add(trail);
                    Vec3 origin=base.add(side.scale(nozzle%3)).add(up.scale(nozzle/3));
                    for(int frame=0;frame<=400;frame++){
                        double time=nozzle*phase+frame*.1;
                        trail.update(time,origin,axis,1,25,appearance(time),null);
                    }
                }
                for(int tick=42;tick<62;tick++) for(double fraction : new double[]{0,.00001,.00004,.0001,.0005,.001,.003,.02,.037,.0371,.1,.333,.5,.999,.9999,.99999}){
                    double time=tick+fraction;
                    var input=new ArrayList<PlumeVolumeMerger.Volume<PlumeAppearance>>();
                    for(int nozzle=0;nozzle<9;nozzle++){
                        Vec3 origin=base.add(side.scale(nozzle%3)).add(up.scale(nozzle/3));
                        var trail=trails.get(nozzle);
                        trail.update(time,origin,axis,1,25,appearance(time),null);
                        WorldPlumeMesh.append(input,trail,time,origin,PlumeAppearance::radius,PlumeAppearance::opacity,
                                PlumeAppearance::reach,PlumeAppearance.MATERIALS,null);
                    }
                    var merged=PlumeVolumeMerger.merge(input,PlumeAppearance.MATERIALS);
                    if(input.size()!=9 || merged.size()!=1 || merged.getFirst().fields().size()!=1){
                        throw new AssertionError("Steady bank split at time " + time + " on " + axis + " phase " + phase
                                + ": " + input.size()+" slices, " + merged.stream().map(v->v.sources()+" sources/"+v.fields().size()+" fields").toList()
                                + "; slices=" + input.stream().limit(4).map(v->v.start()+".."+v.end()+" length="+v.from().distanceTo(v.to())).toList());
                    }
                    checked++;
                }
            }
        }
        System.out.println("Stable temporal plume banks passed: " + checked + " frames across emission boundaries");
    }

    private static PlumeAppearance appearance(double time){
        int[] colors=new int[32];
        for(int idx=0;idx<32;idx++){
            float hue=(float)((time/240+idx/31D*.9)%1);
            colors[idx]=net.minecraft.util.Mth.hsvToRgb(hue,.92F,1);
        }
        return new PlumeAppearance(25,.54F,new MetaballPlumeRenderer.Palette(colors),.35F,true,
                MetaballPlumeRenderer.Profile.ION,MetaballPlumeRenderer.BlendMode.ADDITIVE);
    }
}
