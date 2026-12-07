#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 ProjMat;
uniform vec2 SceneSize;
uniform vec2 ScreenOrigin;
uniform int HasSceneDepth;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;

in vec3 localPosition;
in vec3 viewPosition;
flat in vec3 localCamera;
flat in vec2 plumeSize;
flat in vec4 plumeColor;
flat in float colorRow;
flat in float phase;
flat in int metaballs;
flat in int sourceCount;
flat in int plumeProfile;
flat in int plumeBlend;
flat in vec2 plumeAspect;
flat in vec2 progressRange;

out vec4 fragColor;

vec3 plumeTint(float progress){
    return texture(Sampler1, vec2((clamp(progress, 0.0, 1.0) * 31.0 + 0.5) / 32.0, colorRow)).rgb;
}

float viewDepth(float depth){
    return abs(ProjMat[3][2] / (depth * 2.0 - 1.0 + ProjMat[2][2]));
}

float taper(float progress){
    if(plumeProfile == 1) return 1.0;
    return mix(1.0, 0.07, pow(clamp(progress, 0.0, 1.0), 0.72));
}

float plumeProgress(float axial){
    return clamp(mix(progressRange.x, progressRange.y, axial / plumeSize.x), 0.0, 1.0);
}

// Only the two adjacent sources contribute materially to this sample's fused cloud.
float cloudSource(vec3 pos, float idx){
    float progress = idx / 5.0;
    float width = plumeSize.y * taper(progress);
    vec2 drift = vec2(sin(phase * 32.0 + idx * 2.4), cos(phase * 24.0 + idx * 1.7));
    vec2 radial = (pos.xy - drift * width * 0.045) / width;
    float axial = plumeProgress(pos.z) * 5.0 - idx;
    return exp(-dot(radial, radial) * 3.0 - axial * axial * 1.7);
}

// Advect eddies through two broad density fields, including when the nozzle is stationary.
vec3 afterburnerEmission(vec3 pos, float progress){
    vec3 flowPosition = vec3(pos.xy / plumeSize.y, progress * 12.0);
    vec3 eddies = sin(vec3(flowPosition.z * 2.4 + flowPosition.y * 2.7,
                          flowPosition.z * 3.3 - flowPosition.x * 2.4,
                          flowPosition.z * 5.1 + flowPosition.x * 3.6 - flowPosition.y * 3.1)
                     - phase * vec3(48.0, 64.0, 96.0));
    float curl = sin(flowPosition.x * 4.7 + flowPosition.y * 3.9 - flowPosition.z * 1.8 - phase * 32.0);
    float activity = smoothstep(0.005, 0.30, progress) * (metaballs != 0 ? 1.0 : 0.35);
    vec2 drift = vec2(eddies.x + eddies.z * 0.45, eddies.y - curl * 0.45) * activity * 0.11;
    float radial = length(flowPosition.xy - drift);
    float outer = 1.0 - smoothstep(0.60, 1.0, radial);
    // Fade within the existing proxy so displaced cloud edges never reveal its box faces.
    outer *= 1.0 - smoothstep(0.86, 1.0, length(flowPosition.xy));
    float inner = 1.0 - smoothstep(0.38, 0.65, length(flowPosition.xy - drift * 0.65));
    float cloud = 1.0 + activity * (eddies.x * eddies.y * 0.28 + eddies.z * curl * 0.24);
    float flow = 1.0 + activity * eddies.z * curl * 0.32;
    float fade = 1.0 - smoothstep(0.0, 1.0, progress);
    fade *= smoothstep(0.0, 0.006, progress);
    vec3 tint = plumeTint(progress);
    float innerFade = 1.0 - smoothstep(0.04, 0.42, progress);
    return tint * (outer * 1.2 + inner * innerFade * 4.5) * cloud * flow * fade;
}

