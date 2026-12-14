package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptMethods;
import com.rieno.gadgetsandgizmos.lib.script.StreamingAudioPeripheral;
import dan200.computercraft.api.lua.*;
import dan200.computercraft.api.peripheral.*;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPeripheral;
import java.util.Arrays;
import java.util.Set;

// Install as the speaker's peripheral capability, then tick/close with its owner.
public final class ComputerCraftStreamingPeripheral implements IDynamicPeripheral, AutoCloseable{
    private static final String[] NATIVE = {"playNote", "playSound", "playAudio", "stop"};
    private final SpeakerPeripheral speaker;
    private final StreamingAudioPeripheral streams;
    private final ScriptMethods bindings;
    private final String[] names;
    private final Set<IComputerAccess> attached = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public ComputerCraftStreamingPeripheral(SpeakerPeripheral speaker, StreamingAudioPeripheral streams){
        this.speaker = java.util.Objects.requireNonNull(speaker); this.streams = java.util.Objects.requireNonNull(streams);
        bindings = new ScriptMethods().bind(streams);
        names = java.util.stream.Stream.concat(Arrays.stream(NATIVE), bindings.names().stream().sorted()).toArray(String[]::new);
    }
    public SpeakerPeripheral speaker(){ return speaker; }
    @Override public String getType(){ return "speaker"; }
    @Override public Object getTarget(){ return speaker.getTarget(); }
    @Override public String[] getMethodNames(){ return names.clone(); }
    @Override public boolean equals(IPeripheral other){ return other instanceof ComputerCraftStreamingPeripheral value && speaker.equals(value.speaker); }
    @Override public void attach(IComputerAccess computer){ attached.add(computer); speaker.attach(computer); }
    @Override public void detach(IComputerAccess computer){ attached.remove(computer); speaker.detach(computer); }
    public void tick(){
        speaker.update();
        if(attached.isEmpty()) streams.stopStream();
        streams.tick();
    }
    @Override public void close(){ try{ streams.close(); }finally{ speaker.stop(); attached.clear(); } }
    @Override public MethodResult callMethod(IComputerAccess computer, ILuaContext context, int method, IArguments arguments) throws LuaException{
        String name = names[method];
        // Copy lazy Lua arguments before the game-thread dispatch.
        Object[] copy = arguments.getAll();
        return context.executeMainThreadTask(() -> {
            try{
                if(!attached.contains(computer)) throw new LuaException("Speaker was detached");
                var args = new ObjectArguments(copy);
                return switch(name){
                    case "playNote" -> new Object[]{speaker.playNote(context, args.getString(0), args.optDouble(1), args.optDouble(2))};
                    case "playSound" -> new Object[]{speaker.playSound(context, args.getString(0), args.optDouble(1), args.optDouble(2))};
                    case "playAudio" -> new Object[]{speaker.playAudio(context, new ObjectLuaTable(args.getTable(0)), args.optDouble(1))};
                    case "stop" -> { streams.stopStream(); speaker.stop(); yield new Object[0]; }
                    default -> bindings.call(name, Arrays.asList(copy));
                };
            }catch(Exception error){ throw new LuaException(error.getMessage() == null ? "Speaker is unavailable" : error.getMessage()); }
        });
    }
}
