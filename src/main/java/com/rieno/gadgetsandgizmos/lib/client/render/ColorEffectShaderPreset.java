package com.rieno.gadgetsandgizmos.lib.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rieno.gadgetsandgizmos.lib.color.ColorEffectPreset;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;

// Sample complete colour presets per fragment while retaining the source shader's shape and alpha
public final class ColorEffectShaderPreset{
    private static final String PREFIX = "ColorEffect";

    // Prevent construction
    private ColorEffectShaderPreset(){}

    // Allow shader backends to consume the same scalar and RGB uniform values
    @FunctionalInterface
    public interface UniformWriter{
        void set(String name, float... values);
    }

    // Publish one draw's preset before its buffer is flushed
    public static void apply(ShaderInstance shader, ColorEffectPreset preset, double time){
        if(shader == null) return;
        upload(preset, time, (name, values) -> {
            var uniform = shader.getUniform(name);
            if(uniform != null) uniform.set(values);
        });
    }

    // Keep animation timing identical to the CPU sampler and overwrite every retained stop
    public static void upload(ColorEffectPreset preset, double time, UniformWriter uniforms){
        uniforms.set(PREFIX + "Mode", !preset.active() ? -1 : switch(preset.mode()){
            case GRADIENT -> 1;
            case CYCLE -> 2;
            default -> 0;
        });
        double phase = Double.isFinite(time) ? time / 240.0D : 0;
        uniforms.set(PREFIX + "Phase", (float)(phase - Math.floor(phase)));
        uniforms.set(PREFIX + "Animated", preset.animated() ? 1 : 0);
        uniforms.set(PREFIX + "Count", preset.stops().size());
        writeColor(uniforms, PREFIX + "Solid", preset.color());
        for(int idx = 0; idx < ColorEffectPreset.MAX_STOPS; idx++){
            var stop = preset.stops().get(Math.min(idx, preset.stops().size() - 1));
            uniforms.set(PREFIX + "Position" + idx, stop.position());
            writeColor(uniforms, PREFIX + "Color" + idx, stop.color());
        }
    }

    // Rewrite a separate shader program without changing the owning mod's resources
    public static String transform(String source, String suffix, ResourceLocation id){
        if(suffix.equals(".json")){
            JsonObject json = JsonParser.parseString(source).getAsJsonObject();
            json.addProperty("vertex", id.toString());
            json.addProperty("fragment", id.toString());
            json.remove("blend");
            if(json.has("attributes")) json.getAsJsonArray("attributes").add("Normal");
            JsonArray uniforms = json.has("uniforms") ? json.getAsJsonArray("uniforms") : new JsonArray();
            json.add("uniforms", uniforms);
            upload(ColorEffectPreset.DEFAULT, 0, (name, values) -> uniforms.add(uniform(name, values)));
            return json.toString();
        }
        String renamed = source.replaceFirst("void\\s+main\\s*\\(\\s*\\)", "void colorEffectOriginalMain()");
        int line = renamed.indexOf('\n') + 1;
        if(suffix.equals(".vsh")){
            return renamed.substring(0, line) + "in vec3 Normal;\nout float colorEffectProgress;\n"
                    + renamed.substring(line)
                    + "\nvoid main(){ colorEffectOriginalMain(); colorEffectProgress = Normal.x; }\n";
        }
        StringBuilder declarations = new StringBuilder("in float colorEffectProgress;\n");
        upload(ColorEffectPreset.DEFAULT, 0, (name, values) -> declarations.append("uniform ")
                .append(values.length == 3 ? "vec3 " : "float ").append(name).append(";\n"));
        StringBuilder sample = new StringBuilder("\nvec3 colorEffectSample(float value){\n")
                .append("    vec3 previous = ColorEffectColor0;\n    float position = ColorEffectPosition0;\n");
        for(int idx = 1; idx < ColorEffectPreset.MAX_STOPS; idx++){
            sample.append("    if(ColorEffectCount > ").append(idx).append(".0){\n")
                    .append("        if(value <= ColorEffectPosition").append(idx).append(") return mix(previous, ColorEffectColor")
                    .append(idx).append(", clamp((value - position) / max(ColorEffectPosition").append(idx)
                    .append(" - position, 0.000001), 0.0, 1.0));\n")
                    .append("        previous = ColorEffectColor").append(idx).append("; position = ColorEffectPosition")
                    .append(idx).append(";\n    }\n");
        }
        sample.append("    return previous;\n}\n")
                .append("void main(){\n    colorEffectOriginalMain();\n    if(ColorEffectMode < 0.0) return;\n")
                .append("    float progress = clamp(colorEffectProgress, 0.0, 1.0);\n")
                .append("    if(ColorEffectMode > 1.5) progress = ColorEffectPhase;\n")
                .append("    else if(ColorEffectAnimated > 0.5) progress = fract(ColorEffectPhase + progress * 0.9);\n")
                .append("    vec3 tint = ColorEffectMode < 0.5 ? ColorEffectSolid : colorEffectSample(progress);\n")
                .append("    fragColor.rgb = max(fragColor.r, max(fragColor.g, fragColor.b)) * tint;\n}\n");
        return renamed.substring(0, line) + declarations + renamed.substring(line) + sample;
    }

    // Encode one RGB value without changing its colour space
    private static void writeColor(UniformWriter uniforms, String name, int rgb){
        uniforms.set(name, (rgb >> 16 & 255) / 255.0F, (rgb >> 8 & 255) / 255.0F, (rgb & 255) / 255.0F);
    }

    // Describe the float values expected by Minecraft's shader loader
    private static JsonObject uniform(String name, float[] values){
        JsonObject json = new JsonObject();
        json.addProperty("name", name);
        json.addProperty("type", "float");
        json.addProperty("count", values.length);
        JsonArray data = new JsonArray();
        for(float value : values) data.add(value);
        json.add("values", data);
        return json;
    }
}
