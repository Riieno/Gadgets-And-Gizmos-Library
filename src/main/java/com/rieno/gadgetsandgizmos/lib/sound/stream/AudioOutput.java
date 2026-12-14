package com.rieno.gadgetsandgizmos.lib.sound.stream;

// Calls run on the playback owner's thread. A false offer applies backpressure to every sink.
public interface AudioOutput extends AutoCloseable{
    default boolean available(){ return true; }
    boolean offer(AudioFrame frame);
    // Finish drains accepted audio; close cancels it immediately.
    default boolean finish(){ close(); return true; }
    @Override void close();
}
