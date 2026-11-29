#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform float AlphaCutoff;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main(){
    vec4 texel = texture(Sampler0, texCoord0);
    float luminance = dot(texel.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec4 color = vec4(vec3(luminance), texel.a) * vertexColor * ColorModulator;
    if(color.a < AlphaCutoff) discard;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
