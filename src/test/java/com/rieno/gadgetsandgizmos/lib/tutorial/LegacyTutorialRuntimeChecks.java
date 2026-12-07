package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialHost;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.TargetSelector;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

// Check the actual embedded SDK binary without initializing its game services.
public final class LegacyTutorialRuntimeChecks{
    private LegacyTutorialRuntimeChecks(){}
    public static void main(String[] args) throws Throwable{
        try(var jar = new ZipFile(args[0])){
            checkMixins(jar);
            var previous = Thread.currentThread().getContextClassLoader();
            try(var loader = new URLClassLoader(new URL[]{Path.of(args[0]).toUri().toURL()}, previous){
                @Override protected Class<?> findClass(String name) throws ClassNotFoundException{
                    if(!name.equals("com.rieno.guidedtutorials.tutorial.TutorialData$Sync")) return super.findClass(name);
                    try{
                        var node = read(jar, name.replace('.', '/') + ".class");
                        node.methods.removeIf(method -> method.name.equals("<clinit>"));
                        var writer = new ClassWriter(0); node.accept(writer);
                        byte[] bytes = writer.toByteArray();
                        return defineClass(name, bytes, 0, bytes.length);
                    }catch(Exception err){ throw new ClassNotFoundException(name, err); }
                }
            }){
                Thread.currentThread().setContextClassLoader(loader);
                host(loader);
                wire(loader);
            }finally{ Thread.currentThread().setContextClassLoader(previous); }
        }
        System.out.println("Embedded legacy SDK host, packet and compatibility-hook checks passed");
    }
    private static void host(ClassLoader loader) throws Exception{
        var api = loader.loadClass("com.rieno.guidedtutorials.client.TutorialHost");
        var id = ResourceLocation.parse("legacy:block_gui");
        var source = Proxy.newProxyInstance(loader, new Class<?>[]{api}, (proxy, method, args) -> {
            if(method.getName().equals("tutorialScreenId")) return id;
            if(method.getName().equals("tutorialTargets")){
                var region = loader.loadClass("com.rieno.guidedtutorials.client.TutorialRegion").getConstructor(int.class, int.class, int.class, int.class).newInstance(1, 2, 30, 40);
                return Map.of("button", region);
            }
            if(method.getName().equals("applyTutorialSetup")){
                var action = args[0];
                return action.getClass().getMethod("type").invoke(action).equals("click") && action.getClass().getMethod("target").invoke(action).equals("button");
            }
            if(method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
            return null;
        });
        var host = (TutorialHost)TutorialRuntimeBridge.host(source, TutorialRuntime.STANDALONE, TutorialRuntime.LIBRARY);
        check(host.tutorialScreenId().equals(id), "A legacy SDK host remains visible to the new implementation");
        check(host.tutorialTargets().get("button").equals(new TutorialRegion(1, 2, 30, 40)), "Legacy target records cross the namespace boundary");
        check(host.applyTutorialSetup(new GuidedTutorial.Setup("click", "button", "right")), "Current setup records reach legacy screen callbacks");
        check(host.tutorialScreenIds().contains(id), "Default host methods retain their behavior");
        var launcherApi = loader.loadClass("com.rieno.guidedtutorials.client.TutorialLaunchers$Launcher");
        var launcher = Proxy.newProxyInstance(loader, new Class<?>[]{launcherApi}, (proxy, method, args) -> {
            if(method.getName().equals("supports")) return args[0].getClass().getMethod("screen").invoke(args[0]).equals(id);
            return null;
        });
        var adapted = (com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialLaunchers.Launcher)TutorialRuntimeBridge.launcher(launcher, TutorialRuntime.STANDALONE, TutorialRuntime.LIBRARY);
        var tutorial = new GuidedTutorial(2, "Legacy launcher", id, null, null, null, null, null, null, List.of(new GuidedTutorial.Step("intro", "Intro", "Body")));
        check(adapted.supports(tutorial), "Legacy launchers can present tutorials through the elected runtime");
    }
    private static void wire(ClassLoader loader) throws Throwable{
        var type = loader.loadClass("com.rieno.guidedtutorials.tutorial.TutorialData$Sync");
        var lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
        var codec = TutorialRuntimeWire.catalog(lookup);
        var id = ResourceLocation.parse("legacy:tutorial");
        String json = "{\"version\":2,\"newer_feature\":true}";
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try{
            bytes.writeVarInt(1); bytes.writeResourceLocation(id); bytes.writeUtf(json);
            Object decoded = codec.decode(bytes);
            var tutorials = (Map<?, ?>)lookup.findVirtual(type, "tutorials", MethodType.methodType(Map.class)).invoke(decoded);
            check(tutorials.get(id).equals(json), "The old packet record can carry JSON without its old parser discarding fields");
        }finally{ bytes.release(); }
    }
    private static void checkMixins(ZipFile jar) throws Exception{
        for(String name : List.of("LegacyTutorialDataMixin", "LegacyTutorialCatalogPacketMixin", "LegacyTutorialClientMixin", "LegacyTutorialHistoryMixin", "LegacyTutorialLauncherMixin", "LegacyTutorialIsolationMixin")){
            var mixin = new ClassNode();
            try(var input = LegacyTutorialRuntimeChecks.class.getResourceAsStream("/com/rieno/gadgetsandgizmos/lib/mixin/" + name + ".class")){ new ClassReader(input).accept(mixin, 0); }
            String targetName = switch(name){
                case "LegacyTutorialDataMixin" -> "com/rieno/guidedtutorials/tutorial/TutorialData";
                case "LegacyTutorialCatalogPacketMixin" -> "com/rieno/guidedtutorials/tutorial/TutorialData$Sync";
                case "LegacyTutorialClientMixin" -> "com/rieno/guidedtutorials/client/GuidedTutorials";
                case "LegacyTutorialLauncherMixin" -> "com/rieno/guidedtutorials/client/TutorialLaunchers";
                case "LegacyTutorialIsolationMixin" -> "com/rieno/guidedtutorials/tutorial/TutorialIsolation";
                default -> "com/rieno/guidedtutorials/client/TutorialHistory";
            };
            var target = read(jar, targetName + ".class");
            for(var handler : mixin.methods){
                var annotations = new ArrayList<AnnotationNode>();
                if(handler.visibleAnnotations != null) annotations.addAll(handler.visibleAnnotations);
                if(handler.invisibleAnnotations != null) annotations.addAll(handler.invisibleAnnotations);
                for(var annotation : annotations){
                    if(!annotation.desc.endsWith("/Inject;") && !annotation.desc.endsWith("/Redirect;")) continue;
                    @SuppressWarnings("unchecked") var selectors = (List<String>)value(annotation, "method");
                    var matches = target.methods.stream().filter(method -> selectors.stream().anyMatch(selector -> !TargetSelector.parse(selector, null).match(ElementNode.of(target, method)).name().equals("NONE"))).toList();
                    check(!matches.isEmpty(), "The installed legacy SDK is missing a hook target: " + name + "." + handler.name);
                    if(annotation.desc.endsWith("/Redirect;")){
                        var at = (AnnotationNode)value(annotation, "at");
                        String selector = (String)value(at, "target");
                        boolean found = matches.stream().flatMap(method -> java.util.Arrays.stream(method.instructions.toArray())).anyMatch(instruction -> {
                            if(instruction instanceof FieldInsnNode field) return selector.equals("L" + field.owner + ";" + field.name + ":" + field.desc);
                            if(instruction instanceof MethodInsnNode method) return selector.equals("L" + method.owner + ";" + method.name + method.desc);
                            return false;
                        });
                        check(found, "A legacy field or call changed shape: " + name + "." + handler.name);
                    }
                }
            }
        }
    }
    private static Object value(AnnotationNode annotation, String name){
        for(int index = 0; index < annotation.values.size(); index += 2) if(annotation.values.get(index).equals(name)) return annotation.values.get(index + 1);
        return null;
    }
    private static ClassNode read(ZipFile jar, String name) throws Exception{
        var node = new ClassNode();
        try(var input = jar.getInputStream(jar.getEntry(name))){ new ClassReader(input).accept(node, 0); }
        return node;
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
