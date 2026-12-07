package com.rieno.gadgetsandgizmos.lib.tutorial;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.LinkedHashMap;
import java.util.Map;

// Keep legacy wire catalogs as JSON until the elected runtime can parse their complete contents.
public final class TutorialRuntimeWire{
    private TutorialRuntimeWire(){}
    public static StreamCodec<RegistryFriendlyByteBuf, Object> catalog(MethodHandles.Lookup lookup){
        try{
            var constructor = lookup.findConstructor(lookup.lookupClass(), MethodType.methodType(void.class, Map.class));
            var accessor = lookup.findVirtual(lookup.lookupClass(), "tutorials", MethodType.methodType(Map.class));
            return StreamCodec.of((buf, payload) -> {
                try{
                    @SuppressWarnings("unchecked") var entries = (Map<ResourceLocation, ?>)accessor.invoke(payload);
                    var json = jsonCatalog(entries);
                    buf.writeVarInt(json.size());
                    json.forEach((id, text) -> { buf.writeResourceLocation(id); buf.writeUtf(text, 262144); });
                }catch(Throwable err){ throw failure(err); }
            }, buf -> {
                int count = buf.readVarInt(), bytes = 0;
                if(count < 0 || count > 256) throw new IllegalArgumentException("Invalid tutorial count");
                var json = new LinkedHashMap<ResourceLocation, String>();
                for(int index = 0; index < count; index++){
                    var id = buf.readResourceLocation();
                    String source = buf.readUtf(262144);
                    bytes += source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                    if(bytes > 4*1024*1024) throw new IllegalArgumentException("Tutorial catalog exceeds 4 MiB");
                    if(json.put(id, source) != null) throw new IllegalArgumentException("Duplicate tutorial " + id);
                }
                try{ return constructor.invoke(Map.copyOf(json)); }
                catch(Throwable err){ throw failure(err); }
            });
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Incompatible tutorial catalog packet", err); }
    }
    public static Map<ResourceLocation, String> jsonCatalog(Map<ResourceLocation, ?> tutorials){
        var json = new LinkedHashMap<ResourceLocation, String>();
        tutorials.forEach((id, value) -> {
            if(value instanceof String source) json.put(id, source);
            else try{ json.put(id, (String)value.getClass().getMethod("toJson").invoke(value)); }
            catch(ReflectiveOperationException err){ throw new IllegalArgumentException("Cannot serialize tutorial " + id, err); }
        });
        return Map.copyOf(json);
    }
    private static RuntimeException failure(Throwable err){
        if(err instanceof Error error) throw error;
        return err instanceof RuntimeException failure ? failure : new IllegalStateException(err);
    }
}
