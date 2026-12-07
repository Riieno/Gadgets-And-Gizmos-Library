#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec3 localPosition;
out vec3 viewPosition;
flat out vec3 localCamera;
flat out vec2 plumeSize;
flat out vec4 plumeColor;
flat out float colorRow;
flat out float phase;
flat out int metaballs;
flat out int sourceCount;
flat out int plumeProfile;
flat out int plumeBlend;
flat out vec2 plumeAspect;
flat out vec2 progressRange;

// Recover the emitter frame from per-volume attributes so every nozzle can share one draw.
void main(){
    vec2 oct = vec2(UV2) / 32767.0;
    vec3 axis = vec3(oct, 1.0 - abs(oct.x) - abs(oct.y));
    float fold = max(-axis.z, 0.0);
    axis.xy -= mix(vec2(-fold), vec2(fold), greaterThanEqual(axis.xy, vec2(0.0)));
    axis = normalize(axis);
    vec3 side = normalize(cross(abs(axis.y) < 0.9 ? vec3(0, 1, 0) : vec3(1, 0, 0), axis));
    vec3 up = cross(axis, side);
    int corner = UV1.x & 7;
    plumeAspect = max(Color.rg, vec2(1.0 / 255.0));
    localPosition = vec3(((corner & 1) == 0 ? -UV0.y : UV0.y) * plumeAspect.x,
                         ((corner & 2) == 0 ? -UV0.y : UV0.y) * plumeAspect.y,
                         (corner & 4) == 0 ? 0.0 : UV0.x);
    vec3 origin = Position - side * localPosition.x - up * localPosition.y - axis * localPosition.z;
    vec3 cameraToOrigin = -(ModelViewMat * vec4(origin, 1.0)).xyz;
    mat3 frame = mat3(ModelViewMat) * mat3(side, up, axis);
    localCamera = inverse(frame) * cameraToOrigin;
    viewPosition = (ModelViewMat * vec4(Position, 1.0)).xyz;
    plumeSize = UV0;
    plumeColor = Color;
    sourceCount = int(round(Color.b * 255.0));
    colorRow = (float(UV1.x >> 4) + 0.5) / 2048.0;
    phase = float(UV1.y & 32767) / 32768.0 * 6.28318530718;
    plumeBlend = UV1.y < 0 ? 1 : 0;
    metaballs = UV1.x & 8;
    plumeProfile = Normal.x > 0.5 ? 1 : 0;
    progressRange = clamp(Normal.yz, 0.0, 1.0);
    gl_Position = ProjMat * vec4(viewPosition, 1.0);
}
