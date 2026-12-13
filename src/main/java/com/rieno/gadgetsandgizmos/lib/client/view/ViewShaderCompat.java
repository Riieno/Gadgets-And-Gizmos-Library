package com.rieno.gadgetsandgizmos.lib.client.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

// Supply a secondary Iris pipeline without rebuilding shader packs or changing mesh formats
public final class ViewShaderCompat{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Map<Class<?>, Object> PIPELINES = new HashMap<>();
    private static Field vertexLayout;
    private static boolean vertexLayoutChecked;
    private static volatile Boolean primaryShaderPack;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Prevent construction of the optional shader adapter
    private ViewShaderCompat(){}

    // Secondary pipeline selection must not make other mods reconfigure the player's terrain backend
    public static boolean shaderPackInUse(boolean actual){
        Boolean retained = primaryShaderPack;
        return retained == null ? actual : retained;
    }
    // Upload the layout carried by the mesh even if shaders changed during compilation
    public static void withMeshFormat(Runnable upload){
        if(!vertexLayoutChecked){
            vertexLayoutChecked = true;
            try{
                Class<?> type = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
                vertexLayout = type.getField("renderWithExtendedVertexFormat");
            }catch(ClassNotFoundException err){
                vertexLayout = null;
            }catch(NoSuchFieldException err){
                throw new IllegalStateException("Iris vertex layout contract is unavailable", err);
            }
        }
        if(vertexLayout == null){
            upload.run();
            return;
        }
        try{
            boolean prev = vertexLayout.getBoolean(null);
            vertexLayout.setBoolean(null, false);
            try{
                upload.run();
            }finally{
                vertexLayout.setBoolean(null, prev);
            }
        }catch(IllegalAccessException err){
            throw new IllegalStateException("Iris vertex layout could not be restored", err);
        }
    }
    // Retain Iris's concrete vanilla behavior while preserving the player's terrain settings
    public static Object capturePipeline(Object original){
        try{
            Class<?> contract = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline",
                    false, original.getClass().getClassLoader());
            Object retained = PIPELINES.get(contract);
            if(retained == null){
                retainVanillaPipeline(original);
                retained = PIPELINES.get(contract);
            }
            if(retained == null) throw new IllegalStateException("Iris's original vanilla pipeline has not been retained");
            return retained;
        }catch(ClassNotFoundException err){
            throw new IllegalStateException("Iris world pipeline contract is unavailable", err);
        }
    }

    // Retain the stateless pipeline Iris creates before choosing a shader pack, without running its constructor again
    public static void retainVanillaPipeline(Object manager){
        try{
            ClassLoader loader = manager.getClass().getClassLoader();
            Class<?> contract = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline", false, loader);
            Class<?> vanilla = Class.forName("net.irisshaders.iris.pipeline.VanillaRenderingPipeline", false, loader);
            if(vanilla.isInstance(manager)){
                PIPELINES.putIfAbsent(contract, manager);
                return;
            }
            for(Field field : manager.getClass().getDeclaredFields()){
                if(field.getType() != contract || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(manager);
                if(vanilla.isInstance(value)) PIPELINES.putIfAbsent(contract, value);
            }
        }catch(ReflectiveOperationException err){
            throw new IllegalStateException("Unable to retain Iris's original vanilla pipeline", err);
        }
    }
    // Keep direct pipeline field reads consistent with Iris's public accessors during capture
    public static Runnable useCapturePipeline(){
        try{
            Class<?> iris = Class.forName("net.irisshaders.iris.Iris", false, ViewShaderCompat.class.getClassLoader());
            Object manager = iris.getMethod("getPipelineManager").invoke(null);
            Class<?> contract = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline", false,
                    manager.getClass().getClassLoader());
            Field pipeline = null;
            for(Field field : manager.getClass().getDeclaredFields()){
                if(field.getType() != contract || Modifier.isStatic(field.getModifiers())) continue;
                pipeline = field;
                break;
            }
            if(pipeline == null) throw new IllegalStateException("Iris pipeline field is unavailable");
            pipeline.setAccessible(true);
            Object prev = pipeline.get(manager);
            Boolean prevShaderPack = primaryShaderPack;
            Object capture = capturePipeline(manager);
            primaryShaderPack = prev != null && !capture.getClass().isInstance(prev);
            pipeline.set(manager, capture);
            Field slot = pipeline;
            return () -> {
                try{ slot.set(manager, prev); }
                catch(IllegalAccessException err){ throw new IllegalStateException("Unable to restore Iris pipeline", err); }
                finally{ primaryShaderPack = prevShaderPack; }
            };
        }catch(ClassNotFoundException err){
            return () -> {};
        }catch(ReflectiveOperationException err){
            throw new IllegalStateException("Unable to select the camera's Iris pipeline", err);
        }
    }
    // Decode Iris terrain for the plain feed shader without changing the player's mesh settings
    public static String terrainShader(ResourceLocation name, String src){
        if(!ViewSceneRenderer.isCapturing() || !"sodium".equals(name.getNamespace())
                || !"include/chunk_vertex.glsl".equals(name.getPath())) return src;
        try{
            Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
            Object settings = type.getField("INSTANCE").get(null);
            Object format = type.getMethod("getVertexFormat").invoke(settings);
            if(!format.getClass().getName().contains("XHFPModelVertexType")) return src;
            // Iris stores uncentred light coordinates and tangent handedness in the material byte
            src = src.replace("_vert_tex_light_coord = vec2(a_LightAndData.xy) / vec2(256.0);",
                    "_vert_tex_light_coord = (vec2(a_LightAndData.xy) + vec2(8.0)) / vec2(256.0);")
                    .replace("_material_params = a_LightAndData[2];", "_material_params = 3u;");
            // Apply separate ambient occlusion to colour while keeping cutout opacity independent
            if((boolean) type.getMethod("shouldUseSeparateAo").invoke(settings)){
                src = src.replace("_vert_color = a_Color;", "_vert_color = vec4(a_Color.rgb * a_Color.a, 1.0);");
            }
        }catch(ClassNotFoundException err){
            return src;
        }catch(ReflectiveOperationException err){
            throw new IllegalStateException("Iris terrain layout is unavailable", err);
        }
        return src;
    }
}
