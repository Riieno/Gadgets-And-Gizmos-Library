package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.client.renderer.block.model.multipart.AndCondition;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.KeyValueCondition;
import net.minecraft.client.renderer.block.model.multipart.OrCondition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Predicate;

// Share immutable predicate programs within one unbaked model owner's lifetime
public final class ModelConditionCache{
    private final Map<Condition, Map<StateDefinition<Block, BlockState>, Predicate<BlockState>>> compiled = new IdentityHashMap<>();
    private final Map<Condition, Boolean> reusable = new IdentityHashMap<>();

    // Unknown factories run without a cache lock and retain their original per-call behaviour.
    public Predicate<BlockState> getIfReusable(Condition condition, StateDefinition<Block, BlockState> definition,
            BiFunction<Condition, StateDefinition<Block, BlockState>, Predicate<BlockState>> compiler){
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(compiler, "compiler");
        boolean share;
        synchronized(this){
            Boolean previous = reusable.get(condition);
            if(previous == null){ previous = canReuse(condition); reusable.put(condition, previous); }
            share = previous;
        }
        return share ? get(condition, definition, compiler) : compiler.apply(condition, definition);
    }

    // Compilation is serialized; evaluating the returned predicate still reads each supplied state.
    public synchronized Predicate<BlockState> get(Condition condition, StateDefinition<Block, BlockState> definition,
            BiFunction<Condition, StateDefinition<Block, BlockState>, Predicate<BlockState>> compiler){
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(compiler, "compiler");
        var definitions = compiled.get(condition);
        Predicate<BlockState> previous = definitions == null ? null : definitions.get(definition);
        if(previous != null) return previous;
        Predicate<BlockState> predicate = compiler.apply(condition, definition);
        if(predicate != null) compiled.computeIfAbsent(condition, ignored -> new IdentityHashMap<>()).put(definition, predicate);
        return predicate;
    }

    // Unknown factories retain their original call semantics, including custom children of vanilla trees.
    public static boolean canReuse(Condition condition){
        if(condition == null) return false;
        if(condition == Condition.TRUE || condition == Condition.FALSE || condition.getClass() == KeyValueCondition.class) return true;
        if((condition.getClass() == AndCondition.class || condition.getClass() == OrCondition.class)
                && condition instanceof MultipartConditionTree tree){
            Iterable<? extends Condition> children = tree.gadgetsngizmos$conditionChildren();
            if(!(children instanceof java.util.Collection<?>)) return false;
            for(Condition child : children) if(!canReuse(child)) return false;
            return true;
        }
        return false;
    }

    // Dynamic model owners may explicitly discard compiled schemas; resource reloads replace selector owners.
    public synchronized void clear(){ compiled.clear(); reusable.clear(); }
}
