package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.net.URI;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Retain one service per host, and close it when that host unloads or stops.
public final class AudioStreams implements AutoCloseable{
    private final AudioStreamPolicy policy;
    private final AudioDecoder decoder;
    private final ThreadPoolExecutor workers;
    private final Set<AudioStream> streams = new HashSet<>();
    private final Set<CompletableFuture<AudioStream>> opening = new HashSet<>();
    private boolean closed;

    public static AudioStreams create(AudioStreamPolicy policy){ return new AudioStreams(policy, AudioDecoderRuntime.create(policy)); }
    public AudioStreams(AudioStreamPolicy policy, AudioDecoder decoder){
        this.policy = Objects.requireNonNull(policy); this.decoder = Objects.requireNonNull(decoder);
        workers = new ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(policy.maxStreams()), task -> {
            Thread thread = new Thread(task, "gadgetsngizmos-audio-loader"); thread.setDaemon(true); return thread;
        });
        workers.allowCoreThreadTimeOut(true);
    }
    public AudioStreamPolicy policy(){ return policy; }
    public synchronized int size(){ return streams.size() + opening.size(); }
    public synchronized CompletableFuture<AudioStream> open(String url){
        if(closed) return CompletableFuture.failedFuture(new IllegalStateException("Audio service is closed"));
        if(size() >= policy.maxStreams()) return CompletableFuture.failedFuture(new IllegalStateException("Audio stream limit reached"));
        final URI uri;
        try{
            Objects.requireNonNull(url);
            if(url.length() > 8192) throw new IllegalArgumentException("Audio URL exceeds 8192 characters");
            uri = URI.create(url);
        }
        catch(RuntimeException error){ return CompletableFuture.failedFuture(error); }
        var future = new CompletableFuture<AudioStream>(); opening.add(future);
        try{ workers.execute(() -> load(uri, future)); }
        catch(RuntimeException error){ opening.remove(future); future.completeExceptionally(error); }
        return future;
    }
    private void load(URI uri, CompletableFuture<AudioStream> future){
        AudioStream stream = null;
        try{
            policy.network().validate(uri, false);
            synchronized(this){ if(closed || future.isCancelled()) return; }
            AudioDecoder.Source source = decoder.open(uri);
            final AudioStream[] slot = new AudioStream[1];
            stream = new AudioStream(source, () -> { synchronized(this){ streams.remove(slot[0]); } }); slot[0] = stream;
            synchronized(this){
                opening.remove(future);
                if(closed || future.isCancelled()){ stream.close(); return; }
                streams.add(stream);
            }
            if(!future.complete(stream)) stream.close();
        }catch(Exception | LinkageError error){
            if(stream != null) stream.close();
            synchronized(this){ opening.remove(future); }
            future.completeExceptionally(error);
        }finally{ synchronized(this){ opening.remove(future); } }
    }
    @Override public void close(){
        Set<AudioStream> active;
        Set<CompletableFuture<AudioStream>> pending;
        synchronized(this){
            if(closed) return; closed = true;
            active = Set.copyOf(streams); pending = Set.copyOf(opening); opening.clear();
        }
        pending.forEach(future -> future.cancel(true));
        active.forEach(AudioStream::close);
        workers.shutdownNow(); decoder.close();
    }
}
