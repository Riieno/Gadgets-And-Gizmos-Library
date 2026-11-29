package com.rieno.gadgetsandgizmos.lib.advancement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

// Let a consuming mod grant its own criterion after validating server gameplay
public final class SimpleAdvancementTrigger extends SimpleCriterionTrigger<SimpleAdvancementTrigger.Instance>{
    @Override
    public Codec<Instance> codec(){ return Instance.CODEC; }

    public void trigger(ServerPlayer player){ trigger(player, instance -> true); }

    // Award players near a world position in the supplied dimension
    public void triggerNearby(Level level, Vec3 pos, double radius){
        if(level == null || level.isClientSide || pos == null || !Double.isFinite(radius) || radius < 0) return;
        var server = level.getServer();
        if(server == null) return;
        for(ServerPlayer player : server.getPlayerList().getPlayers()){
            if(player.level().dimension().equals(level.dimension()) && player.distanceToSqr(pos) <= radius * radius){
                trigger(player);
            }
        }
    }

    public record Instance(Optional<ContextAwarePredicate> player) implements SimpleCriterionTrigger.SimpleInstance{
        public static final Codec<Instance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player)
        ).apply(instance, Instance::new));
    }
}
