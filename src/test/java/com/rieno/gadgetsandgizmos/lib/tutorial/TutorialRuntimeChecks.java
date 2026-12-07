package com.rieno.gadgetsandgizmos.lib.tutorial;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;

public final class TutorialRuntimeChecks{
    private TutorialRuntimeChecks(){}
    public static void main(String[] args){ run(); }
    public static void run(){
        var library = new TutorialRuntime.Candidate(TutorialRuntime.LIBRARY, "1.1.0");
        var older = new TutorialRuntime.Candidate(TutorialRuntime.STANDALONE, "1.0.0");
        var newer = new TutorialRuntime.Candidate(TutorialRuntime.STANDALONE, "1.2.0");
        check(TutorialRuntime.select(List.of(library, older)).equals(library), "A newer built-in runtime wins over an older embedded SDK");
        check(TutorialRuntime.select(List.of(older, library)).equals(library), "Discovery order cannot select the older SDK");
        check(TutorialRuntime.select(List.of(library, newer)).equals(newer), "A newer SDK wins over the built-in runtime");
        check(TutorialRuntime.select(List.of(newer, library)).equals(newer), "The SDK also wins when discovered first");
        check(TutorialRuntime.select(List.of(library, new TutorialRuntime.Candidate(TutorialRuntime.STANDALONE, "1.1.0"))).equals(library), "Equal implementation versions have one deterministic owner");
        check(TutorialRuntime.select(List.of(new TutorialRuntime.Candidate(TutorialRuntime.STANDALONE, "1.10.0"),
                new TutorialRuntime.Candidate(TutorialRuntime.LIBRARY, "1.9.0"))).version().equals("1.10.0"), "Numeric versions are not ordered lexically");
        check(TutorialRuntime.select(List.of(new TutorialRuntime.Candidate(TutorialRuntime.LIBRARY, "1.1.0-rc1"),
                new TutorialRuntime.Candidate(TutorialRuntime.STANDALONE, "1.1.0"))).id().equals(TutorialRuntime.STANDALONE), "Release versions outrank their prereleases");
        var id = ResourceLocation.parse("example:future_fields");
        String source = "{\"version\":2,\"newer_feature\":{\"enabled\":true},\"steps\":[{\"body\":\"**Keep Markdown**\"}]}";
        var codec = TutorialRuntimeWire.catalog(Packet.lookup());
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try{
            codec.encode(buf, new Packet(Map.of(id, source)));
            var decoded = (Packet)codec.decode(buf);
            check(decoded.tutorials().get(id).equals(source), "Wire aliases preserve fields that only the elected parser understands");
            check(!buf.isReadable(), "The catalog codec consumes its complete message");
            buf.clear(); buf.writeVarInt(257);
            rejects(() -> codec.decode(buf), "Wire catalogs retain their entry bounds");
            buf.clear(); buf.writeVarInt(2);
            for(int index = 0; index < 2; index++){ buf.writeResourceLocation(id); buf.writeUtf(source); }
            rejects(() -> codec.decode(buf), "Duplicate tutorial IDs cannot replace entries during decoding");
        }finally{ buf.release(); }
        check(TutorialRuntimeWire.jsonCatalog(Map.of(id, source)).get(id).equals(source), "Opaque JSON is not parsed or reformatted by a losing runtime");
        System.out.println("Tutorial runtime version election and wire compatibility checks passed");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
    private static void rejects(Runnable action, String message){ try{ action.run(); }catch(IllegalArgumentException expected){ return; } throw new AssertionError(message); }
    private record Packet(Map<ResourceLocation, String> tutorials){ static MethodHandles.Lookup lookup(){ return MethodHandles.lookup(); } }
}
