package com.rieno.gadgetsandgizmos.lib.script;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

// Decorate the finished host, including native CC compatibility, before creating its script session.
public final class StreamingAudioHost implements ScriptHost{
    private final ScriptHost host;
    private final StreamingAudioLua audio;
    public StreamingAudioHost(ScriptHost host, StreamingAudioLua audio){ this.host = java.util.Objects.requireNonNull(host); this.audio = java.util.Objects.requireNonNull(audio); }
    @Override public CompletionStage<ScriptEnvironment> environment(){ return host.environment().thenApply(audio::extend); }
    @Override public List<ScriptDevice> devices(){ return host.devices(); }
    @Override public List<ScriptDevice> devices(Set<String> excluded){ return host.devices(excluded); }
    @Override public Object[] call(String name, String method, List<Object> args) throws Exception{ return host.call(name, method, args); }
    @Override public CompletionStage<Object[]> callAsync(String name, String method, List<Object> args){ return host.callAsync(name, method, args); }
    @Override public ScriptFileStorage fileStorage(){ return host.fileStorage(); }
    @Override public boolean nativePeripheral(String name){ return host.nativePeripheral(name); }
    @Override public void tick(){ host.tick(); audio.tick(); }
    @Override public Object[] pollEvent(){ return host.pollEvent(); }
    @Override public void reset(){ try{ audio.reset(); }finally{ host.reset(); } }
    @Override public long ticks(){ return host.ticks(); }
    @Override public long dayTicks(){ return host.dayTicks(); }
    @Override public double[] position(){ return host.position(); }
    @Override public void transmit(UUID session, int sender, Integer recipient, String protocol, Object data){ host.transmit(session, sender, recipient, protocol, data); }
    @Override public void output(String text){ host.output(text); }
    @Override public void terminal(String name, ScriptTerminal frame){ host.terminal(name, frame); }
    @Override public int[] terminalSize(String name){ return host.terminalSize(name); }
    @Override public String resource(String path){ return host.resource(path); }
    @Override public CompletionStage<ScriptHttp.Response> request(ScriptHttp.Request request){ return host.request(request); }
    @Override public CompletionStage<Void> checkUrl(String url){ return host.checkUrl(url); }
    @Override public CompletionStage<ScriptWebSocket> websocket(ScriptWebSocket.Request request){ return host.websocket(request); }
    @Override public void close(){ try{ audio.close(); }finally{ host.close(); } }
}
