package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.LoadingModList;
import org.apache.maven.artifact.versioning.ComparableVersion;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Properties;

// Runtime versions describe the shared tutorial implementation, independently of an enclosing mod's version.
public final class TutorialRuntime{
    public static final String LIBRARY = "gadgetsngizmos", STANDALONE = "guidedtutorials", SELF = LIBRARY;
    private static volatile Candidate selected;
    private TutorialRuntime(){}

    public record Candidate(String id, String version){
        public Candidate{ if(id == null || version == null || id.isBlank() || version.isBlank()) throw new IllegalArgumentException("A runtime needs an id and version"); }
    }
    public static Candidate select(Collection<Candidate> candidates){
        return candidates.stream().max(Comparator.<Candidate, ComparableVersion>comparing(entry -> new ComparableVersion(entry.version()))
                .thenComparingInt(entry -> entry.id().equals(LIBRARY) ? 1 : 0).thenComparing(Candidate::id))
                .orElseThrow(() -> new IllegalArgumentException("No tutorial runtime is installed"));
    }
    public static Candidate owner(){
        var previous = selected;
        if(previous != null) return previous;
        var loading = LoadingModList.get();
        if(loading == null) return new Candidate(SELF, localVersion());
        synchronized(TutorialRuntime.class){
            if(selected == null){
                var found = new ArrayList<Candidate>();
                for(String id : new String[]{LIBRARY, STANDALONE}){
                    var file = loading.getModFileById(id);
                    if(file == null) continue;
                    String version = id.equals(STANDALONE) ? file.getMods().stream().filter(mod -> mod.getModId().equals(id)).findFirst().orElseThrow().getVersion().toString() : "1.0.0";
                    var descriptor = file.getFile().findResource(descriptor(id));
                    if(Files.isRegularFile(descriptor)) try(var input = Files.newInputStream(descriptor)){
                        var properties = new Properties(); properties.load(input);
                        version = properties.getProperty("runtime_version", version);
                    }catch(IOException err){ throw new IllegalStateException("Cannot read tutorial runtime version for " + id, err); }
                    found.add(new Candidate(id, version));
                }
                if(found.isEmpty()) return new Candidate(SELF, localVersion());
                selected = select(found);
                LogUtils.getLogger().info("Selected tutorial runtime {} {} from {}", selected.id(), selected.version(), found);
            }
            return selected;
        }
    }
    public static boolean present(String id){
        var loading = LoadingModList.get();
        return loading != null && loading.getModFileById(id) != null;
    }
    public static boolean active(){ return owner().id().equals(SELF); }
    public static boolean active(String id){ return owner().id().equals(id); }
    public static String descriptor(String id){ return "META-INF/guided-tutorial/" + id + ".properties"; }
    public static boolean legacyStandalone(){
        var loading = LoadingModList.get();
        var file = loading == null ? null : loading.getModFileById(STANDALONE);
        return file != null && !Files.isRegularFile(file.getFile().findResource(descriptor(STANDALONE)));
    }
    public static boolean legacyLibrary(){
        var loading = LoadingModList.get();
        var file = loading == null ? null : loading.getModFileById(LIBRARY);
        return file != null && !Files.isRegularFile(file.getFile().findResource(descriptor(LIBRARY)));
    }
    public static String root(String id){
        return id.equals(LIBRARY) ? String.join(".", "com", "rieno", "gadgetsandgizmos", "lib") : "com.rieno." + "guidedtutorials";
    }
    public static String type(String id, String suffix){
        return root(id) + (id.equals(LIBRARY) && suffix.startsWith("client.") ? ".client.tutorial." + suffix.substring(7) : "." + suffix);
    }
    private static String localVersion(){
        try(var input = TutorialRuntime.class.getResourceAsStream("/" + descriptor(SELF))){
            if(input == null) return "1.1.0";
            var properties = new Properties(); properties.load(input);
            return properties.getProperty("runtime_version", "1.1.0");
        }catch(IOException err){ throw new IllegalStateException("Cannot read the local tutorial runtime version", err); }
    }
}
