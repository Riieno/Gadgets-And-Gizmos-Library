package com.rieno.gadgetsandgizmos.lib.client.view;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.opengl.GL43C.*;
import static org.lwjgl.opengl.GL45C.*;
import static org.lwjgl.opengl.GL46C.*;

// Retain shared bindings used by terrain, entity, shader and compute renderers
final class ViewGpuBindings{
    private final GLCapabilities caps = GL.getCapabilities();
    private final boolean samplersSupported = caps.OpenGL33 || caps.GL_ARB_sampler_objects;
    private final boolean storageSupported = caps.OpenGL43 || caps.GL_ARB_shader_storage_buffer_object;
    private final boolean imagesSupported = caps.OpenGL42 || caps.GL_ARB_shader_image_load_store;
    private final boolean indirectSupported = caps.OpenGL40 || caps.GL_ARB_draw_indirect;
    private final boolean computeSupported = caps.OpenGL43 || caps.GL_ARB_compute_shader;
    private final boolean clipSupported = caps.OpenGL45 || caps.GL_ARB_clip_control;
    private final boolean parameterSupported = caps.OpenGL46 || caps.GL_ARB_indirect_parameters;
    private final int[] textureTargets = {GL_TEXTURE_1D, GL_TEXTURE_2D, GL_TEXTURE_3D, GL_TEXTURE_1D_ARRAY,
            GL_TEXTURE_2D_ARRAY, GL_TEXTURE_RECTANGLE, GL_TEXTURE_CUBE_MAP, GL_TEXTURE_BUFFER,
            GL_TEXTURE_2D_MULTISAMPLE, GL_TEXTURE_2D_MULTISAMPLE_ARRAY};
    private final int[] textureBindings = {GL_TEXTURE_BINDING_1D, GL_TEXTURE_BINDING_2D, GL_TEXTURE_BINDING_3D,
            GL_TEXTURE_BINDING_1D_ARRAY, GL_TEXTURE_BINDING_2D_ARRAY, GL_TEXTURE_BINDING_RECTANGLE,
            GL_TEXTURE_BINDING_CUBE_MAP, GL_TEXTURE_BINDING_BUFFER, GL_TEXTURE_BINDING_2D_MULTISAMPLE,
            GL_TEXTURE_BINDING_2D_MULTISAMPLE_ARRAY};
    private final int[][] textures = new int[glGetInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS)][textureTargets.length];
    private final int[] samplers = new int[textures.length];
    private final Bindings uniforms = new Bindings(GL_UNIFORM_BUFFER, GL_UNIFORM_BUFFER_BINDING,
            GL_UNIFORM_BUFFER_START, GL_UNIFORM_BUFFER_SIZE, GL_MAX_UNIFORM_BUFFER_BINDINGS);
    private final Bindings storage = !storageSupported ? null : new Bindings(GL_SHADER_STORAGE_BUFFER,
            GL_SHADER_STORAGE_BUFFER_BINDING, GL_SHADER_STORAGE_BUFFER_START,
            GL_SHADER_STORAGE_BUFFER_SIZE, GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS);
    private final int[][] images = new int[imagesSupported ? glGetInteger(GL_MAX_IMAGE_UNITS) : 0][6];
    private final int[] stencil = new int[14];
    private final int[] capabilities = {GL_RASTERIZER_DISCARD, GL_DEPTH_CLAMP, GL_PRIMITIVE_RESTART,
            GL_PROGRAM_POINT_SIZE, GL_FRAMEBUFFER_SRGB, GL_POLYGON_OFFSET_POINT, GL_POLYGON_OFFSET_LINE,
            GL_POLYGON_OFFSET_FILL, GL_COLOR_LOGIC_OP, GL_SAMPLE_ALPHA_TO_COVERAGE, GL_SAMPLE_ALPHA_TO_ONE,
            GL_SAMPLE_COVERAGE, GL_MULTISAMPLE};
    private final boolean[] enabled = new boolean[capabilities.length];
    private final boolean[] clipDistances = new boolean[glGetInteger(GL_MAX_CLIP_DISTANCES)];
    private final int restartIndex = glGetInteger(GL_PRIMITIVE_RESTART_INDEX);
    private final int pixelPack = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
    private final int pixelUnpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private final int copyRead = glGetInteger(GL_COPY_READ_BUFFER_BINDING);
    private final int copyWrite = glGetInteger(GL_COPY_WRITE_BUFFER_BINDING);
    private final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
    private final int cullFace = glGetInteger(GL_CULL_FACE_MODE);
    private final int frontFace = glGetInteger(GL_FRONT_FACE);
    private final int[] polygonMode = new int[2];
    private final int indirect = indirectSupported ? glGetInteger(GL_DRAW_INDIRECT_BUFFER_BINDING) : 0;
    private final int dispatch = computeSupported ? glGetInteger(GL_DISPATCH_INDIRECT_BUFFER_BINDING) : 0;
    private final int parameter = parameterSupported ? glGetInteger(GL_PARAMETER_BUFFER_BINDING) : 0;
    private final int origin = clipSupported ? glGetInteger(GL_CLIP_ORIGIN) : 0;
    private final int clipDepth = clipSupported ? glGetInteger(GL_CLIP_DEPTH_MODE) : 0;

    ViewGpuBindings(){
        int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        try{
            for(int unit = 0; unit < textures.length; unit++){
                glActiveTexture(GL_TEXTURE0 + unit);
                for(int idx = 0; idx < textureBindings.length; idx++) textures[unit][idx] = glGetInteger(textureBindings[idx]);
                if(samplersSupported) samplers[unit] = glGetIntegeri(GL_SAMPLER_BINDING, unit);
            }
        }finally{ glActiveTexture(activeTexture); }
        int[] imageKeys = {GL_IMAGE_BINDING_NAME, GL_IMAGE_BINDING_LEVEL, GL_IMAGE_BINDING_LAYERED,
                GL_IMAGE_BINDING_LAYER, GL_IMAGE_BINDING_ACCESS, GL_IMAGE_BINDING_FORMAT};
        for(int unit = 0; unit < images.length; unit++){
            for(int idx = 0; idx < imageKeys.length; idx++) images[unit][idx] = glGetIntegeri(imageKeys[idx], unit);
        }
        int[] stencilKeys = {GL_STENCIL_FUNC, GL_STENCIL_REF, GL_STENCIL_VALUE_MASK, GL_STENCIL_WRITEMASK,
                GL_STENCIL_FAIL, GL_STENCIL_PASS_DEPTH_FAIL, GL_STENCIL_PASS_DEPTH_PASS,
                GL_STENCIL_BACK_FUNC, GL_STENCIL_BACK_REF, GL_STENCIL_BACK_VALUE_MASK, GL_STENCIL_BACK_WRITEMASK,
                GL_STENCIL_BACK_FAIL, GL_STENCIL_BACK_PASS_DEPTH_FAIL, GL_STENCIL_BACK_PASS_DEPTH_PASS};
        for(int idx = 0; idx < stencilKeys.length; idx++) stencil[idx] = glGetInteger(stencilKeys[idx]);
        for(int idx = 0; idx < capabilities.length; idx++) enabled[idx] = glIsEnabled(capabilities[idx]);
        for(int idx = 0; idx < clipDistances.length; idx++) clipDistances[idx] = glIsEnabled(GL_CLIP_DISTANCE0 + idx);
        glGetIntegerv(GL_POLYGON_MODE, polygonMode);
    }

    // Restore actual bindings after Minecraft has restored its cached draw state
    void restore(){
        uniforms.restore();
        if(storage != null) storage.restore();
        int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        try{
            for(int unit = 0; unit < textures.length; unit++){
                glActiveTexture(GL_TEXTURE0 + unit);
                for(int idx = 0; idx < textureTargets.length; idx++){
                    int texture = textures[unit][idx];
                    glBindTexture(textureTargets[idx], texture == 0 || glIsTexture(texture) ? texture : 0);
                }
                int sampler = samplers[unit];
                if(samplersSupported) glBindSampler(unit, sampler == 0 || glIsSampler(sampler) ? sampler : 0);
            }
        }finally{ glActiveTexture(activeTexture); }
        for(int unit = 0; unit < images.length; unit++){
            int[] image = images[unit];
            int texture = image[0];
            glBindImageTexture(unit, texture == 0 || glIsTexture(texture) ? texture : 0,
                    image[1], image[2] != 0, image[3], image[4], image[5]);
        }
        glBindBuffer(GL_PIXEL_PACK_BUFFER, retainedBuffer(pixelPack));
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, retainedBuffer(pixelUnpack));
        glBindBuffer(GL_COPY_READ_BUFFER, retainedBuffer(copyRead));
        glBindBuffer(GL_COPY_WRITE_BUFFER, retainedBuffer(copyWrite));
        glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer == 0 || glIsRenderbuffer(renderbuffer) ? renderbuffer : 0);
        if(indirectSupported) glBindBuffer(GL_DRAW_INDIRECT_BUFFER, retainedBuffer(indirect));
        if(computeSupported) glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, retainedBuffer(dispatch));
        if(parameterSupported) glBindBuffer(GL_PARAMETER_BUFFER, retainedBuffer(parameter));
        if(clipSupported) glClipControl(origin, clipDepth);
        for(int idx = 0; idx < capabilities.length; idx++) enable(capabilities[idx], enabled[idx]);
        for(int idx = 0; idx < clipDistances.length; idx++) enable(GL_CLIP_DISTANCE0 + idx, clipDistances[idx]);
        glPrimitiveRestartIndex(restartIndex);
        glCullFace(cullFace);
        glFrontFace(frontFace);
        glPolygonMode(GL_FRONT_AND_BACK, polygonMode[0]);
        glStencilFuncSeparate(GL_FRONT, stencil[0], stencil[1], stencil[2]);
        glStencilMaskSeparate(GL_FRONT, stencil[3]);
        glStencilOpSeparate(GL_FRONT, stencil[4], stencil[5], stencil[6]);
        glStencilFuncSeparate(GL_BACK, stencil[7], stencil[8], stencil[9]);
        glStencilMaskSeparate(GL_BACK, stencil[10]);
        glStencilOpSeparate(GL_BACK, stencil[11], stencil[12], stencil[13]);
    }

    private static int retainedBuffer(int id){ return id == 0 || glIsBuffer(id) ? id : 0; }
    private static void enable(int capability, boolean value){
        if(value) glEnable(capability);
        else glDisable(capability);
    }

    // Capture the actual slot count and ranges instead of assuming a backend's binding layout
    private static final class Bindings{
        private final int target, generic;
        private final int[] ids;
        private final long[] starts, sizes;

        private Bindings(int target, int binding, int start, int size, int limit){
            this.target = target;
            generic = glGetInteger(binding);
            ids = new int[glGetInteger(limit)];
            starts = new long[ids.length];
            sizes = new long[ids.length];
            for(int idx = 0; idx < ids.length; idx++){
                ids[idx] = glGetIntegeri(binding, idx);
                starts[idx] = glGetInteger64i(start, idx);
                sizes[idx] = glGetInteger64i(size, idx);
            }
        }

        private void restore(){
            for(int idx = 0; idx < ids.length; idx++){
                int id = retainedBuffer(ids[idx]);
                if(id == 0 || sizes[idx] == 0) glBindBufferBase(target, idx, id);
                else glBindBufferRange(target, idx, id, starts[idx], sizes[idx]);
            }
            glBindBuffer(target, retainedBuffer(generic));
        }
    }
}
