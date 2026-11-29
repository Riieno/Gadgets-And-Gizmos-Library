package com.rieno.gadgetsandgizmos.lib.client.render;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// Serve shaders derived at load time from the client resources, so shader reloaders can read them by name
public final class DerivedShaderResources{
    private static final String PREFIX = "shaders/core/";
    private static final List<String> SUFFIXES = List.of(".json", ".vsh", ".fsh");
    private static final Map<ResourceLocation, Derivation> DERIVED = new ConcurrentHashMap<>();
    private DerivedShaderResources(){}

    @FunctionalInterface
    public interface Transform{
        // Rewrite one source file; the suffix is .json, .vsh or .fsh
        String apply(String suffix, String source);
    }

    private record Derivation(ResourceLocation source, Transform transform){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Install the built-in pack that exposes registered derivations
    public static void register(IEventBus modBus){
        modBus.addListener((AddPackFindersEvent evt) -> {
            if(evt.getPackType() != PackType.CLIENT_RESOURCES) return;
            var info = new PackLocationInfo(GadgetsNGizmosLibrary.MOD_ID + "_derived_shaders",
                    Component.literal("Gadgets & Gizmos derived shaders"), PackSource.BUILT_IN, Optional.empty());
            var pack = Pack.readMetaAndCreate(info, new Pack.ResourcesSupplier(){
                @Override public PackResources openPrimary(PackLocationInfo location){ return new Resources(location); }
                @Override public PackResources openFull(PackLocationInfo location, Pack.Metadata metadata){ return new Resources(location); }
            }, PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, true));
            if(pack != null) evt.addRepositorySource(consumer -> consumer.accept(pack));
        });
    }

    // Expose shaders/core/<id> as the source shader rewritten by the transform
    public static void derive(ResourceLocation id, ResourceLocation source, Transform transform){
        if(id == null || source == null || transform == null) throw new IllegalArgumentException("Derived shader is incomplete");
        DERIVED.put(id, new Derivation(source, transform));
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static IoSupplier<InputStream> open(ResourceLocation location){
        if(!location.getPath().startsWith(PREFIX)) return null;
        String path = location.getPath().substring(PREFIX.length());
        for(String suffix : SUFFIXES){
            if(!path.endsWith(suffix)) continue;
            var derivation = DERIVED.get(ResourceLocation.fromNamespaceAndPath(location.getNamespace(),
                    path.substring(0, path.length() - suffix.length())));
            if(derivation == null) return null;
            var source = ResourceLocation.fromNamespaceAndPath(derivation.source().getNamespace(),
                    PREFIX + derivation.source().getPath() + suffix);
            var original = Minecraft.getInstance().getResourceManager().getResource(source);
            if(original.isEmpty()) return null;
            return () -> {
                var writer = new StringWriter();
                try(var reader = original.get().openAsReader()){ reader.transferTo(writer); }
                return new ByteArrayInputStream(derivation.transform().apply(suffix, writer.toString()).getBytes(StandardCharsets.UTF_8));
            };
        }
        return null;
    }

    // A pack with no files of its own; namespaces cover every mod so derived ids resolve in their owner's namespace
    private static final class Resources implements PackResources{
        private final PackLocationInfo info;
        private Set<String> namespaces;

        Resources(PackLocationInfo info){ this.info = info; }

        @Override public IoSupplier<InputStream> getRootResource(String... elements){ return null; }
        @Override public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location){
            return type == PackType.CLIENT_RESOURCES ? open(location) : null;
        }
        @Override public void listResources(PackType type, String namespace, String path, ResourceOutput output){}
        @Override public Set<String> getNamespaces(PackType type){
            if(type != PackType.CLIENT_RESOURCES) return Set.of();
            if(namespaces == null) namespaces = ModList.get().getMods().stream().map(mod -> mod.getModId()).collect(Collectors.toUnmodifiableSet());
            return namespaces;
        }

        @SuppressWarnings("unchecked")
        @Override public <T> T getMetadataSection(MetadataSectionSerializer<T> deserializer){
            if(deserializer != PackMetadataSection.TYPE) return null;
            return (T)new PackMetadataSection(Component.literal("Shaders derived at load time"),
                    SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES), Optional.empty());
        }

        @Override public PackLocationInfo location(){ return info; }
        @Override public void close(){}
    }
}
