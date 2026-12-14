package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.util.Objects;
import java.util.UUID;

// A single-consumer stream. Closing it releases its owner's capacity immediately.
public final class AudioStream implements AutoCloseable{
    public enum State{ BUFFERING, READY, ENDED, FAILED, CLOSED }
    public record Info(String title, String url, long durationMillis, boolean live){}
    public record Status(UUID id, State state, Info info, long framesRead, String error){}
    private final UUID id = UUID.randomUUID();
    private final AudioDecoder.Source source;
    private final Runnable release;
    private Object consumer;
    private boolean closed, ready;
    private long frames;

    AudioStream(AudioDecoder.Source source, Runnable release){ this.source = Objects.requireNonNull(source); this.release = release; }
    public UUID id(){ return id; }
    public Info info(){ return source.info(); }
    public synchronized Status status(){
        String error = source.error();
        State state = closed ? State.CLOSED : error != null ? State.FAILED : source.ended() ? State.ENDED : ready ? State.READY : State.BUFFERING;
        return new Status(id, state, info(), frames, error);
    }
    public synchronized AudioFrame poll(){
        if(consumer != null) throw new IllegalStateException("The stream belongs to a playback");
        return next();
    }
    synchronized void claim(Object value){
        if(closed || consumer != null) throw new IllegalStateException("The stream is closed or already playing");
        consumer = value;
    }
    synchronized AudioFrame poll(Object value){
        if(consumer != value) throw new IllegalStateException("The playback does not own this stream");
        return next();
    }
    private AudioFrame next(){
        if(closed) return null;
        AudioFrame frame = source.poll(); ready = frame != null;
        if(frame != null) frames++;
        return frame;
    }
    @Override public synchronized void close(){
        if(closed) return;
        closed = true;
        try{ source.close(); }finally{ release.run(); }
    }
}
