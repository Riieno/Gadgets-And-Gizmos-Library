package com.rieno.gadgetsandgizmos.lib.client.render;

import org.joml.Matrix4f;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.lwjgl.opengl.GL33.*;

// Compile and render the real plume shaders in an invisible OpenGL context.
public final class PlumeShaderChecks{
    private static final int SIZE=128;
    private static int program, fieldTexture, vao, vbo;
    private static final Matrix4f VIEW = new Matrix4f().rotateX(-(float)Math.PI/2).translate(0,4,-3);
    private static final Matrix4f PROJECTION = new Matrix4f().perspective((float)Math.toRadians(75),1,.1F,100);
    private static int checks;

    public static void main(String[] args) throws Exception{
        if(!GLFW.glfwInit()) throw new AssertionError("An OpenGL context is required for this optional check");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE,GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window = GLFW.glfwCreateWindow(SIZE,SIZE,"Plume shader checks",0,0);
        if(window == 0) throw new AssertionError("Could not create the invisible shader-check context");
        try{
            GLFW.glfwMakeContextCurrent(window); GL.createCapabilities();
            program=glCreateProgram();
            Path shaders=Path.of("src/main/resources/assets/gadgetsngizmos/shaders/core");
            glAttachShader(program,compile(GL_VERTEX_SHADER,Files.readString(shaders.resolve("metaball_plume.vsh"))));
            glAttachShader(program,compile(GL_FRAGMENT_SHADER,Files.readString(shaders.resolve("metaball_plume.fsh"))));
            String[] attributes={"Position","Color","UV0","UV1","UV2","Normal"};
            for(int idx=0;idx<attributes.length;idx++) glBindAttribLocation(program,idx,attributes[idx]);
            glLinkProgram(program);
            check(glGetProgrami(program,GL_LINK_STATUS) != 0,glGetProgramInfoLog(program));
            glUseProgram(program);
            matrix("ModelViewMat",VIEW); matrix("ProjMat",PROJECTION);
            glUniform4f(glGetUniformLocation(program,"ColorModulator"),1,1,1,1);
            glUniform1f(glGetUniformLocation(program,"FogStart"),100);
            glUniform1f(glGetUniformLocation(program,"FogEnd"),200);
            glUniform1i(glGetUniformLocation(program,"HasSceneDepth"),0);
            glUniform1i(glGetUniformLocation(program,"Sampler0"),0);
            glUniform1i(glGetUniformLocation(program,"Sampler1"),1);
            glUniform1i(glGetUniformLocation(program,"Sampler2"),2);
            int output=glGenTextures(); glBindTexture(GL_TEXTURE_2D,output);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,SIZE,SIZE,0,GL_RGBA,GL_FLOAT,(FloatBuffer)null);
            int fbo=glGenFramebuffers(); glBindFramebuffer(GL_FRAMEBUFFER,fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,output,0);
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Floating point shader target is complete");
            glViewport(0,0,SIZE,SIZE);
            glActiveTexture(GL_TEXTURE1);
            int palette=glGenTextures(); glBindTexture(GL_TEXTURE_2D,palette);
            var colors=BufferUtils.createByteBuffer(32*2048*4);
            for(int idx=0;idx<32*2048;idx++) colors.put((byte)25).put((byte)80).put((byte)255).put((byte)255);
            colors.flip();
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,32,2048,0,GL_RGBA,GL_UNSIGNED_BYTE,colors);
            nearest();
            glActiveTexture(GL_TEXTURE2);
            fieldTexture=glGenTextures(); glBindTexture(GL_TEXTURE_2D,fieldTexture);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,64,2048,0,GL_RGBA,GL_FLOAT,(FloatBuffer)null); nearest();
            vao=glGenVertexArrays(); glBindVertexArray(vao);
            vbo=glGenBuffers(); glBindBuffer(GL_ARRAY_BUFFER,vbo);
            glVertexAttribPointer(0,3,GL_FLOAT,false,36,0); glEnableVertexAttribArray(0);
            glVertexAttribPointer(1,4,GL_UNSIGNED_BYTE,true,36,12); glEnableVertexAttribArray(1);
            glVertexAttribPointer(2,2,GL_FLOAT,false,36,16); glEnableVertexAttribArray(2);
            glVertexAttribIPointer(3,2,GL_SHORT,36,24); glEnableVertexAttribArray(3);
            glVertexAttribIPointer(4,2,GL_SHORT,36,28); glEnableVertexAttribArray(4);
            glVertexAttribPointer(5,3,GL_BYTE,true,36,32); glEnableVertexAttribArray(5);
            glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE); glDisable(GL_BLEND);

            float[] originalPlume=render(0,false), alone=render(1,false), coincident=render(2,false);
            float legacy=sample(originalPlume,.2F,2), retained=sample(alone,.2F,2);
            check(legacy > .00001F && Math.abs(retained/legacy-1) < .03,"Preserving a field retains the original single-plume density: " + retained/legacy);
            float single=sample(alone,.2F,2), doubled=sample(coincident,.2F,2);
            check(single > .00001F && doubled/single > 1.95F && doubled/single < 2.05F,"Coincident GPU fields double local haze emission: " + doubled/single);
            float[] crossing=render(2,true);
            float before=sample(alone,.2F,1.2F), outside=sample(crossing,.2F,1.2F);
            check(before > .00001F && Math.abs(outside/before-1) < .02,"A crossing leaves non-overlapping haze unchanged: " + outside/before);
            float centre=sample(crossing,.2F,3), original=sample(alone,.2F,3);
            check(centre > original*1.2F,"Crossing beams increase emission at their intersection");
            parallelBank();
            afterburnerTurbulence();
            depthOcclusion();
            check(glGetError()==GL_NO_ERROR,"Shader rendering produces no OpenGL errors");
            System.out.println("Plume shader checks passed: " + checks + " on " + glGetString(GL_RENDERER));
        }finally{ GLFW.glfwDestroyWindow(window); GLFW.glfwTerminate(); }
    }

    // A camera target samples its own depth pixels even when vanilla supplies larger window dimensions.
    private static void depthOcclusion(){
        int depth=glGenTextures();
        try{
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D,depth);
            var pixels=BufferUtils.createFloatBuffer(SIZE*SIZE);
            float near=projectedDepth(2), far=projectedDepth(100);
            for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++) pixels.put(x<SIZE/2 ? near : far);
            pixels.flip();
            glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT32F,SIZE,SIZE,0,GL_DEPTH_COMPONENT,GL_FLOAT,pixels); nearest();
            glUniform1i(glGetUniformLocation(program,"HasSceneDepth"),1);
            glUniform2f(glGetUniformLocation(program,"SceneSize"),SIZE,SIZE);
            glUniform2f(glGetUniformLocation(program,"ScreenOrigin"),0,0);
            // ShaderInstance sets ScreenSize to the window after render-type setup.
            glUniform2f(glGetUniformLocation(program,"ScreenSize"),SIZE*4,SIZE*4);
            float[] plume=render(1,false);
            check(sample(plume,-.2F,3)==0,"Opaque blocks clip the covered side of a camera plume");
            check(sample(plume,.2F,3)>.00001F,"An uncovered camera plume remains visible with a larger primary window");
        }finally{
            glUniform1i(glGetUniformLocation(program,"HasSceneDepth"),0);
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D,0); glDeleteTextures(depth);
        }
    }

    private static float projectedDepth(float distance){
        return .5F*(-PROJECTION.m22()+PROJECTION.m32()/distance)+.5F;
    }

    private static float[] render(int count, boolean crossing){
        var data=BufferUtils.createFloatBuffer(64*4);
        Vec3 world = new Vec3(19000000,100,-19000000);
        var first = new PlumeVolumeMerger.Field(world,world.add(0,0,6),.65F,.65F,0,1,1);
        var second = crossing ? new PlumeVolumeMerger.Field(world.add(-3,0,3),world.add(3,0,3),.65F,.65F,0,1,1) : first;
        PlumeFieldPacking.write(data,0,List.of(first,second),new Matrix4f(),new Vector3f(),
                new Vector3f(0,0,1),new Vector3f(1,0,0),new Vector3f(0,1,0),1,1,world,Vec3.ZERO);
        data.position(0).limit(64*4);
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D,fieldTexture);
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,64,1,GL_RGBA,GL_FLOAT,data);
        ByteBuffer vertices=BufferUtils.createByteBuffer(36*36);
        int[][] faces={{0,2,3,1},{4,5,7,6},{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3}};
        float radius=count==0 ? .65F : 3.65F;
        for(var face : faces) for(int triangle : new int[]{0,1,2,0,2,3}){
            int corner=face[triangle];
            float radiusY=radius*Math.round(.65F/radius*255)/255;
            vertices.putFloat((corner&1)==0 ? -radius : radius).putFloat((corner&2)==0 ? -radiusY : radiusY).putFloat((corner&4)==0 ? 0 : 6);
            vertices.put((byte)255).put((byte)Math.round(.65F/radius*255)).put((byte)count).put((byte)5);
            vertices.putFloat(6).putFloat(radius).putShort((short)(corner|8)).putShort((short)0);
            vertices.putShort((short)0).putShort((short)0).put((byte)0).put((byte)0).put((byte)127).put((byte)0);
        }
        vertices.flip(); glBufferData(GL_ARRAY_BUFFER,vertices,GL_STREAM_DRAW);
        glClearColor(0,0,0,0); glClear(GL_COLOR_BUFFER_BIT); glDrawArrays(GL_TRIANGLES,0,36);
        var pixels=BufferUtils.createFloatBuffer(SIZE*SIZE*4);
        glReadPixels(0,0,SIZE,SIZE,GL_RGBA,GL_FLOAT,pixels);
        float[] result=new float[SIZE*SIZE*4]; pixels.get(result); return result;
    }

    private static void parallelBank() throws Exception{
        var materials = new PlumeVolumeMerger.Materials<Integer>(){
            @Override public boolean spatialFields(Integer material){ return true; }
            @Override public boolean compatible(Integer a, Integer b){ return a.equals(b); }
            @Override public Integer mix(Integer a, Integer b, float wa, float wb){ return a; }
        };
        Vec3 world = new Vec3(19000000,100,-19000000);
        var left = new PlumeVolumeMerger.Volume<>(world.add(-.5,0,0),world.add(-.5,0,6),.54F,.54F,0,1,.35F,.54F*.54F,1,0);
        var right = new PlumeVolumeMerger.Volume<>(world.add(.5,0,0),world.add(.5,0,6),.54F,.54F,0,1,.35F,.54F*.54F,1,0);
        var joined = PlumeVolumeMerger.merge(List.of(left,right),materials).getFirst();
        var before = new PlumeVolumeMerger.Volume<>(joined.from(),joined.to(),joined.radiusX(),joined.radiusY(),0,1,.35F,joined.weight(),2,0,
                List.of(left.fields().getFirst(),right.fields().getFirst()));
        float[] separate = renderVolume(before,world), fused = renderVolume(joined,world);
        float seamBefore = sample(separate,.02F,2.5F), seamAfter = sample(fused,.02F,2.5F);
        check(seamAfter > .0001F && seamAfter > seamBefore*4,
                "Adjacent actual-radius ion nozzles render one bright central beam instead of a dark gap: " + seamBefore + " -> " + seamAfter);
        var duplicate = PlumeVolumeMerger.merge(List.of(left,left),materials).getFirst();
        float one = sample(renderVolume(left,world),-.35F,2), two = sample(renderVolume(duplicate,world),-.35F,2);
        check(one > 0 && two/one > 1.95F && two/one < 2.05F,"A single fused field retains both sources' local density: " + two/one);
        String output = System.getProperty("gadgetsngizmos.plumeCheckImages");
        if(output != null){
            saveImage(Path.of(output,"parallel-before.png"),separate);
            saveImage(Path.of(output,"parallel-fused.png"),fused);
        }
    }

    private static void afterburnerTurbulence() throws Exception{
        var volume = new PlumeVolumeMerger.Volume<>(Vec3.ZERO,new Vec3(0,0,6),.65F,.65F,0,1,.9F,.65F*.65F,1,0);
        float[] first = renderVolume(volume,Vec3.ZERO,1,0x8000);
        float[] later = renderVolume(volume,Vec3.ZERO,1,0x8000 | 8*64);
        float difference=0, light=0;
        boolean finite=true;
        for(int pixel=0;pixel<SIZE*SIZE;pixel++){
            int offset=pixel*4;
            difference+=Math.abs(first[offset+2]-later[offset+2]);
            light+=first[offset+2];
            finite &= Float.isFinite(first[offset+2]) && Float.isFinite(later[offset+2]);
        }
        check(finite,"Fuel haze stays finite");
        check(light > 0 && difference/light > .04F,"A stationary afterburner has visible animated density variation: " + difference/light);
        check(sample(first,.46F,4.2F) > .001F,"The turbulent outer haze retains its width downstream");
        float peak=0,red=0;
        for(int pixel=0;pixel<SIZE*SIZE;pixel++) if(first[pixel*4+2]>peak){ peak=first[pixel*4+2]; red=first[pixel*4]; }
        check(peak > .1F && red/peak < .15F,"Dense fuel haze retains the dye rather than adding white");
        float split=64F/127;
        var tail=new PlumeVolumeMerger.Volume<>(new Vec3(0,0,6*split),new Vec3(0,0,6),.65F,.65F,split,1,.9F,.65F*.65F,1,0);
        float[] fragmented=renderVolume(tail,Vec3.ZERO,1,0x8000);
        float wholeSample=sample(first,.25F,4.5F), tailSample=sample(fragmented,.25F,4.5F);
        check(wholeSample > 0 && Math.abs(tailSample/wholeSample-1) < .03F,"Turbulence retains its phase across trail slices: " + tailSample/wholeSample);
        String output=System.getProperty("gadgetsngizmos.plumeCheckImages");
        if(output != null){
            saveImage(Path.of(output,"afterburner-0.png"),first,1);
            saveImage(Path.of(output,"afterburner-8.png"),later,1);
        }
    }

    private static float[] renderVolume(PlumeVolumeMerger.Volume<Integer> volume, Vec3 world){
        return renderVolume(volume,world,0,0);
    }

    private static float[] renderVolume(PlumeVolumeMerger.Volume<Integer> volume, Vec3 world, int profile, int phase){
        Vec3 start = volume.from().subtract(world), axis = volume.to().subtract(volume.from()).normalize();
        // This regression is a north/south bank; the general merger checks exercise the other axes.
        var data = BufferUtils.createFloatBuffer(64*4);
        PlumeFieldPacking.write(data,0,volume.fields(),new Matrix4f(),start.toVector3f(),axis.toVector3f(),
                new Vector3f(1,0,0),new Vector3f(0,1,0),1,volume.opacity(),volume.from(),start);
        data.position(0).limit(64*4);
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D,fieldTexture);
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,64,1,GL_RGBA,GL_FLOAT,data);
        int count = volume.fields().size()>1 || volume.fields().getFirst().opacity()!=volume.opacity() ? volume.fields().size() : 0;
        float radius=Math.max(volume.radiusX(),volume.radiusY()), length=(float)volume.from().distanceTo(volume.to());
        int aspectX=Math.round(volume.radiusX()/radius*255), aspectY=Math.round(volume.radiusY()/radius*255);
        ByteBuffer vertices=BufferUtils.createByteBuffer(36*36);
        int[][] faces={{0,2,3,1},{4,5,7,6},{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3}};
        for(var face : faces) for(int triangle : new int[]{0,1,2,0,2,3}){
            int corner=face[triangle];
            vertices.putFloat((float)start.x+((corner&1)==0 ? -radius : radius)*aspectX/255F)
                    .putFloat((float)start.y+((corner&2)==0 ? -radius : radius)*aspectY/255F)
                    .putFloat((float)start.z+((corner&4)==0 ? 0 : length));
            vertices.put((byte)aspectX).put((byte)aspectY).put((byte)count).put((byte)(profile == 1 ? Math.round(volume.opacity()*255) : 5));
            vertices.putFloat(length).putFloat(radius).putShort((short)(corner|8)).putShort((short)phase);
            vertices.putShort((short)0).putShort((short)0).put((byte)(profile*127)).put((byte)Math.round(volume.start()*127)).put((byte)Math.round(volume.end()*127)).put((byte)0);
        }
        vertices.flip(); glBufferData(GL_ARRAY_BUFFER,vertices,GL_STREAM_DRAW);
        glClear(GL_COLOR_BUFFER_BIT); glDrawArrays(GL_TRIANGLES,0,36);
        var pixels=BufferUtils.createFloatBuffer(SIZE*SIZE*4);
        glReadPixels(0,0,SIZE,SIZE,GL_RGBA,GL_FLOAT,pixels);
        float[] result=new float[SIZE*SIZE*4]; pixels.get(result); return result;
    }

    private static void saveImage(Path path, float[] pixels) throws Exception{
        saveImage(path,pixels,8);
    }

    private static void saveImage(Path path, float[] pixels, float exposure) throws Exception{
        Files.createDirectories(path.getParent());
        var image = new java.awt.image.BufferedImage(SIZE,SIZE,java.awt.image.BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++){
            int offset=(y*SIZE+x)*4, color=0;
            for(int channel=0;channel<3;channel++) color=(color<<8)|Math.clamp(Math.round(pixels[offset+channel]*pixels[offset+3]*255*exposure),0,255);
            image.setRGB(x,SIZE-y-1,color);
        }
        javax.imageio.ImageIO.write(image,"png",path.toFile());
    }

    private static float sample(float[] pixels, float x, float z){
        Vector3f point=new Matrix4f(PROJECTION).mul(VIEW).transformProject(new Vector3f(x,0,z));
        int px=Math.clamp((int)((point.x*.5F+.5F)*SIZE),0,SIZE-1), py=Math.clamp((int)((point.y*.5F+.5F)*SIZE),0,SIZE-1);
        int offset=(py*SIZE+px)*4;
        return pixels[offset+2]*pixels[offset+3];
    }
    private static int compile(int type, String source){
        int shader=glCreateShader(type); glShaderSource(shader,source); glCompileShader(shader);
        check(glGetShaderi(shader,GL_COMPILE_STATUS) != 0,glGetShaderInfoLog(shader)); return shader;
    }
    private static void matrix(String name, Matrix4f matrix){
        var buffer=BufferUtils.createFloatBuffer(16); matrix.get(buffer);
        glUniformMatrix4fv(glGetUniformLocation(program,name),false,buffer);
    }
    private static void nearest(){
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST); glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
