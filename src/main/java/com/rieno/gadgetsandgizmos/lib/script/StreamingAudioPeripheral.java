package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.sound.stream.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

// Retain one binding with the speaker. Tick/reset/close on the same owning game thread as its calls.
public final class StreamingAudioPeripheral implements ScriptPeripheralBinding, AutoCloseable{
    private final AudioStreams audio;
    private final Function<Float, AudioOutput> outputs;
    private CompletableFuture<AudioStream> opening;
    private AudioPlayback playback;
    private String error;
    private boolean closed;
    public StreamingAudioPeripheral(AudioStreams audio, Function<Float, AudioOutput> outputs){
        this.audio = java.util.Objects.requireNonNull(audio); this.outputs = java.util.Objects.requireNonNull(outputs);
    }
    @Override public String getType(){ return "speaker"; }
    @ScriptFunctionBinding(mainThread = true)
    @ScriptMethodDoc(name = "playStream", signature = "playStream(url: string, [volume: number]): boolean", description = "Loads a URL asynchronously and replaces this speaker's current stream")
    public boolean playStream(String url, Optional<Double> volume){
        if(closed) throw new ScriptException("Speaker audio is closed");
        float gain = volume.orElse(1.0).floatValue();
        if(!Float.isFinite(gain) || gain < 0 || gain > 3) throw new ScriptException("Expected volume from 0 to 3");
        stopStream();
        // Create the world-facing output here, never on the decoder's completion thread.
        AudioOutput output = outputs.apply(gain);
        if(output == null) throw new ScriptException("Speaker is unavailable");
        if(!output.available()){ output.close(); throw new ScriptException("Speaker is unavailable"); }
        opening = audio.open(url);
        pendingOutput = output; error = null;
        return true;
    }
    private AudioOutput pendingOutput;
    public void tick(){
        if(closed) return;
        if(opening != null && !pendingOutput.available()){ stopStream(); return; }
        if(opening != null && opening.isDone()){
            var future = opening; opening = null;
            var output = pendingOutput; pendingOutput = null;
            try{ playback = new AudioPlayback(future.join(), List.of(output)); }
            catch(RuntimeException failure){ output.close(); error = failure.getCause() == null ? failure.getMessage() : failure.getCause().getMessage(); }
        }
        if(playback != null) playback.tick();
    }
    @ScriptFunctionBinding(mainThread = true)
    @ScriptMethodDoc(name = "stopStream", signature = "stopStream()", description = "Stops this speaker's URL stream and releases its decoder")
    public void stopStream(){
        if(opening != null){
            var future = opening; opening = null;
            if(!future.cancel(true) && !future.isCompletedExceptionally()) future.join().close();
        }
        if(pendingOutput != null){ pendingOutput.close(); pendingOutput = null; }
        if(playback != null){ playback.close(); playback = null; }
        error = null;
    }
    @ScriptFunctionBinding(mainThread = true)
    @ScriptMethodDoc(name = "getStreamStatus", signature = "getStreamStatus(): table", description = "Returns loading, idle, failed, or the active stream's status")
    public Map<String, Object> getStreamStatus(){
        if(playback != null){
            var result = new LinkedHashMap<>(StreamingAudioLua.status(playback.stream()));
            if(playback.error() != null){ result.put("state", "failed"); result.put("error", playback.error()); }
            return result;
        }
        return error == null ? Map.of("state", opening == null ? "idle" : "loading") : Map.of("state", "failed", "error", error);
    }
    @Override public void close(){ if(closed) return; closed = true; try{ stopStream(); }finally{ audio.close(); } }
}
