package com.rieno.gadgetsandgizmos.lib.sound.stream;

import com.rieno.gadgetsandgizmos.lib.compat.computercraft.ComputerCraftAudioOutput;
import com.rieno.gadgetsandgizmos.lib.compat.computercraft.ComputerCraftStreamingPeripheral;
import com.rieno.gadgetsandgizmos.lib.script.StreamingAudioPeripheral;
import dan200.computercraft.api.lua.*;
import dan200.computercraft.api.peripheral.*;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPeripheral;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPosition;
import net.minecraft.server.level.ServerLevel;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.Arrays;
import java.util.Map;

final class ComputerCraftAudioRegressionChecks{
    private ComputerCraftAudioRegressionChecks(){}
    static void run(AudioStreamPolicy policy) throws Exception{
        var speaker = new Speaker();
        ILuaContext context = new ILuaContext(){
            public long issueMainThreadTask(LuaTask task){ return 1; }
            @Override public MethodResult executeMainThreadTask(LuaTask task) throws LuaException{ return MethodResult.of(task.execute()); }
        };
        var frame = new AudioFrame(new byte[AudioFrame.BYTES]);
        try(var output = new ComputerCraftAudioOutput(speaker, context, () -> true, 1)){
            for(int i = 0; i < 5; i++) require(output.offer(frame), "CC accepts the initial batch");
            for(int i = 0; i < 4; i++) require(output.offer(frame), "CC retains a bounded following batch");
            require(!output.offer(frame), "Native CC buffering applies backpressure to the next full batch");
            require(!output.finish(), "The final CC batch waits for native capacity");
            require(!output.offer(frame), "Retrying native backpressure keeps the same pending batch");
        }
        var calls = new java.util.ArrayList<String>();
        IComputerAccess computer = (IComputerAccess)Proxy.newProxyInstance(IComputerAccess.class.getClassLoader(), new Class<?>[]{IComputerAccess.class}, (proxy, method, args) -> {
            return switch(method.getName()){
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "getAttachmentName" -> "left";
                case "queueEvent" -> { calls.add((String)args[0]); yield null; }
                case "getID" -> 1;
                default -> null;
            };
        });
        var audio = new AudioStreams(policy, new AudioDecoder(){
            public Source open(URI uri){ throw new UnsupportedOperationException(); }
            public void close(){}
        });
        try(var peripheral = new ComputerCraftStreamingPeripheral(new Speaker(), new StreamingAudioPeripheral(audio, volume -> null))){
            peripheral.attach(computer);
            var methods = Arrays.asList(peripheral.getMethodNames());
            require(methods.containsAll(Arrays.asList("playNote", "playSound", "playAudio", "stop", "playStream", "stopStream", "getStreamStatus")), "CC wrapper preserves native and URL methods");
            var result = peripheral.callMethod(computer, context, methods.indexOf("getStreamStatus"), new ObjectArguments());
            require(((Map<?, ?>)result.getResult()[0]).get("state").equals("idle"), "CC wrapper calls the shared binding");
            peripheral.detach(computer);
            try{
                peripheral.callMethod(computer, context, methods.indexOf("getStreamStatus"), new ObjectArguments());
                throw new AssertionError("Detached peripheral accepted a world call");
            }catch(LuaException expected){}
        }
        System.out.println("Native CC speaker adapter checks passed");
    }
    private static final class Speaker extends SpeakerPeripheral{
        @Override protected ServerLevel getLevel(){ return null; }
        @Override protected SpeakerPosition getPosition(){ return null; }
        @Override public boolean equals(IPeripheral other){ return this == other; }
        @Override public void update(){}
    }
    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
