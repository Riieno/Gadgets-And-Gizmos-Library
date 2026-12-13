package com.rieno.gadgetsandgizmos.lib.script;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Fetch bounded HTTP responses off the game thread using the server's network policy
public final class ScriptHttp{
    public record Request(String url, String method, String body, Map<String, String> headers, byte[] bytes, boolean redirect, double timeout){
        public Request(String url, String method, String body, Map<String, String> headers){ this(url, method, body, headers, null, true, 10); }
        public Request{
            headers = Map.copyOf(headers); bytes = bytes == null ? null : bytes.clone();
            if(!Double.isFinite(timeout) || timeout <= 0 || timeout > 60) throw new IllegalArgumentException("HTTP timeout must be between 0 and 60 seconds");
        }
        @Override public byte[] bytes(){ return bytes == null ? null : bytes.clone(); }
    }
    public record Response(int code, String body, Map<String, String> headers, byte[] bytes){
        public Response(int code, String body, Map<String, String> headers){ this(code, body, headers, body.getBytes(StandardCharsets.UTF_8)); }
        public Response{ headers = Map.copyOf(headers); bytes = bytes.clone(); }
        @Override public byte[] bytes(){ return bytes.clone(); }
    }
    static final ExecutorService EXECUTOR = new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), task -> { Thread thread = new Thread(task, "G&G Lua HTTP"); thread.setDaemon(true); return thread; });
    // Plain HTTP APIs must not receive Java's automatic cleartext HTTP/2 upgrade handshake
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    private ScriptHttp(){}

    public static CompletionStage<Response> request(Request req){
        return request(req, com.rieno.gadgetsandgizmos.lib.config.LuaNetworkConfig.policy());
    }

    public static CompletionStage<Response> request(Request req, ScriptNetworkPolicy policy){
        return CompletableFuture.supplyAsync(() -> {
            try{
                byte[] body = req.bytes() != null ? req.bytes() : req.body() == null ? null : req.body().getBytes(StandardCharsets.UTF_8);
                if(body != null && body.length > policy.httpMaxTransferBytes()) throw new IllegalArgumentException("HTTP request exceeds " + policy.httpMaxTransferBytes() + " bytes");
                URI uri = URI.create(req.url());
                for(int redirect = 0; redirect <= 5; redirect++){
                    policy.validate(uri, false);
                    var request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(Math.max(1, (long)(req.timeout() * 1000))));
                    req.headers().forEach(request::header);
                    request.method(req.method(), body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
                    var response = CLIENT.send(request.build(), info -> new Body(policy.httpMaxTransferBytes()));
                    if(req.redirect() && response.statusCode() >= 300 && response.statusCode() < 400 && response.headers().firstValue("location").isPresent()){
                        uri = uri.resolve(response.headers().firstValue("location").orElseThrow()); continue;
                    }
                    byte[] bytes = response.body();
                    Map<String, String> headers = new java.util.LinkedHashMap<>();
                    response.headers().map().forEach((key, vals) -> headers.put(key, String.join(", ", vals)));
                    return new Response(response.statusCode(), new String(bytes, StandardCharsets.UTF_8), headers, bytes);
                }
                throw new IllegalArgumentException("Too many HTTP redirects");
            }catch(Exception ex){ throw new CompletionException(ex); }
        }, EXECUTOR);
    }

    public static CompletionStage<Void> checkUrl(String url){
        return checkUrl(url, com.rieno.gadgetsandgizmos.lib.config.LuaNetworkConfig.policy());
    }
    public static CompletionStage<Void> checkUrl(String url, ScriptNetworkPolicy policy){
        return CompletableFuture.runAsync(() -> {
            try{ policy.validate(URI.create(url), false); }
            catch(Exception ex){ throw new CompletionException(ex); }
        }, EXECUTOR);
    }

    // Limit the body while it arrives so oversized or stalled responses do not retain a worker
    private static final class Body implements HttpResponse.BodySubscriber<byte[]>{
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
        private final int limit;
        private java.util.concurrent.Flow.Subscription subscription;
        private Body(int limit){ this.limit = limit; }
        @Override public CompletionStage<byte[]> getBody(){ return result; }
        @Override public void onSubscribe(java.util.concurrent.Flow.Subscription subscription){ this.subscription = subscription; subscription.request(1); }
        @Override public void onNext(java.util.List<java.nio.ByteBuffer> buffers){
            for(var buffer : buffers){
                if(data.size() + buffer.remaining() > limit){
                    subscription.cancel(); result.completeExceptionally(new ScriptException("HTTP response exceeds " + limit + " bytes")); return;
                }
                byte[] bytes = new byte[buffer.remaining()]; buffer.get(bytes); data.writeBytes(bytes);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error){ result.completeExceptionally(error); }
        @Override public void onComplete(){ result.complete(data.toByteArray()); }
    }
}
