package com.rieno.gadgetsandgizmos.lib.tablet;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

// Register server-side reader actions independently of any particular tablet screen or item
public final class TabletReaderApps{
    private static final Map<ResourceLocation, Map<String, Action>> APPS = new LinkedHashMap<>();
    private TabletReaderApps(){}
    @FunctionalInterface public interface Handler{ Result selected(Context ctx); }
    public record Context(TabletActionContext source, ResourceLocation app, String action, TabletBinding target,
                          ResourceLocation dimension, BlockState state, @Nullable BlockEntity blockEntity, Direction face){
        public void saveBinding(){ TabletBindings.save(source.sourceTabletId(), app, target); }
    }
    public record Result(boolean success, boolean repeat, Component message){
        public Result{ message = message == null ? Component.empty() : message; }
        public static Result accepted(){ return new Result(true, false, Component.empty()); }
        public static Result next(){ return new Result(true, true, Component.empty()); }
        public static Result rejected(Component message){ return new Result(false, true, message); }
    }
    private record Action(boolean saveBinding, Handler handler){}

    // The first registered action supplies the app's Reader button; callbacks run on the server thread
    public static synchronized void register(ResourceLocation app, String action, boolean saveBinding, Handler handler){
        Objects.requireNonNull(app, "app"); Objects.requireNonNull(action, "action"); Objects.requireNonNull(handler, "handler");
        if(action.length() > 160) throw new IllegalArgumentException("Reader action exceeds 160 characters");
        if(!action.equals(action.trim())) throw new IllegalArgumentException("Reader actions cannot start or end with whitespace");
        if(APPS.computeIfAbsent(app, ignored -> new LinkedHashMap<>()).putIfAbsent(action, new Action(saveBinding, handler)) != null)
            throw new IllegalStateException("Reader action already registered: " + app + "/" + action);
    }
    public static void registerBinding(ResourceLocation app, String action){ register(app, action, true, ctx -> Result.accepted()); }
    public static void register(ResourceLocation app, String action, Handler handler){ register(app, action, false, handler); }
    public static @Nullable TabletBinding lastTarget(net.minecraft.nbt.CompoundTag data){ return TabletBinding.fromTag(data.getCompound("ReaderTarget")); }
    public static synchronized boolean usesReaderMode(ResourceLocation app){ return APPS.containsKey(app); }
    public static synchronized boolean readerAction(ResourceLocation app, String action){
        var actions = APPS.get(app); return actions != null && actions.containsKey(action);
    }
    public static synchronized String defaultAction(ResourceLocation app){
        var actions = APPS.get(app); return actions == null ? "" : actions.keySet().iterator().next();
    }
    public static Result selected(ResourceLocation app, Context ctx){
        Action action;
        synchronized(TabletReaderApps.class){ var actions = APPS.get(app); action = actions == null ? null : actions.get(ctx.action()); }
        if(action == null) return Result.rejected(Component.literal("Unknown reader action"));
        var result = Objects.requireNonNull(action.handler.selected(ctx), "reader result");
        if(result.success()){
            if(action.saveBinding) TabletBindings.save(ctx.source().sourceTabletId(), app, ctx.target());
            TabletStorageApi.storage().updateApp(ctx.source().sourceTabletId(), app, data -> {
                var target = ctx.target().toTag(); target.putString("Dimension", ctx.dimension().toString());
                target.putString("Face", ctx.face().getSerializedName());
                target.putString("Block", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ctx.state().getBlock()).toString());
                data.put("ReaderTarget", target); data.putString("ReaderAction", ctx.action()); return data;
            });
        }
        return result;
    }
}
