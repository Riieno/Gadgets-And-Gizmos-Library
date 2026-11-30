package com.rieno.gadgetsandgizmos.lib.client.render;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

// Check the actual Sodium constructor hooks and native buffer growth without an OpenGL context
public final class SceneAllocationChecks{
    private static int checks;
    private static final String SODIUM = "net.caffeinemc.mods.sodium.";

    public static void main(String[] args) throws Exception{
        check(SceneRenderResources.workerThreads(10, false) == 10, "Primary terrain keeps the user's worker count");
        check(SceneRenderResources.workerThreads(10, true) == 1, "Secondary terrain uses one worker");
        check(SceneRenderResources.workerThreads(1, true) == 1, "A single requested worker stays a single worker");
        check(SceneRenderResources.workerThreads(0, true) == 0, "A disabled worker pool is not increased");
        check(SceneRenderResources.initialMeshVertices(131072, false) == 131072, "Primary mesh allocation stays unchanged");
        check(SceneRenderResources.initialMeshVertices(131072, true) == 4096, "Secondary scratch storage starts smaller");
        check(SceneRenderResources.initialMeshVertices(1024, true) == 1024, "Small requested buffers are not increased");
        check(args.length > 0, "At least one actual Sodium jar is checked");
        for(String argument : args){
            Path source = Path.of(argument);
            Path jar = runtimeJar(source);
            try(var zip = new ZipFile(jar.toFile())){
                hook(zip, "ViewSceneSodiumChunkBuilderMixin");
                hook(zip, "ViewSceneSodiumBuildBuffersMixin");
            }
            try(var loader = new SodiumLoader(jar.toUri().toURL())){ nativeBuffers(loader); }
            System.out.println("Sodium scene allocation checks passed: " + source.getFileName());
        }
        System.out.println("Scene allocation checks passed: " + checks);
    }

    // Read the production annotations so changed or missing runtime injection targets fail the check
    private static void hook(ZipFile jar, String mixin) throws Exception{
        ClassNode node;
        try(var stream = SceneAllocationChecks.class.getResourceAsStream(
                "/com/rieno/gadgetsandgizmos/lib/mixin/" + mixin + ".class")){
            if(stream == null) throw new AssertionError("Missing mixin: " + mixin);
            node = new ClassNode(); new ClassReader(stream).accept(node, 0);
        }
        var target = annotation(node.invisibleAnnotations, "/Mixin;");
        if(target == null) target = annotation(node.visibleAnnotations, "/Mixin;");
        String owner = ((List<?>)value(target, "targets")).getFirst().toString().replace('.', '/');
        ClassNode runtime;
        try(var stream = jar.getInputStream(jar.getEntry(owner + ".class"))){
            runtime = new ClassNode(); new ClassReader(stream).accept(runtime, 0);
        }
        int matched = 0;
        for(var handler : node.methods){
            var injection = annotation(handler.visibleAnnotations, "/ModifyArg;");
            if(injection == null) injection = annotation(handler.visibleAnnotations, "/ModifyExpressionValue;");
            if(injection == null) continue;
            Object atValue = value(injection, "at");
            var at = (AnnotationNode)(atValue instanceof List<?> list ? list.getFirst() : atValue);
            String invocation = value(at, "target").toString();
            int separator = invocation.indexOf(';');
            int descriptor = invocation.indexOf('(');
            String callOwner = invocation.substring(1, separator);
            String callName = invocation.substring(separator + 1, descriptor);
            String callDescriptor = invocation.substring(descriptor);
            for(var method : runtime.methods){
                if(!method.name.equals("<init>")) continue;
                for(var instruction : method.instructions){
                    if(instruction instanceof MethodInsnNode call && call.owner.equals(callOwner)
                            && call.name.equals(callName) && call.desc.equals(callDescriptor)) matched++;
                }
            }
            check(handler.instructions.iterator().hasNext(), "The injected policy handler has executable code");
        }
        check(matched == 1, mixin + " matches exactly one constructor call in " + jar.getName());
    }

