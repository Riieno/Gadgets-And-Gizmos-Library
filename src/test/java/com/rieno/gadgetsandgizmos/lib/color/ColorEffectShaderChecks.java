package com.rieno.gadgetsandgizmos.lib.color;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectShaderPreset;
import com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectVertexConsumer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

// Verify preset transport and optionally compare the installed shader's GPU pixels with the CPU sampler
public final class ColorEffectShaderChecks{
    private static final ResourceLocation ID = ResourceLocation.parse("test:colour_preset");
    private static int checks;

    // Run portable transport checks before the optional hidden OpenGL window
    public static void main(String[] args) throws Exception{
        var gradient = new ColorEffectPreset(ColorEffectPreset.Mode.GRADIENT, 0xFFFFFF, List.of(
                new ColorEffectPreset.Stop(0, 0xFF0000), new ColorEffectPreset.Stop(.33F, 0xFFFF00),
                new ColorEffectPreset.Stop(.6F, 0x00FF00), new ColorEffectPreset.Stop(.85F, 0x0088FF),
                new ColorEffectPreset.Stop(1, 0)), false, true);
        Map<String, float[]> values = new HashMap<>();
        ColorEffectShaderPreset.upload(gradient, 360, values::put);
        check(values.get("ColorEffectCount")[0] == 5, "Transport every gradient stop");
        check(values.get("ColorEffectPhase")[0] == .5F, "Animation uses game ticks");
        check(values.get("ColorEffectAnimated")[0] == 0, "Static gradients stay spatial");
        check(values.get("ColorEffectColor2")[1] == 1, "Keep intermediate colours rather than only the endpoints");
        ColorEffectShaderPreset.upload(ColorEffectPreset.DEFAULT, Double.NaN, values::put);
        check(values.get("ColorEffectMode")[0] == -1, "An undyed draw resets the preceding preset");
        check(values.get("ColorEffectPhase")[0] == 0, "Invalid clocks stay finite");
        check(values.get("ColorEffectPosition15")[0] == 1, "Unused stops are overwritten");

        var captured = new Capture();
        var matrix = new Matrix4f().translation(2, 3, 4).rotateZ((float)Math.PI / 2);
        var point = matrix.transformPosition(0, -2, 0, new org.joml.Vector3f());
        var progress = ColorEffectVertexConsumer.localProgress(matrix, (x, y, z) -> -y / 4);
        var consumer = ColorEffectVertexConsumer.shaderProgress(captured, progress);
        consumer.addVertex(point.x, point.y, point.z).setUv(.25F, .75F).setColor(20, 80, 200, 73);
        check(Math.abs(captured.progress - .5F) < .0001F, "Progress follows the exhaust after rotation and translation");
        check(captured.red == 20 && captured.blue == 200 && captured.alpha == 73, "Native style colours and alpha survive");
        check(captured.v == .75F, "Native heat UVs stay independent of gradient progress");
        consumer.addVertex(point.x, point.y, point.z).setColor(200, 80, 20, 110).setUv(.5F, .1F);
        check(Math.abs(captured.progress - .5F) < .0001F, "Both colour/UV write orders retain progress");
        check(ColorEffectContext.current() == null, "No initial preset leaks into deferred draws");
        try(var outer = ColorEffectContext.push(gradient, 10)){
            var snapshot = ColorEffectContext.current();
            try(var inner = ColorEffectContext.push(ColorEffectPreset.DEFAULT, 20)){
                check(ColorEffectContext.current().time() == 20, "Adjacent draws have independent clocks");
            }
            check(ColorEffectContext.current() == snapshot, "Nested draws restore the original preset");
        }
        check(ColorEffectContext.current() == null, "The final draw releases its preset");

        String vertex = "#version 150\nin vec3 Position;\nout vec4 vertexColor;\nvoid main(){gl_Position=vec4(Position,1);vertexColor=vec4(1);}\n";
        String fragment = "#version 150\nin vec4 vertexColor;\nout vec4 fragColor;\nvoid main(){fragColor=vertexColor;}\n";
        String json = "{\"attributes\":[\"Position\"],\"uniforms\":[],\"blend\":{},\"vertex\":\"test:source\",\"fragment\":\"test:source\"}";
        var description = JsonParser.parseString(ColorEffectShaderPreset.transform(json, ".json", ID)).getAsJsonObject();
        check(description.get("fragment").getAsString().equals(ID.toString()), "Reloads use the derived program ID");
        check(!description.has("blend"), "The selected render type controls blending");
        check(description.getAsJsonArray("uniforms").size() == 37, "Shader resources describe all preset uniforms");
        if(args.length > 0){
            try(var jar = new ZipFile(Path.of(args[0]).toFile())){
                json = new String(jar.getInputStream(jar.getEntry("assets/createpropulsion/shaders/core/plume.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                vertex = new String(jar.getInputStream(jar.getEntry("assets/createpropulsion/shaders/core/plume.vsh")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                fragment = new String(jar.getInputStream(jar.getEntry("assets/createpropulsion/shaders/core/plume.fsh")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        if(Boolean.getBoolean("colorEffect.gpuChecks")) gpu(vertex, fragment, json, gradient,
                args.length == 0 ? null : Path.of(args[0]));
        System.out.println("Colour effect shader checks passed: " + checks + " assertions");
    }

    // Compile the actual installed shader and compare framebuffer values without showing a window
    private static void gpu(String vertex, String fragment, String json, ColorEffectPreset gradient, Path source) throws Exception{
        check(glfwInit(), "Initialize OpenGL validation");
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(8, 256, "Colour shader validation", 0, 0);
        check(window != 0, "Create a hidden OpenGL context");
        try{
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            com.mojang.blaze3d.systems.RenderSystem.initRenderThread();
            minecraftShader(vertex, fragment, json, gradient);
            int nativeProgram = program(vertex, fragment);
            int dyedProgram = program(ColorEffectShaderPreset.transform(vertex, ".vsh", ID),
                    ColorEffectShaderPreset.transform(fragment, ".fsh", ID));
            int frame = glGenFramebuffers();
            int texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, 8, 256, 0, GL_RGBA, GL_FLOAT, 0L);
            glBindFramebuffer(GL_FRAMEBUFFER, frame);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "Use an unclamped colour framebuffer");
            glViewport(0, 0, 8, 256);
            glDisable(GL_BLEND);
            glDisable(GL_DEPTH_TEST);
            int vao = glGenVertexArrays();
            glBindVertexArray(vao);
            int vbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            List<ColorEffectPreset> presets = new ArrayList<>(List.of(gradient, gradient.withAnimated(true),
                    gradient.withMode(ColorEffectPreset.Mode.CYCLE), gradient.withMode(ColorEffectPreset.Mode.SOLID).withColor(0x9C24E8)));
            List<ColorEffectPreset.Stop> sixteen = new ArrayList<>();
            for(int idx = 0; idx < 16; idx++) sixteen.add(new ColorEffectPreset.Stop(idx / 15.0F, (idx * 715867) & 0xFFFFFF));
            presets.add(new ColorEffectPreset(ColorEffectPreset.Mode.GRADIENT, 0, sixteen, false));
            for(float[] style : new float[][]{{1, .5F, .1F}, {.1F, .6F, 1}, {.3F, .1F, 1}}){
                draw(nativeProgram, style, null, 0);
                float[] nativeColour = pixel(128);
                float brightness = Math.max(nativeColour[0], Math.max(nativeColour[1], nativeColour[2]));
                check(brightness > .01F && nativeColour[3] > .01F, "The native plume produces visible pixels");
                for(ColorEffectPreset preset : presets){
                    for(double time : new double[]{0, 73, 241, 10000021}){
                        draw(dyedProgram, style, preset, time);
                        for(int y : new int[]{5, 35, 89, 137, 199, 249}){
                            float progress = (y + .5F) / 256;
                            int expected = preset.sample(time, progress, 0);
                            float[] actual = pixel(y);
                            for(int channel = 0; channel < 3; channel++){
                                float target = (expected >> (16 - 8 * channel) & 255) / 255.0F * brightness;
                                check(Math.abs(actual[channel] - target) < .006F, "GPU gradients and animation match the saved preset");
                            }
                            check(Math.abs(actual[3] - nativeColour[3]) < .0001F, "Presets preserve the native plume alpha");
                        }
                    }
                }
                draw(dyedProgram, style, ColorEffectPreset.DEFAULT, 0);
                float[] restored = pixel(128);
                for(int channel = 0; channel < 4; channel++) check(Math.abs(restored[channel] - nativeColour[channel]) < .0001F,
                        "An undyed plume restores its native colour after adjacent presets");
            }
            if(source != null) nativeBlend(source, dyedProgram);
            check(glGetError() == GL_NO_ERROR, "Rendering produces no OpenGL errors");
            glDeleteBuffers(vbo);
            glDeleteVertexArrays(vao);
            glDeleteTextures(texture);
            glDeleteFramebuffers(frame);
            glDeleteProgram(nativeProgram);
            glDeleteProgram(dyedProgram);
        }finally{
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    // Compare overlapping dyed draws with the native render state from the exact supplied mod
    private static void nativeBlend(Path source, int program) throws Exception{
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        try(var loader = new java.net.URLClassLoader(new java.net.URL[]{source.toUri().toURL()}, ColorEffectShaderChecks.class.getClassLoader())){
            var nativeType = (net.minecraft.client.renderer.RenderType)Class.forName(
                    "dev.propulsionteam.propulsionsimulated.client.render.plume.PlumeRenderType", true, loader)
                    .getMethod("plume").invoke(null);
            var format = com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectShader.withTint(
                    com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
            var derived = com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectRenderTypes.shader(
                    "test_native_plume_blend", format, () -> null, nativeType);
            check(derived.mode() == nativeType.mode() && derived.bufferSize() == nativeType.bufferSize(), "Keep native draw settings");
            check(derived.sortOnUpload() == nativeType.sortOnUpload() && derived.affectsCrumbling() == nativeType.affectsCrumbling(),
                    "Keep native sorting and crumbling settings");
            var preset = ColorEffectPreset.DEFAULT.withMode(ColorEffectPreset.Mode.SOLID).withColor(0xA854C8).withAdditive(true);
            nativeType.setupRenderState();
            int[] nativeState = blendState();
            check(nativeState[0] == 1 && nativeState[1] == GL_SRC_ALPHA && nativeState[2] == GL_ONE,
                    "The installed native plume uses additive RGB blending");
            draw(program, new float[]{1, .5F, .1F}, preset, 0);
            float[] single = pixel(128);
            glDrawArrays(GL_TRIANGLES, 0, 6);
            float[] overlap = pixel(128);
            for(int channel = 0; channel < 3; channel++) check(Math.abs(overlap[channel] - single[channel] * 2) < .0001F,
                    "Native overlapping plumes add light rather than average their colours");
            nativeType.clearRenderState();
            derived.setupRenderState();
            check(java.util.Arrays.equals(blendState(), nativeState), "Derived plumes use every native blend factor and equation");
            draw(program, new float[]{1, .5F, .1F}, preset, 0);
            glDrawArrays(GL_TRIANGLES, 0, 6);
            float[] actual = pixel(128);
            for(int channel = 0; channel < 4; channel++) check(Math.abs(actual[channel] - overlap[channel]) < .0001F,
                    "Dyed overlap pixels match native plume blending");
            derived.clearRenderState();
            check(!glIsEnabled(GL_BLEND), "Derived cleanup restores the native blend state");
        }
    }

    private static int[] blendState(){
        return new int[]{glIsEnabled(GL_BLEND) ? 1 : 0, glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB),
                glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA), glGetInteger(GL_BLEND_EQUATION_RGB),
                glGetInteger(GL_BLEND_EQUATION_ALPHA)};
    }

    // Validate Minecraft's real shader loader and uniform uploads, including the generated resources
    private static void minecraftShader(String vertex, String fragment, String json, ColorEffectPreset gradient) throws Exception{
        net.minecraft.server.packs.resources.ResourceProvider resources = location -> {
            String text = location.getPath().endsWith(".json") ? json
                    : location.getPath().endsWith(".vsh") ? vertex : fragment;
            return java.util.Optional.of(new net.minecraft.server.packs.resources.Resource(new ShaderPack(),
                    () -> new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        };
        var format = com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectShader.withTint(
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        try(var shader = com.rieno.gadgetsandgizmos.lib.client.render.ColorEffectShader.createPreset(resources,
                ResourceLocation.parse("createpropulsion:plume"), ID, format)){
            ColorEffectShaderPreset.apply(shader, gradient, 73);
            shader.apply();
            check(glGetError() == GL_NO_ERROR, "Minecraft uploads all derived shader uniforms without OpenGL errors");
            float[] value = new float[1];
            glGetUniformfv(shader.getId(), glGetUniformLocation(shader.getId(), "ColorEffectCount"), value);
            check(value[0] == gradient.stops().size(), "The real shader receives the full stop count");
            ColorEffectShaderPreset.apply(shader, ColorEffectPreset.DEFAULT, 0);
            shader.apply();
            glGetUniformfv(shader.getId(), glGetUniformLocation(shader.getId(), "ColorEffectMode"), value);
            check(value[0] == -1, "Minecraft resets the previous draw's preset");
            shader.clear();
        }
    }

    // Upload a native style and one independent preset before rendering its quad
    private static void draw(int program, float[] style, ColorEffectPreset preset, double time){
        glUseProgram(program);
        glUniformMatrix4fv(glGetUniformLocation(program, "ModelViewMat"), false, new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
        glUniformMatrix4fv(glGetUniformLocation(program, "ProjMat"), false, new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
        glUniform1f(glGetUniformLocation(program, "Time"), .75F);
        glUniform1f(glGetUniformLocation(program, "Power"), 1);
        glUniform1f(glGetUniformLocation(program, "Voxel"), 0);
        glUniform3f(glGetUniformLocation(program, "DyeColor"), -1, -1, -1);
        if(preset != null) ColorEffectShaderPreset.upload(preset, time, (name, values) -> {
            int location = glGetUniformLocation(program, name);
            if(values.length == 3) glUniform3f(location, values[0], values[1], values[2]);
            else glUniform1f(location, values[0]);
        });
        float[] vertices = new float[6 * 12];
        float[][] positions = {{-1,-1},{1,-1},{1,1},{-1,-1},{1,1},{-1,1}};
        for(int idx = 0; idx < 6; idx++){
            int offset = idx * 12;
            float[] pos = positions[idx];
            float[] data = {pos[0],pos[1],0,.125F,.2F,style[0],style[1],style[2],1,(pos[1]+1)/2,0,0};
            System.arraycopy(data, 0, vertices, offset, 12);
        }
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        String[] attributes = {"Position", "UV0", "Color", "Normal"};
        int[] lengths = {3,2,4,3};
        int offset = 0;
        for(int idx = 0; idx < attributes.length; idx++){
            int location = glGetAttribLocation(program, attributes[idx]);
            if(location >= 0){
                glEnableVertexAttribArray(location);
                glVertexAttribPointer(location, lengths[idx], GL_FLOAT, false, 48, offset * 4L);
            }
            offset += lengths[idx];
        }
        glClearColor(0,0,0,0);
        glClear(GL_COLOR_BUFFER_BIT);
        glDrawArrays(GL_TRIANGLES, 0, 6);
    }

    // Read one interpolated progress sample from the floating point target
    private static float[] pixel(int y){
        float[] pixel = new float[4];
        glReadPixels(4, y, 1, 1, GL_RGBA, GL_FLOAT, pixel);
        return pixel;
    }

    // Link source programs and report the actual driver diagnostics
    private static int program(String vertex, String fragment){
        int program = glCreateProgram();
        for(int type : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}){
            int shader = glCreateShader(type);
            glShaderSource(shader, type == GL_VERTEX_SHADER ? vertex : fragment);
            glCompileShader(shader);
            check(glGetShaderi(shader, GL_COMPILE_STATUS) != 0, "Compile shader: " + glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        check(glGetProgrami(program, GL_LINK_STATUS) != 0, "Link shader: " + glGetProgramInfoLog(program));
        return program;
    }

    private static void check(boolean condition, String message){
        checks++;
        if(!condition) throw new AssertionError(message);
    }

    // Supply the pack identity required by Minecraft's shader cache
    private static final class ShaderPack implements net.minecraft.server.packs.PackResources{
        public net.minecraft.server.packs.resources.IoSupplier<java.io.InputStream> getRootResource(String... path){ return null; }
        public net.minecraft.server.packs.resources.IoSupplier<java.io.InputStream> getResource(net.minecraft.server.packs.PackType type, ResourceLocation id){ return null; }
        public void listResources(net.minecraft.server.packs.PackType type, String namespace, String path, ResourceOutput output){}
        public java.util.Set<String> getNamespaces(net.minecraft.server.packs.PackType type){ return java.util.Set.of("test", "createpropulsion"); }
        public <T> T getMetadataSection(net.minecraft.server.packs.metadata.MetadataSectionSerializer<T> section){ return null; }
        public net.minecraft.server.packs.PackLocationInfo location(){
            return new net.minecraft.server.packs.PackLocationInfo("shader_checks", net.minecraft.network.chat.Component.literal("Shader checks"),
                    net.minecraft.server.packs.repository.PackSource.BUILT_IN, java.util.Optional.empty());
        }
        public void close(){}
    }

    // Observe the attributes passed to the native vertex buffer
    private static final class Capture implements VertexConsumer{
        float progress, v;
        int red, blue, alpha;
        public VertexConsumer addVertex(float x, float y, float z){ return this; }
        public VertexConsumer setColor(int red, int green, int blue, int alpha){ this.red=red; this.blue=blue; this.alpha=alpha; return this; }
        public VertexConsumer setUv(float u, float v){ this.v=v; return this; }
        public VertexConsumer setUv1(int u, int v){ return this; }
        public VertexConsumer setUv2(int u, int v){ return this; }
        public VertexConsumer setNormal(float x, float y, float z){ progress=x; return this; }
    }
}
