package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.entity.player.Player;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

// Keep ephemeral keyboard snapshots only for equipment enabled by a consuming mod.
public final class PlayerHeldKeys{
    private static final List<Predicate<Player>> CAPTURE = new CopyOnWriteArrayList<>();
    private static final Map<Player, Sample> SAMPLES = new WeakHashMap<>();
    private PlayerHeldKeys(){}
    public static void register(Predicate<Player> enabled){ CAPTURE.add(java.util.Objects.requireNonNull(enabled)); }
    public static boolean enabled(Player player){
        return player != null && player.isAlive() && !player.isSpectator() && CAPTURE.stream().anyMatch(test -> test.test(player));
    }
    public static void update(Player player, Set<String> keys){
        if(player.level().isClientSide) throw new IllegalArgumentException("Held keys belong to the server");
        if(!enabled(player) || keys.isEmpty()) SAMPLES.remove(player);
        else SAMPLES.put(player, new Sample(Set.copyOf(keys), player.tickCount));
    }
    public static Set<String> snapshot(Player player){
        Sample sample = SAMPLES.get(player);
        if(sample == null) return Set.of();
        if(!enabled(player) || player.tickCount < sample.tick() || player.tickCount - sample.tick() > 30){
            SAMPLES.remove(player); return Set.of();
        }
        return sample.keys();
    }
    // Use short map keys while supplying plain labels alongside held state.
    public static Map<String, KeyState> namedSnapshot(Player player){ return describe(snapshot(player)); }

    public static Map<String, KeyState> describe(Set<String> keys){
        Map<String, KeyState> values = new java.util.LinkedHashMap<>();
        keys.stream().sorted().forEach(key -> values.put(KeyboardKeyNames.shortId(key), new KeyState(true, KeyboardKeyNames.plainName(key))));
        return java.util.Collections.unmodifiableMap(values);
    }

    public record KeyState(boolean pressed, String name){}
    private record Sample(Set<String> keys, int tick){}
}
