package com.rieno.gadgetsandgizmos.lib.client.view;

// Preserve optional camera uniform contents as well as the GPU buffer binding
final class ViewVeilState{
    private ViewVeilState(){}

    static Runnable save(){
        try{
            Class<?> system = Class.forName("foundry.veil.api.client.render.VeilRenderSystem");
            Object renderer = system.getMethod("renderer").invoke(null);
            if(renderer == null) return () -> {};
            Object matrices = renderer.getClass().getMethod("getCameraMatrices").invoke(renderer);
            Class<?> type = Class.forName("foundry.veil.api.client.render.CameraMatrices");
            Object prev = type.getConstructor().newInstance();
            type.getMethod("backup", type).invoke(matrices, prev);
            var restore = type.getMethod("restore", type);
            return () -> {
                try{ restore.invoke(matrices, prev); }
                catch(ReflectiveOperationException err){ throw new IllegalStateException("Unable to restore Veil camera uniforms", err); }
            };
        }catch(ClassNotFoundException err){
            return () -> {};
        }catch(ReflectiveOperationException err){
            throw new IllegalStateException("Unable to retain Veil camera uniforms", err);
        }
    }
}
