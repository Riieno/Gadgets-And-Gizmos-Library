package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Files;
import java.util.UUID;

// Exercise world/player separation, persistence, resets and the actual scope packet codec
public final class TutorialHistoryChecks{
    private static int checks;

    public static void main(String[] args) throws Exception{
        var root = Files.createTempDirectory("gng-tutorial-history-");
        var file = root.resolve("history.json");
        var tutorial = ResourceLocation.parse("example:first");
        var other = ResourceLocation.parse("example:second");
        var player = UUID.randomUUID();
        var first = new TutorialHistoryStore.Scope(UUID.randomUUID(), player);
        var second = new TutorialHistoryStore.Scope(UUID.randomUUID(), player);
        var otherPlayer = new TutorialHistoryStore.Scope(first.world(), UUID.randomUUID());
        var store = new TutorialHistoryStore(file);
        check(store.autoStart(), "Automatic playback is enabled by default");
        check(!store.seen(first, tutorial, 1), "New worlds start without completion");
        store.complete(first, tutorial, 2);
        check(store.seen(first, tutorial, 1) && store.seen(first, tutorial, 2), "Completion remembers its revision");
        check(!store.seen(first, tutorial, 3), "A new revision remains eligible");
        check(store.state(first, tutorial).equals("completed"), "Completion state persists");
        check(!store.seen(second, tutorial, 1), "The same player sees the tutorial in a new world");
        check(!store.seen(otherPlayer, tutorial, 1), "Another player in the same world starts fresh");
        store.skip(second, tutorial, 1);
        store.complete(otherPlayer, tutorial, 1);
        store.skip(first, other, 1);
        store.autoStart(false);

        var reopened = new TutorialHistoryStore(file);
        check(reopened.seen(first, tutorial, 2), "Returning to the first world retains completion after reload");
        check(reopened.state(second, tutorial).equals("skipped"), "The second world's skipped state survives reload");
        check(reopened.seen(otherPlayer, tutorial, 1), "Another player's completion survives reload");
        check(!reopened.autoStart(), "The client preference remains global");
        reopened.forget(first, tutorial);
        check(!reopened.seen(first, tutorial, 1) && reopened.seen(first, other, 1), "A tutorial reset only removes the selected lesson");
        check(reopened.seen(second, tutorial, 1), "A tutorial reset leaves other worlds alone");
        reopened.forgetAll(first);
        check(!reopened.seen(first, other, 1), "Reset-all clears the selected player's world history");
        check(reopened.seen(second, tutorial, 1) && reopened.seen(otherPlayer, tutorial, 1), "Reset-all retains other worlds and players");
        check(!reopened.autoStart(), "Reset-all preserves the global preference");
        String saved = Files.readString(file);
        reopened.complete(null, tutorial, 1); reopened.skip(null, tutorial, 1);
        reopened.forget(null, tutorial); reopened.forgetAll(null);
        check(Files.readString(file).equals(saved), "An unknown or disconnected scope cannot write history");
        check(!reopened.seen(null, tutorial, 1) && reopened.state(null, tutorial).isEmpty(), "An unknown scope cannot inherit another world's history");
        var reconnected = new TutorialHistoryStore(file);
        check(!reconnected.seen(first, other, 1) && reconnected.seen(second, tutorial, 1), "Scoped resets survive reconnects");

        var legacyFile = root.resolve("legacy.json");
        Files.writeString(legacyFile, "{\"auto_start\":false,\"tutorials\":{\"example:first\":{\"revision\":99,\"state\":\"completed\"}}}");
        var legacy = new TutorialHistoryStore(legacyFile);
        check(!legacy.seen(first, tutorial, 1) && !legacy.seen(second, tutorial, 1), "Unscoped legacy completion does not suppress new-world tutorials");
        check(!legacy.autoStart(), "Existing client preferences are retained");
        legacy.complete(first, other, 1);
        var retained = JsonParser.parseString(Files.readString(legacyFile)).getAsJsonObject();
        check(retained.getAsJsonObject("tutorials").has(tutorial.toString()), "Legacy history is preserved without guessing its world");

        var identity = TutorialWorldIdentity.load(new CompoundTag(), null);
        var identityTag = identity.save(new CompoundTag(), null);
        check(identity.isDirty(), "A new world's ID is scheduled for saving");
        check(TutorialWorldIdentity.load(identityTag, null).save(new CompoundTag(), null).getUUID("Id").equals(identityTag.getUUID("Id")),
                "World identity survives saving and reloading");
        var newWorld = TutorialWorldIdentity.load(new CompoundTag(), null).save(new CompoundTag(), null);
        check(!newWorld.getUUID("Id").equals(identityTag.getUUID("Id")), "A new world receives a different identity");
        checkCodec(first);
        System.out.println("Tutorial history checks passed: " + checks);
    }

    @SuppressWarnings("unchecked")
    private static void checkCodec(TutorialHistoryStore.Scope scope) throws Exception{
        var type = Class.forName(TutorialData.class.getName() + "$HistoryScope");
        var constructor = type.getDeclaredConstructor(TutorialHistoryStore.Scope.class);
        constructor.setAccessible(true);
        var field = type.getDeclaredField("CODEC"); field.setAccessible(true);
        var codec = (StreamCodec<RegistryFriendlyByteBuf, Object>)field.get(null);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try{
            codec.encode(buffer, constructor.newInstance(scope));
            var accessor = type.getDeclaredMethod("scope"); accessor.setAccessible(true);
            check(scope.equals(accessor.invoke(codec.decode(buffer))), "The network scope retains both world and player identity");
            check(buffer.readableBytes() == 0, "Scope packet decoding consumes the complete payload");
        }finally{ buffer.release(); }
    }

    private static void check(boolean condition, String message){
        if(!condition) throw new AssertionError(message);
        checks++;
    }
}
