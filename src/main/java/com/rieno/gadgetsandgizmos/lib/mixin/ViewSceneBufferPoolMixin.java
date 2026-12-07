package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneBufferPoolAccess;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.SectionBufferBuilderPool;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Queue;

// Free both idle packs and packs returned after a secondary renderer has been disposed
@Mixin(SectionBufferBuilderPool.class)
public abstract class ViewSceneBufferPoolMixin implements ViewSceneBufferPoolAccess{
    @Shadow @Final private Queue<SectionBufferBuilderPack> freeBuffers;
    @Shadow private volatile int freeBufferCount;
    @Unique private boolean gadgetsngizmos$closed;

    @WrapMethod(method = "acquire")
    private SectionBufferBuilderPack acquireViewPack(Operation<SectionBufferBuilderPack> original){
        synchronized(this){ return original.call(); }
    }

    @WrapMethod(method = "release")
    private void releaseViewPack(SectionBufferBuilderPack pack, Operation<Void> original){
        synchronized(this){
            if(gadgetsngizmos$closed) pack.close();
            else original.call(pack);
        }
    }

    @Override
    public synchronized void gadgetsngizmos$closeViewPool(){
        gadgetsngizmos$closed = true;
        SectionBufferBuilderPack pack;
        while((pack = freeBuffers.poll()) != null) pack.close();
        freeBufferCount = 0;
    }
}
