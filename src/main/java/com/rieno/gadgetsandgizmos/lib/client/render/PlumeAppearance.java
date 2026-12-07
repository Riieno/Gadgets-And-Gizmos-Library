package com.rieno.gadgetsandgizmos.lib.client.render;

// Material snapshots and their merge policy are shared by the trail builder and draw queue.
record PlumeAppearance(float reach, float radius, MetaballPlumeRenderer.Palette palette, float opacity,
                              boolean metaballs, MetaballPlumeRenderer.Profile profile, MetaballPlumeRenderer.BlendMode blend){
    static final PlumeVolumeMerger.Materials<PlumeAppearance> MATERIALS = new PlumeVolumeMerger.Materials<>(){
        @Override public PlumeAppearance trailMaterial(PlumeAppearance first, PlumeAppearance second, float split){
            if(!compatible(first,second) || first.reach()!=second.reach() || first.radius()!=second.radius()
                    || first.opacity()!=second.opacity()) return null;
            if(first.palette().equals(second.palette())) return first;
            int[] colors=first.palette().samples().clone();
            for(int idx=0;idx<colors.length;idx++) if(idx/(float)(colors.length-1) >= split) colors[idx]=second.palette().samples()[idx];
            return new PlumeAppearance(first.reach(),first.radius(),new MetaballPlumeRenderer.Palette(colors),first.opacity(),
                    first.metaballs(),first.profile(),first.blend());
        }
        @Override public boolean spatialFields(PlumeAppearance material){ return material.profile() == MetaballPlumeRenderer.Profile.ION; }
        @Override public boolean compatible(PlumeAppearance a, PlumeAppearance b){
            return a.profile() == b.profile() && a.blend() == b.blend() && a.metaballs() == b.metaballs();
        }
        @Override public PlumeAppearance mix(PlumeAppearance a, PlumeAppearance b, float firstWeight, float secondWeight){
            if(a.palette().equals(b.palette())) return a;
            int[] colors = new int[a.palette().samples().length];
            float fraction = secondWeight / Math.max(firstWeight + secondWeight, .00001F);
            for(int idx = 0; idx < colors.length; idx++){
                colors[idx] = com.rieno.gadgetsandgizmos.lib.color.ColorGradient.blend(
                        a.palette().samples()[idx], b.palette().samples()[idx], fraction);
            }
            return new PlumeAppearance(a.reach(), a.radius(), new MetaballPlumeRenderer.Palette(colors),
                    a.opacity(), a.metaballs(), a.profile(), a.blend());
        }
    };
}
