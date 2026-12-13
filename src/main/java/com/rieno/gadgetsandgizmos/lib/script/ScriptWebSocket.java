package com.rieno.gadgetsandgizmos.lib.script;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

// Own one bounded WebSocket without running Lua or world operations on network threads
public final class ScriptWebSocket implements AutoCloseable, WebSocket.Listener{
    public record Request(String url, Map<String, String> headers, double timeout){
        public Request{
            headers = Map.copyOf(headers);
            if(!Double.isFinite(timeout) || timeout <= 0 || timeout > 60) throw new IllegalArgumentException("WebSocket timeout must be between 0 and 60 seconds");
        }
    }
    public record Event(byte[] message, boolean binary, String reason, int code){}
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private final ByteArrayOutputStream fragments = new ByteArrayOutputStream();
    private final int limit;
    private volatile WebSocket socket;
    private boolean closed;
    private int queuedBytes;
    private StringBuilder textFragment = new StringBuilder();

    private ScriptWebSocket(int limit){ this.limit = limit; }

    public static CompletionStage<ScriptWebSocket> open(Request req){
        return open(req, com.rieno.gadgetsandgizmos.lib.config.LuaNetworkConfig.policy());
    }
    public static CompletionStage<ScriptWebSocket> open(Request req, ScriptNetworkPolicy policy){
        return CompletableFuture.supplyAsync(() -> {
            try{ URI uri = URI.create(req.url()); policy.validate(uri, true); return uri; }
            catch(Exception ex){ throw new java.util.concurrent.CompletionException(ex); }
        }, ScriptHttp.EXECUTOR).thenCompose(uri -> {
            var listener = new ScriptWebSocket(policy.websocketMaxMessageBytes());
            var builder = CLIENT.newWebSocketBuilder().connectTimeout(Duration.ofMillis(Math.max(1, (long)(req.timeout() * 1000))));
            req.headers().forEach(builder::header);
            return builder.buildAsync(uri, listener).thenApply(socket -> { listener.socket = socket; return listener; });
        });
    }

    @Override public void onOpen(WebSocket socket){ this.socket = socket; socket.request(1); }
    @Override public synchronized CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last){
        if(closed) return null;
        textFragment.append(data);
        // Retain a trailing surrogate until the next fragment so UTF-8 byte counts stay exact.
        int length = textFragment.length();
        int end = !last && length > 0 && Character.isHighSurrogate(textFragment.charAt(length - 1)) ? length - 1 : length;
        byte[] bytes = textFragment.substring(0, end).getBytes(StandardCharsets.UTF_8);
        textFragment.delete(0, end);
        append(bytes, false, last); socket.request(1); return null;
    }
    @Override public synchronized CompletionStage<?> onBinary(WebSocket socket, ByteBuffer data, boolean last){
        if(closed) return null;
        if(data.remaining() > limit - fragments.size()){ finish("WebSocket message exceeds " + limit + " bytes", 1009); socket.abort(); return null; }
        byte[] bytes = new byte[data.remaining()]; data.get(bytes);
        append(bytes, true, last); socket.request(1); return null;
    }
    private void append(byte[] bytes, boolean binary, boolean last){
        if(bytes.length > limit - fragments.size()){
            finish("WebSocket message exceeds " + limit + " bytes", 1009); socket.abort(); return;
        }
        fragments.writeBytes(bytes);
        if(!last) return;
        byte[] message = fragments.toByteArray(); fragments.reset();
        if(events.size() >= 16 || queuedBytes + message.length > (long)limit * 4){
            finish("WebSocket receive queue is full", 1009); socket.abort(); return;
        }
        events.add(new Event(message, binary, null, 0)); queuedBytes += message.length;
    }
    @Override public synchronized CompletionStage<?> onClose(WebSocket socket, int code, String reason){ finish(reason, code); return null; }
    @Override public synchronized void onError(WebSocket socket, Throwable error){ finish(java.util.Objects.toString(error.getMessage(), "WebSocket connection failed"), 1006); }
    @Override public CompletionStage<?> onPing(WebSocket socket, ByteBuffer message){ socket.request(1); return socket.sendPong(message); }
    @Override public CompletionStage<?> onPong(WebSocket socket, ByteBuffer message){ socket.request(1); return null; }
    private void finish(String reason, int code){
        if(closed) return;
        closed = true; fragments.reset(); textFragment.setLength(0);
        events.add(new Event(null, false, reason, code));
    }
    public synchronized Event poll(){
        var event = events.poll();
        if(event != null && event.message() != null) queuedBytes -= event.message().length;
        return event;
    }
    public synchronized CompletionStage<Void> send(byte[] message, boolean binary){
        if(closed || socket == null) return CompletableFuture.failedFuture(new ScriptException("WebSocket is closed"));
        if(message.length > limit) return CompletableFuture.failedFuture(new ScriptException("WebSocket message exceeds " + limit + " bytes"));
        return (binary ? socket.sendBinary(ByteBuffer.wrap(message.clone()), true) : socket.sendText(new String(message, StandardCharsets.UTF_8), true)).thenApply(ignored -> null);
    }
    @Override public synchronized void close(){
        finish("", 1000);
        if(socket != null) socket.sendClose(1000, "").orTimeout(2, TimeUnit.SECONDS).whenComplete((res, error) -> { if(error != null) socket.abort(); });
    }
}
