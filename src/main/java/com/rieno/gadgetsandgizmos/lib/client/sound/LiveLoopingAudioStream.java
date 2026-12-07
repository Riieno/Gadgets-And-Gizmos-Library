package com.rieno.gadgetsandgizmos.lib.client.sound;

import net.minecraft.client.sounds.AudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

// Decide whether to repeat at each stream boundary without replacing the playing audio channel
public final class LiveLoopingAudioStream implements AudioStream{
    private final Supplier<CompletableFuture<AudioStream>> reopen;
    private final BooleanSupplier looping;
    private AudioStream stream;

    public LiveLoopingAudioStream(AudioStream stream, Supplier<CompletableFuture<AudioStream>> reopen, BooleanSupplier looping){
        this.stream = stream;
        this.reopen = reopen;
        this.looping = looping;
    }

    @Override public AudioFormat getFormat(){ return stream.getFormat(); }

    @Override public ByteBuffer read(int size) throws IOException{
        var data = stream.read(size);
        if(!data.hasRemaining() && looping.getAsBoolean()){
            stream.close();
            try{ stream = reopen.get().join(); }
            catch(CompletionException failure){ throw new IOException("Unable to repeat audio stream", failure.getCause()); }
            data = stream.read(size);
        }
        return data;
    }

    @Override public void close() throws IOException{ stream.close(); }
}
