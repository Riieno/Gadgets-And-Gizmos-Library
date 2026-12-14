package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

// Tick on the owning game thread: one decode fans out to multiple independent outputs.
public final class AudioPlayback implements AutoCloseable{
    private final AudioStream stream;
    private final List<AudioOutput> outputs;
    private AudioFrame pending;
    private int nextOutput, stalled;
    private double credit;
    private long previous = Long.MIN_VALUE;
    private boolean closed, finishing;
    private String error;

    public AudioPlayback(AudioStream stream, List<? extends AudioOutput> outputs){
        this.stream = Objects.requireNonNull(stream);
        if(outputs.isEmpty() || outputs.size() > 16) throw new IllegalArgumentException("Expected 1 to 16 audio outputs");
        this.outputs = new ArrayList<>(outputs); this.outputs.forEach(Objects::requireNonNull);
        stream.claim(this);
    }
    public AudioStream stream(){ return stream; }
    public boolean closed(){ return closed; }
    public String error(){ return error; }
    public void tick(){ tick(System.nanoTime()); }
    public void tick(long nanoTime){
        if(closed) return;
        if(previous == Long.MIN_VALUE){ previous = nanoTime; credit = 2.5; }
        else{ credit = Math.min(5, credit + Math.max(0, nanoTime - previous) / 20000000.0); previous = nanoTime; }
        try{
            if(finishing){ finish(); return; }
            if(outputs.stream().anyMatch(output -> !output.available())){ close(); return; }
            boolean progressed = false;
            while(credit >= 1){
                if(pending == null){
                    pending = stream.poll(this); nextOutput = 0;
                    if(pending == null){
                        var status = stream.status();
                        if(status.state() == AudioStream.State.ENDED){ finishing = true; nextOutput = 0; finish(); return; }
                        if(status.state() == AudioStream.State.FAILED || status.state() == AudioStream.State.CLOSED){
                            error = status.error(); close(); return;
                        }
                        break;
                    }
                }
                while(nextOutput < outputs.size()){
                    if(!outputs.get(nextOutput).offer(pending)){
                        if(++stalled > 1200){ error = "Audio output remained full"; close(); }
                        return;
                    }
                    nextOutput++;
                }
                pending = null; credit--; progressed = true;
            }
            if(progressed) stalled = 0;
            else if(++stalled > 1200){ error = "Audio input stopped producing frames"; close(); }
        }catch(RuntimeException failure){ error = failure.getMessage(); close(); }
    }
    private void finish(){
        while(nextOutput < outputs.size()){
            if(!outputs.get(nextOutput).available()){ close(); return; }
            if(!outputs.get(nextOutput).finish()){
                if(++stalled > 1200){ error = "Audio output did not drain"; close(); }
                return;
            }
            nextOutput++;
        }
        closed = true; stream.close();
    }
    @Override public void close(){
        if(closed) return; closed = true;
        try{ for(var output : outputs) try{ output.close(); }catch(RuntimeException ignored){} }
        finally{ stream.close(); }
    }
}
