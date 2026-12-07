#version 150

uniform vec4 ColorModulator;

in vec4 vertexColor;
in vec2 localPosition;
flat in vec2 halfSize;
flat in float radius;
flat in int shapeMode;
flat in float softness;

out vec4 fragColor;

void main(){
    float r = shapeMode == 1 && localPosition.y > 0.0 ? 0.0 : radius;
    vec2 q = abs(localPosition) - halfSize + r;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    if(shapeMode == 2) distance = (abs(localPosition.x) + abs(localPosition.y) - halfSize.x) * 0.70710678;
    float edge = max(max(fwidth(distance), softness * 2.0), 0.00001);
    float coverage = 1.0 - smoothstep(-0.5 * edge, 0.5 * edge, distance);
    vec4 color = vertexColor * ColorModulator;
    color.a *= coverage;
    if(color.a <= 0.0) discard;
    fragColor = color;
}