vec3 ionCore(vec3 camera, vec3 ray, float nearHit, float farHit, vec2 size, vec2 range, vec2 aspect){
    vec3 light = vec3(0.0);
        // Integrate the narrow core analytically so it remains visible between volume samples.
        vec2 radialDirection = ray.xy / aspect;
        float radialRay = dot(radialDirection, radialDirection);
        float closest = radialRay > 0.000001 ? -dot(camera.xy / aspect, radialDirection) / radialRay : nearHit;
        closest = clamp(closest, nearHit, farHit);
        vec3 core = camera + ray * closest;
        core.xy /= aspect;
        float progress = clamp(mix(range.x,range.y,core.z/size.x),0.0,1.0);
        float coreWidth = size.y * mix(0.055, 0.015, progress);
        // Ray differentials stay consistent across proxy faces and compass directions.
        float pixelAngle = max(length(dFdx(ray)), length(dFdy(ray))) * 0.6;
        float footprint = pixelAngle * closest;
        float widthSquared = coreWidth * coreWidth + footprint * footprint;
        float coreLight = exp(-dot(core.xy, core.xy) / widthSquared) * coreWidth / sqrt(widthSquared);
        float tailFade = pow(1.0 - progress, 1.4);
        vec3 coreColor = mix(plumeTint(progress), vec3(1.0), 0.45);
        light += coreColor * coreLight * tailFade * 1.4;

        // Six shader particles stream down the center; no world-particle objects or spawn bursts are needed.
        for(int idx = 0; idx < 6; idx++){
            float travel = fract(float(idx) / 6.0 + phase / 6.28318530718 * 64.0);
            float span = range.y - range.x;
            float localTravel = (travel - range.x) / (abs(span) > 0.00001 ? span : 0.00001);
            if(localTravel < 0.0 || localTravel > 1.0) continue;
            vec3 point = vec3(0.0, 0.0, localTravel * size.x);
            float distance = dot(point - camera, ray);
            if(distance < nearHit || distance > farHit) continue;
            vec3 offset = camera + ray * distance - point;
            offset.xy /= aspect;
            float width = size.y * mix(0.065, 0.025, travel);
            float particleFootprint = pixelAngle * distance;
            float particle = exp(-dot(offset, offset) / (width * width + particleFootprint * particleFootprint));
            light += mix(plumeTint(travel), vec3(1.0), 0.65) * particle * pow(1.0 - travel, 1.3) * 3.8;
        }
    return light;
}

struct Field{
    vec3 origin;
    mat3 frame;
    vec2 radius;
    float axialExtent;
    vec2 range;
    float weight;
};

Field readField(int index){
    int row = int(colorRow * 2048.0);
    vec4 a = texelFetch(Sampler2,ivec2(index*4,row),0);
    vec4 b = texelFetch(Sampler2,ivec2(index*4+1,row),0);
    vec4 c = texelFetch(Sampler2,ivec2(index*4+2,row),0);
    vec4 d = texelFetch(Sampler2,ivec2(index*4+3,row),0);
    return Field(a.xyz,transpose(mat3(c.xyz,cross(b.xyz,c.xyz),b.xyz)),vec2(a.w,b.w),c.w,d.xy,d.z);
}

float fieldHaze(vec3 pos, Field field){
    if(pos.z < 0.0 || pos.z > field.axialExtent) return 0.0;
    float progress = clamp(mix(field.range.x,field.range.y,pos.z/field.axialExtent),0.0,1.0);
    float width = mix(1.0,0.07,pow(progress,0.72));
    vec2 radial = pos.xy / field.radius / width;
    // Keep the support in the original nozzle so adjacent empty space never becomes denser.
    if(any(greaterThan(abs(pos.xy),field.radius))) return 0.0;
    float density = exp(-dot(radial,radial)*3.0);
    if(metaballs != 0){
        float cell = min(floor(progress*5.0),4.0);
        float sum = 0.0;
        for(int idx=0;idx<2;idx++){
            float source = cell+float(idx);
            float sourceWidth = mix(1.0,0.07,pow(source/5.0,0.72));
            vec2 drift = vec2(sin(phase*32.0+source*2.4),cos(phase*24.0+source*1.7));
            vec2 offset = pos.xy / field.radius / sourceWidth - drift*0.045;
            float axial = progress*5.0-source;
            sum += exp(-dot(offset,offset)*3.0-axial*axial*1.7);
        }
        density = sum;
    }
    float envelope = exp(-progress*1.8)*(1.0-smoothstep(0.65,1.0,progress))*smoothstep(0.0,0.004,progress);
    return density*envelope*field.weight/max(field.radius.x,field.radius.y)*1.15;
}

