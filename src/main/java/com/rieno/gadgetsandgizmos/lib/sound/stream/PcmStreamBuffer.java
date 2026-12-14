package com.rieno.gadgetsandgizmos.lib.sound.stream;

// A bounded ring shared by a network producer and the client sound thread.
public final class PcmStreamBuffer implements AutoCloseable{
    private final byte[] bytes;
    private int head, size;
    private boolean ended, closed;
    public PcmStreamBuffer(int frames){
        if(frames < 1 || frames > 250) throw new IllegalArgumentException("Expected 1 to 250 buffered frames");
        bytes = new byte[frames * AudioFrame.BYTES];
    }
    public synchronized int available(){ return size; }
    public synchronized boolean offer(byte[] pcm){
        if(pcm.length % 2 != 0) throw new IllegalArgumentException("Expected complete PCM samples");
        if(ended || closed || pcm.length > bytes.length - size) return false;
        for(byte value : pcm){ bytes[(head + size) % bytes.length] = value; size++; }
        return true;
    }
    // Short reads keep OpenAL's queued buffers small. Temporary starvation produces silence, never EOF.
    public synchronized byte[] read(int requested){
        if(requested < 2) throw new IllegalArgumentException("Expected at least one PCM sample");
        if(closed || ended && size == 0) return null;
        int count = Math.min(requested / 2 * 2, AudioFrame.BYTES * 2);
        int copied = Math.min(size, count);
        byte[] result = new byte[ended ? copied : count];
        for(int i = 0; i < copied; i++){ result[i] = bytes[head]; head = (head + 1) % bytes.length; }
        size -= copied;
        return result;
    }
    public synchronized void finish(){ ended = true; }
    @Override public synchronized void close(){ closed = true; size = 0; }
}
