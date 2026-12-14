package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.sound.stream.AudioFrame;
import com.rieno.gadgetsandgizmos.lib.sound.stream.AudioOutput;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.ObjectLuaTable;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPeripheral;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.function.BooleanSupplier;

// Keep CC's DFPWM transport, speaker_audio_empty events and native buffer limits.
public final class ComputerCraftAudioOutput implements AudioOutput{
    private final SpeakerPeripheral speaker;
    private final ILuaContext context;
    private final BooleanSupplier loaded;
    private final double volume;
    private final java.util.List<Integer> buffered = new java.util.ArrayList<>();
    private boolean closed;
    public ComputerCraftAudioOutput(SpeakerPeripheral speaker, ILuaContext context, BooleanSupplier loaded, double volume){
        if(!Double.isFinite(volume) || volume < 0 || volume > 3) throw new IllegalArgumentException("Expected volume from 0 to 3");
        this.speaker = java.util.Objects.requireNonNull(speaker); this.context = java.util.Objects.requireNonNull(context);
        this.loaded = java.util.Objects.requireNonNull(loaded); this.volume = volume;
    }
    @Override public boolean available(){ return !closed && loaded.getAsBoolean(); }
    @Override public boolean offer(AudioFrame frame){
        if(!available()) return false;
        if(buffered.size() < AudioFrame.SAMPLES * 4){ buffered.addAll(frame.speakerSamples()); return true; }
        var candidate = new java.util.ArrayList<>(buffered); candidate.addAll(frame.speakerSamples());
        if(!send(candidate)) return false;
        buffered.clear(); return true;
    }
    private boolean send(java.util.List<Integer> frame){
        var samples = new LinkedHashMap<Object, Object>(); int index = 1;
        for(int sample : frame) samples.put((double)index++, sample);
        try{ return speaker.playAudio(context, new ObjectLuaTable(samples), Optional.of(volume)); }
        catch(LuaException error){ throw new IllegalStateException(error.getMessage(), error); }
    }
    @Override public boolean finish(){
        if(!buffered.isEmpty() && !send(buffered)) return false;
        buffered.clear(); return true;
    }
    @Override public void close(){ if(closed) return; closed = true; speaker.stop(); }
}
