package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.sound.stream.*;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

// One bridge per session. The supplied executor must dispatch onto that session's owning game thread.
public final class StreamingAudioLua implements AutoCloseable{
    @FunctionalInterface public interface OutputFactory{ AudioOutput create(String name, float volume); }
    private final AudioStreams audio;
    private final Executor owner;
    private final OutputFactory outputs;
    private final Map<String, AudioStream> streams = new HashMap<>();
    private final Map<String, AudioPlayback> playing = new HashMap<>();
    private final Set<CompletableFuture<AudioStream>> opening = new java.util.HashSet<>();
    private final Map<String, Object> functions;
    private long generation;
    private boolean closed;

    public StreamingAudioLua(AudioStreams audio, Executor owner, OutputFactory outputs){
        this.audio = java.util.Objects.requireNonNull(audio); this.owner = java.util.Objects.requireNonNull(owner);
        this.outputs = java.util.Objects.requireNonNull(outputs);
        var calls = new LinkedHashMap<String, Object>();
        ScriptCallable open = args -> dispatch(() -> open(text(args, 0)));
        calls.put("open", open); calls.put("getStream", open);
        calls.put("read", (ScriptCallable)args -> dispatch(() -> {
            AudioStream stream = stream(text(args, 0));
            AudioFrame frame = stream.poll();
            if(frame != null) return done(frame.speakerSamples());
            var state = stream.status();
            if(state.state() == AudioStream.State.FAILED) throw new ScriptException(state.error());
            return done(state.state() == AudioStream.State.ENDED || state.state() == AudioStream.State.CLOSED ? null : false);
        }));
        calls.put("play", (ScriptCallable)args -> dispatch(() -> play(text(args, 0), text(args, 1), volume(args, 2))));
        calls.put("playUrl", (ScriptCallable)args -> dispatch(() -> {
            String name = text(args, 1); float volume = volume(args, 2);
            return open(text(args, 0)).thenCompose(result -> dispatch(() -> play((String)result[0], name, volume)));
        }));
        ScriptCallable stop = args -> dispatch(() -> {
            String id = text(args, 0); stream(id);
            var playback = playing.remove(id); if(playback != null) playback.close();
            streams.remove(id).close(); return done(true);
        });
        calls.put("stop", stop); calls.put("close", stop);
        calls.put("status", (ScriptCallable)args -> dispatch(() -> done(status(stream(text(args, 0))))));
        functions = Map.copyOf(calls);
    }
    public ScriptEnvironment environment(){ return extend(ScriptEnvironment.EMPTY); }
    public ScriptEnvironment extend(ScriptEnvironment base){
        var globals = new LinkedHashMap<>(base.globals()); var modules = new LinkedHashMap<>(base.modules());
        if(globals.putIfAbsent("audio", functions) != null || modules.putIfAbsent("gadgetsngizmos.audio", functions) != null)
            throw new IllegalArgumentException("The host already supplies an audio API");
        return new ScriptEnvironment(globals, modules);
    }
    private CompletionStage<Object[]> open(String url){
        streams.entrySet().removeIf(entry -> entry.getValue().status().state() == AudioStream.State.CLOSED);
        long expected = generation;
        var future = audio.open(url); opening.add(future);
        var result = new CompletableFuture<Object[]>();
        future.whenComplete((stream, error) -> {
            try{ owner.execute(() -> {
                opening.remove(future);
                if(error != null){ result.completeExceptionally(error); return; }
                if(closed || expected != generation){ stream.close(); result.completeExceptionally(new ScriptException("Audio session was reset")); return; }
                String id = stream.id().toString(); streams.put(id, stream); result.complete(new Object[]{id});
            }); }catch(RuntimeException failure){ if(stream != null) stream.close(); result.completeExceptionally(failure); }
        });
        result.whenComplete((value, error) -> { if(result.isCancelled()) future.cancel(true); });
        return result;
    }
    private CompletionStage<Object[]> play(String id, String name, float volume){
        if(playing.containsKey(id)) throw new ScriptException("The stream is already playing");
        AudioStream stream = stream(id);
        AudioOutput output = outputs.create(name, volume);
        if(output == null) throw new ScriptException("Audio output is unavailable: " + name);
        if(!output.available()){ output.close(); throw new ScriptException("Audio output is unavailable: " + name); }
        try{ playing.put(id, new AudioPlayback(stream, List.of(output))); }
        catch(RuntimeException error){ output.close(); throw error; }
        return done(id);
    }
    private CompletionStage<Object[]> dispatch(Supplier<CompletionStage<Object[]>> call){
        var result = new CompletableFuture<Object[]>();
        try{ owner.execute(() -> {
            try{
                if(closed) throw new ScriptException("Audio session is closed");
                call.get().whenComplete((values, error) -> { if(error == null) result.complete(values); else result.completeExceptionally(error); });
            }catch(RuntimeException error){ result.completeExceptionally(error); }
        }); }catch(RuntimeException error){ result.completeExceptionally(error); }
        return result;
    }
    private AudioStream stream(String id){
        AudioStream stream = streams.get(id);
        if(stream == null) throw new ScriptException("Unknown audio stream");
        return stream;
    }
    public static Map<String, Object> status(AudioStream stream){
        var status = stream.status(); var info = status.info(); var result = new LinkedHashMap<String, Object>();
        result.put("id", status.id().toString()); result.put("state", status.state().name().toLowerCase(java.util.Locale.ROOT));
        result.put("title", info.title()); result.put("url", info.url()); result.put("duration", info.durationMillis());
        result.put("live", info.live()); result.put("frames", status.framesRead());
        if(status.error() != null) result.put("error", status.error());
        return result;
    }
    public void tick(){
        if(closed) return;
        playing.values().forEach(AudioPlayback::tick);
        playing.entrySet().removeIf(entry -> entry.getValue().closed());
    }
    public void reset(){
        generation++;
        List.copyOf(opening).forEach(future -> future.cancel(true)); opening.clear();
        playing.values().forEach(AudioPlayback::close); playing.clear();
        streams.values().forEach(AudioStream::close); streams.clear();
    }
    @Override public void close(){ if(closed) return; closed = true; reset(); audio.close(); }
    private static String text(List<Object> args, int index){
        if(index >= args.size() || !(args.get(index) instanceof String value) || value.isBlank()) throw new ScriptException("Expected a nonempty string at argument " + (index + 1));
        return value;
    }
    private static float volume(List<Object> args, int index){
        if(index >= args.size() || args.get(index) == null) return 1;
        if(!(args.get(index) instanceof Number number)) throw new ScriptException("Expected a numeric volume");
        float value = number.floatValue();
        if(!Float.isFinite(value) || value < 0 || value > 3) throw new ScriptException("Expected volume from 0 to 3");
        return value;
    }
    private static CompletionStage<Object[]> done(Object value){ return CompletableFuture.completedFuture(new Object[]{value}); }
}
