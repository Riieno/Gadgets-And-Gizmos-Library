package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.net.URI;

// Decoder implementations own their network clients and workers. No game objects cross this boundary.
public interface AudioDecoder extends AutoCloseable{
    Source open(URI uri) throws Exception;
    @Override void close();

    interface Source extends AutoCloseable{
        AudioStream.Info info();
        // Never block the caller; null means buffering or end of input.
        AudioFrame poll();
        boolean ended();
        String error();
        @Override void close();
    }
}
