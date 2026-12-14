package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptCallable;
import com.rieno.gadgetsandgizmos.lib.script.StreamingAudioLua;
import com.rieno.gadgetsandgizmos.lib.sound.stream.AudioStreamPolicy;
import com.rieno.gadgetsandgizmos.lib.sound.stream.AudioStreams;
import dan200.computercraft.api.lua.*;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPeripheral;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

// Register through ComputerCraftAPI.registerAPIFactory in the consuming mod's optional CC integration.
public final class ComputerCraftStreamingApi implements ILuaAPI, IDynamicLuaObject{
    private static final String[] METHODS = {"open", "getStream", "read", "play", "playUrl", "stop", "close", "status"};
    private final IComputerSystem computer;
    private final AudioStreamPolicy policy;
    private final String event = "gadgetsngizmos_audio_" + UUID.randomUUID();
    private volatile StreamingAudioLua bridge;
    private volatile CompletableFuture<StreamingAudioLua> ready;
    private java.util.concurrent.Executor owner;
    public ComputerCraftStreamingApi(IComputerSystem computer, AudioStreamPolicy policy){
        this.computer = java.util.Objects.requireNonNull(computer); this.policy = java.util.Objects.requireNonNull(policy);
    }
    @Override public String[] getNames(){ return new String[]{"audio"}; }
    @Override public String getModuleName(){ return "gadgetsngizmos.audio"; }
    @Override public String[] getMethodNames(){ return METHODS.clone(); }
    @Override public void startup(){ ready = new CompletableFuture<>(); }
    private StreamingAudioLua create(){
        var server = computer.getLevel().getServer();
        owner = server::execute;
        return new StreamingAudioLua(AudioStreams.create(policy), owner, (name, volume) -> {
            var target = computer.getAvailablePeripheral(name);
            SpeakerPeripheral speaker = target instanceof SpeakerPeripheral nativeSpeaker ? nativeSpeaker
                    : target instanceof ComputerCraftStreamingPeripheral wrapped ? wrapped.speaker() : null;
            if(speaker == null) throw new IllegalArgumentException("Not an attached speaker: " + name);
            // This CC version accepts the context without dispatching another game-thread task.
            return new ComputerCraftAudioOutput(speaker, task -> { throw new LuaException("Main-thread dispatch is unavailable here"); },
                    () -> computer.getAvailablePeripheral(name) == target, volume);
        });
    }
    @Override public void update(){
        var pending = ready;
        if(pending == null) return;
        if(bridge == null && !pending.isDone()){
            try{ bridge = create(); pending.complete(bridge); }
            catch(RuntimeException | LinkageError error){ pending.completeExceptionally(error); }
        }
        var current = bridge; if(current != null) current.tick();
    }
    @Override public void shutdown(){
        var pending = ready; ready = null;
        if(pending != null) pending.cancel(false);
        var current = bridge; bridge = null;
        if(current != null) owner.execute(current::close);
    }
    @Override public MethodResult callMethod(ILuaContext context, int method, IArguments arguments) throws LuaException{
        var pending = ready;
        if(pending == null) throw new LuaException("Audio API is unavailable");
        Object[] copy = arguments.getAll();
        var future = pending.thenCompose(current -> {
            @SuppressWarnings("unchecked") var functions = (java.util.Map<String, Object>)current.environment().globals().get("audio");
            return ((ScriptCallable)functions.get(METHODS[method])).invoke(Arrays.asList(copy));
        });
        if(future.isDone()) return result(future);
        String request = UUID.randomUUID().toString();
        future.whenComplete((value, error) -> { if(ready == pending) computer.queueEvent(event, request); });
        return await(future, request);
    }
    private MethodResult await(CompletableFuture<Object[]> future, String request){
        return MethodResult.pullEvent(event, args -> {
            if(args.length < 2 || !request.equals(args[1])) return await(future, request);
            return result(future);
        });
    }
    private static MethodResult result(CompletableFuture<Object[]> future) throws LuaException{
        try{ return MethodResult.of(future.join()); }
        catch(CompletionException | java.util.concurrent.CancellationException error){
            Throwable cause = error.getCause() == null ? error : error.getCause();
            throw new LuaException(cause.getMessage() == null ? "Audio request failed" : cause.getMessage());
        }
    }
}
