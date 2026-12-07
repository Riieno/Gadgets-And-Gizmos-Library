package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

// Every tutorial the client knows, for tutorial lists such as a documentation page, and starting one from where the player is.
// Ending a started tutorial, by finishing, skipping or closing it, returns to the screen it was started from.
public final class TutorialCatalog{
    // state is "new", "completed", "skipped" or "updated" (seen at an older revision); launchable says whether start can play it
    // from the origin given to entries; next lists its follow-up tutorials; entryPoint is false for follow-ups that only start
    // when chosen
    public record Entry(ResourceLocation id, String title, ResourceLocation screen, @Nullable ResourceLocation block, int steps,
                        String state, boolean launchable, List<ResourceLocation> next, boolean entryPoint){
        public Entry{ next = List.copyOf(next); }
    }
    // Which tutorials a list shows: ALL installed tutorials, or only those whose id namespace belongs to the listed mods or packs,
    // so a mod's tutorial list can show just its own
    public record Scope(@Nullable java.util.Set<String> namespaces){
        public static final Scope ALL = new Scope(null);
        public Scope{ namespaces = namespaces == null ? null : java.util.Set.copyOf(namespaces); }
        public static Scope of(String... namespaces){ return new Scope(java.util.Set.of(namespaces)); }
        public boolean includes(ResourceLocation id){ return namespaces == null || namespaces.contains(id.getNamespace()); }
    }
    public interface Provider{
        List<Entry> entries(@Nullable Screen origin);
        boolean start(Screen origin, ResourceLocation id);
    }
    private static final Provider OWN = new Provider(){
        @Override public List<Entry> entries(Screen origin){ return GuidedTutorials.catalog(origin); }
        @Override public boolean start(Screen origin, ResourceLocation id){ return GuidedTutorials.launch(origin, id); }
    };
    private static volatile Provider provider = OWN;
    private TutorialCatalog(){}

    public static List<Entry> entries(@Nullable Screen origin){ return provider.entries(origin); }
    public static List<Entry> entries(@Nullable Screen origin, Scope scope){
        return provider.entries(origin).stream().filter(entry -> scope.includes(entry.id())).toList();
    }
    public static boolean start(Screen origin, ResourceLocation id){ return provider.start(origin, id); }
    // Another tutorial runtime that owns playback while installed answers instead
    public static void setProvider(Provider next){ if(next != null && next.getClass().getName().startsWith(TutorialRuntime.root(TutorialRuntime.STANDALONE)) && !TutorialRuntime.active(TutorialRuntime.STANDALONE)) return; provider = Objects.requireNonNull(next); }
}
