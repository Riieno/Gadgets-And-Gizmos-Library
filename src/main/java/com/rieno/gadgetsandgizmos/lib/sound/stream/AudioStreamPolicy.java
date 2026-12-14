package com.rieno.gadgetsandgizmos.lib.sound.stream;

import com.rieno.gadgetsandgizmos.lib.script.ScriptNetworkPolicy;
import java.util.Objects;

// Bound each owner's decoding work independently of finite HTTP response limits.
public record AudioStreamPolicy(ScriptNetworkPolicy network, int maxStreams, int bufferMillis,
                                int connectTimeoutMillis, int readTimeoutMillis, int playlistLimitBytes){
    public static final AudioStreamPolicy DEFAULT = new AudioStreamPolicy(ScriptNetworkPolicy.DEFAULT, 8, 2000, 10000, 15000, 262144);
    public AudioStreamPolicy{
        Objects.requireNonNull(network, "network");
        if(maxStreams < 1 || maxStreams > 32) throw new IllegalArgumentException("Expected 1 to 32 streams");
        if(bufferMillis < 200 || bufferMillis > 5000) throw new IllegalArgumentException("Expected 200 to 5000 buffered milliseconds");
        if(connectTimeoutMillis < 100 || connectTimeoutMillis > 60000 || readTimeoutMillis < 100 || readTimeoutMillis > 60000)
            throw new IllegalArgumentException("Expected network timeouts from 100 to 60000 milliseconds");
        if(playlistLimitBytes < 1024 || playlistLimitBytes > 1048576) throw new IllegalArgumentException("Expected 1024 to 1048576 playlist bytes");
    }
}
