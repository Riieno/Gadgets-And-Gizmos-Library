package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.rieno.gadgetsandgizmos.lib.mixin.ViewSceneRenderSystemAccess;
import com.rieno.gadgetsandgizmos.lib.mixin.ViewSceneShaderAccess;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.GlStateBackup;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

// Isolate miniature block/entity draws without capturing a complete secondary world or GPU compute state
public final class RenderDrawScope implements AutoCloseable{
    private static final ThreadLocal<RenderDrawScope> ACTIVE = new ThreadLocal<>();
    private final RenderDrawScope parent;
    private final State state;
    private boolean closed;

    private RenderDrawScope(){
        parent = ACTIVE.get();
        state = parent == null ? new State() : null;
        ACTIVE.set(this);
    }
    public static RenderDrawScope enter(){ return new RenderDrawScope(); }
    @Override public void close(){
        if(closed) return;
        closed = true;
        try{ if(state != null) state.restore(); }
        finally{ if(parent == null) ACTIVE.remove(); else ACTIVE.set(parent); }
    }

    private static final class State{
        private final GlStateBackup gl = new GlStateBackup();
        private final int vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int cachedProgram = ViewSceneShaderAccess.gadgetsngizmos$getProgram();
        private final ShaderInstance applied = ViewSceneShaderAccess.gadgetsngizmos$getShader();
        private final ShaderInstance shader = RenderSystem.getShader();
        private final int activeTexture = GlStateManager._getActiveTexture();
        private final int actualTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int[] textures = new int[12];
        private final int[] shaderTextures = ViewSceneRenderSystemAccess.gadgetsngizmos$textures().clone();
        private final float[] color = RenderSystem.getShaderColor().clone();
        private final float[] fog = RenderSystem.getShaderFogColor().clone();
        private final float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        private final com.mojang.blaze3d.shaders.FogShape fogShape = RenderSystem.getShaderFogShape();
        private final Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        private final Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        private final com.mojang.blaze3d.vertex.VertexSorting sorting = RenderSystem.getVertexSorting();

        private State(){
            RenderSystem.backupGlState(gl);
            for(int unit = 0; unit < textures.length; unit++){
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit);
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                textures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            }
            GlStateManager._activeTexture(activeTexture); GL13.glActiveTexture(actualTexture);
            BufferUploader.invalidate(); GlStateManager._glBindVertexArray(0);
        }

        private void restore(){
            RenderSystem.restoreGlState(gl);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
            RenderSystem.setShaderFogStart(fogStart); RenderSystem.setShaderFogEnd(fogEnd); RenderSystem.setShaderFogShape(fogShape);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.getModelViewStack().set(modelView); RenderSystem.applyModelViewMatrix();
            for(int unit = 0; unit < shaderTextures.length; unit++) RenderSystem.setShaderTexture(unit, shaderTextures[unit]);
            for(int unit = 0; unit < textures.length; unit++){
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + unit); GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[unit]); GlStateManager._bindTexture(textures[unit]);
            }
            GlStateManager._activeTexture(activeTexture); GL13.glActiveTexture(actualTexture);
            ViewSceneShaderAccess.gadgetsngizmos$setProgram(cachedProgram); ViewSceneShaderAccess.gadgetsngizmos$setShader(applied);
            GlStateManager._glUseProgram(program);
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vertexArray != 0 && !GL30.glIsVertexArray(vertexArray) ? 0 : vertexArray);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer != 0 && !GL15.glIsBuffer(arrayBuffer) ? 0 : arrayBuffer);
        }
    }
}