// Clip each core to its own finite plume; crossing beams keep independent axes and fade ranges.
vec3 fieldEmission(Field field, vec3 ray, float nearHit, float farHit){
    vec3 camera = field.frame*(localCamera-field.origin);
    vec3 direction = field.frame*ray;
    vec3 safe = mix(direction,vec3(0.000001),lessThan(abs(direction),vec3(0.000001)));
    vec3 low = vec3(-field.radius,0.0), high = vec3(field.radius,field.axialExtent);
    vec3 a = (low-camera)/safe, b = (high-camera)/safe;
    vec3 entry = min(a,b), exit = max(a,b);
    float begin = max(nearHit,max(max(entry.x,entry.y),entry.z));
    float end = min(farHit,min(min(exit.x,exit.y),exit.z));
    if(end <= begin) return vec3(0.0);
    float radius = max(field.radius.x,field.radius.y);
    vec3 emission = vec3(0.0);
    float stepSize = (end-begin)/24.0;
    for(int idx=0;idx<24;idx++){
        vec3 pos = camera+direction*(begin+(float(idx)+0.5)*stepSize);
        float progress = clamp(mix(field.range.x,field.range.y,pos.z/field.axialExtent),0.0,1.0);
        emission += plumeTint(progress)*fieldHaze(pos,field)*stepSize;
    }
    return emission+ionCore(camera,direction,begin,end,vec2(field.axialExtent,radius),field.range,field.radius/radius)*field.weight;
}

void main(){
    vec3 boundsMin = vec3(-plumeSize.y * plumeAspect, 0.0);
    vec3 boundsMax = vec3(plumeSize.y * plumeAspect, plumeSize.x);
    bool inside = all(greaterThanEqual(localCamera, boundsMin)) && all(lessThanEqual(localCamera, boundsMax));
    // Choose one proxy surface, including when the camera enters the volume.
    if(gl_FrontFacing == inside) discard;
    vec3 ray = normalize(localPosition - localCamera);
    vec3 safeRay = mix(ray, vec3(0.000001), lessThan(abs(ray), vec3(0.000001)));
    vec3 hitA = (boundsMin - localCamera) / safeRay;
    vec3 hitB = (boundsMax - localCamera) / safeRay;
    vec3 entry = min(hitA, hitB), exit = max(hitA, hitB);
    float nearHit = max(max(max(entry.x, entry.y), entry.z), 0.0);
    float farHit = min(min(exit.x, exit.y), exit.z);
    if(HasSceneDepth != 0){
        float depth = texture(Sampler0, (gl_FragCoord.xy - ScreenOrigin) / SceneSize).r;
        float sceneDistance = viewDepth(depth) / max(abs(normalize(viewPosition).z), 0.00001);
        sceneDistance *= length(localPosition - localCamera) / max(length(viewPosition), 0.00001);
        farHit = min(farHit, sceneDistance);
    }
    if(farHit <= nearHit) discard;

    float stepSize = (farHit - nearHit) / 24.0;
    vec3 emission = vec3(0.0);
    if(sourceCount > 0 && plumeProfile == 0){
        // One field stays live at a time, with rays clipped before sampling; empty bank space stays cheap.
        for(int source=0;source<16;source++){
            if(source >= sourceCount) break;
            emission += fieldEmission(readField(source),ray,nearHit,farHit);
        }
    }else{
        for(int idx = 0; idx < 24; idx++){
            float distance = nearHit + (float(idx) + 0.5) * stepSize;
            vec3 pos = localCamera + ray * distance;
            pos.xy /= plumeAspect;
            float progress = plumeProgress(pos.z);
            if(plumeProfile == 1){
                emission += afterburnerEmission(pos, progress) * stepSize / plumeSize.y;
                continue;
            }
            float cell = min(floor(progress * 5.0), 4.0);
            float width = plumeSize.y * taper(progress);
            float density = metaballs != 0 ? cloudSource(pos, cell) + cloudSource(pos, cell + 1.0)
                    : exp(-dot(pos.xy, pos.xy) / (width * width) * 3.0);
            float envelope = exp(-progress * 1.8) * (1.0 - smoothstep(0.65, 1.0, progress));
            envelope *= smoothstep(0.0, 0.004, progress);
            emission += plumeTint(progress) * density * envelope * stepSize / plumeSize.y * 1.15;
        }

        if(plumeProfile == 0){
            emission += ionCore(localCamera,ray,nearHit,farHit,plumeSize,progressRange,plumeAspect);
        }
    }
    float fog = 1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), nearHit);
    if(plumeBlend == 0){
        emission = min(emission, vec3(4.0));
        if(max(emission.r, max(emission.g, emission.b)) < 0.001) discard;
        float gain = max(1.0, max(emission.r, max(emission.g, emission.b)));
        fragColor = vec4(emission / gain * ColorModulator.rgb,
                min(plumeColor.a * ColorModulator.a * fog * gain, 1.0));
        return;
    }
    // Bound brightness by the strongest channel, preserving the dye's channel ratios.
    vec3 light = emission * ColorModulator.rgb * plumeColor.a * ColorModulator.a * fog;
    float peak = max(light.r, max(light.g, light.b));
    if(peak < 0.001) discard;
    fragColor = vec4(light / peak * (1.0 - exp(-peak)), 1.0);
}
