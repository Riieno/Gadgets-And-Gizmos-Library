#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec2 localPosition;
flat out vec2 halfSize;
flat out float radius;
flat out int shapeMode;
flat out float softness;

void main(){
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    localPosition = UV0;
    halfSize = vec2(UV1) * 0.125;
    radius = float(UV2.x) * 0.125;
    shapeMode = UV2.y & 3;
    softness = float(UV2.y >> 2) * 0.125;
}