    private static AnnotationNode annotation(List<AnnotationNode> annotations, String suffix){
        if(annotations != null) for(var annotation : annotations) if(annotation.desc.endsWith(suffix)) return annotation;
        return null;
    }
    private static Object value(AnnotationNode annotation, String name){
        if(annotation != null) for(int index = 0; index < annotation.values.size(); index += 2)
            if(annotation.values.get(index).equals(name)) return annotation.values.get(index + 1);
        throw new AssertionError("Missing mixin annotation property: " + name);
    }

    private static void nativeBuffers(ClassLoader loader) throws Exception{
        var formats = loader.loadClass(SODIUM + "client.render.chunk.vertex.format.ChunkMeshFormats");
        Object vertexType = formats.getField("COMPACT").get(null);
        var vertexInterface = loader.loadClass(SODIUM + "client.render.chunk.vertex.format.ChunkVertexType");
        var type = loader.loadClass(SODIUM + "client.render.chunk.vertex.builder.ChunkMeshBufferBuilder");
        var constructor = type.getConstructor(vertexInterface, int.class);
        var buffer = type.getDeclaredField("buffer"); buffer.setAccessible(true);
        var stride = type.getDeclaredField("stride"); stride.setAccessible(true);
        Object primary = constructor.newInstance(vertexType, SceneRenderResources.initialMeshVertices(131072, false));
        Object secondary = constructor.newInstance(vertexType, SceneRenderResources.initialMeshVertices(131072, true));
        try{
            type.getMethod("start", int.class).invoke(primary, 0);
            type.getMethod("start", int.class).invoke(secondary, 0);
            int bytesPerVertex = stride.getInt(secondary);
            int original = ((ByteBuffer)buffer.get(primary)).capacity();
            check(original == 131072 * bytesPerVertex, "Primary native storage keeps its original capacity");
            check(((ByteBuffer)buffer.get(secondary)).capacity() == 4096 * bytesPerVertex,
                    "Secondary native storage allocates only its initial budget");
            check(original / ((ByteBuffer)buffer.get(secondary)).capacity() == 32, "Initial per-buffer allocation falls by 32 times");
            var grow = type.getDeclaredMethod("ensureCapacity", int.class); grow.setAccessible(true);
            grow.invoke(secondary, 4096 + 4);
            check(((ByteBuffer)buffer.get(secondary)).capacity() >= (4096 + 4) * bytesPerVertex,
                    "Complex geometry grows beyond the initial budget without truncation");
        }finally{
            type.getMethod("destroy").invoke(primary);
            type.getMethod("destroy").invoke(secondary);
        }
        check(buffer.get(primary) == null && buffer.get(secondary) == null, "Both native allocations are released");
    }

    // Recent Sodium distributions wrap the renderer in a nested mod jar
    private static Path runtimeJar(Path source) throws Exception{
        try(var zip = new ZipFile(source.toFile())){
            if(zip.getEntry("net/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkBuilder.class") != null) return source;
            var entries = zip.entries();
            while(entries.hasMoreElements()){
                var entry = entries.nextElement();
                if(!entry.getName().endsWith("-mod.jar")) continue;
                Path target = Files.createTempFile("gng-sodium-allocation-", ".jar");
                try(var stream = zip.getInputStream(entry)){
                    Files.copy(stream, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                return target;
            }
        }
        throw new AssertionError("No Sodium renderer in " + source);
    }

    private static final class SodiumLoader extends URLClassLoader{
        private SodiumLoader(URL jar){ super(new URL[]{jar}, SceneAllocationChecks.class.getClassLoader()); }
        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException{
            synchronized(getClassLoadingLock(name)){
                if(!name.startsWith(SODIUM)) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if(type == null) type = findClass(name);
                if(resolve) resolveClass(type);
                return type;
            }
        }
    }

    private static void check(boolean condition, String message){
        if(!condition) throw new AssertionError(message);
        checks++;
    }
}
