package com.rieno.gadgetsandgizmos.lib.sound.stream;

import com.rieno.gadgetsandgizmos.lib.script.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class AudioStreamRegressionChecks{
    private static final AudioStreamPolicy LOCAL = new AudioStreamPolicy(new ScriptNetworkPolicy(true, 262144, 262144), 8, 400, 2000, 2000, 4096);
    private static String origin;
    private static final AtomicInteger requests = new AtomicInteger();
    public static void main(String[] args) throws Exception{
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newCachedThreadPool(); server.setExecutor(executor);
        server.createContext("/", exchange -> {
            requests.incrementAndGet(); String path = exchange.getRequestURI().getPath();
            byte[] body;
            if(path.equals("/redirect") || path.equals("/unsafe")){
                exchange.getResponseHeaders().set("Location", path.equals("/unsafe") ? "file:///C:/private.wav" : "/tone.wav");
                exchange.sendResponseHeaders(302, -1); exchange.close(); return;
            }
            if(path.equals("/live.mp3")){
                exchange.sendResponseHeaders(200, 0);
                try(var input = AudioStreamRegressionChecks.class.getResourceAsStream("/audio/live.mp3"); var out = exchange.getResponseBody()){
                    byte[] audio = input.readAllBytes();
                    for(int i = 0; i < 10000; i++){
                        out.write(audio); out.flush();
                        try{ Thread.sleep(10); }catch(InterruptedException stopped){ break; }
                    }
                }catch(java.io.IOException stopped){} return;
            }
            if(path.equals("/station.m3u")) body = "#EXTM3U\n#EXTINF:-1,Station\ntone.mp3\n".getBytes(StandardCharsets.UTF_8);
            else if(path.equals("/station.pls")) body = "[playlist]\nFile1=tone.ogg\nTitle1=Station\nNumberOfEntries=1\n".getBytes(StandardCharsets.UTF_8);
            else if(path.equals("/loop.m3u")) body = "#EXTM3U\nloop.m3u\n".getBytes(StandardCharsets.UTF_8);
            else if(path.equals("/large.m3u")) body = ("#EXTM3U\n" + "#padding\n".repeat(1000)).getBytes(StandardCharsets.UTF_8);
            else if(path.equals("/hls.m3u8")) body = "#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nsegment.ts\n".getBytes(StandardCharsets.UTF_8);
            else{
                try(var input = AudioStreamRegressionChecks.class.getResourceAsStream("/audio" + path)){
                    if(input == null){ exchange.sendResponseHeaders(404, -1); exchange.close(); return; }
                    body = input.readAllBytes();
                }
            }
            String range = exchange.getRequestHeaders().getFirst("Range");
            int offset = range == null ? 0 : Integer.parseInt(range.substring("bytes=".length()).split("-", -1)[0]);
            exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
            if(offset >= body.length){ exchange.sendResponseHeaders(416, -1); exchange.close(); return; }
            if(range != null) exchange.getResponseHeaders().set("Content-Range", "bytes " + offset + "-" + (body.length - 1) + "/" + body.length);
            exchange.sendResponseHeaders(range == null ? 200 : 206, body.length - offset);
            try(var out = exchange.getResponseBody()){ out.write(body, offset, body.length - offset); }
        });
        server.start(); origin = "http://127.0.0.1:" + server.getAddress().getPort();
        try{
            formats(); live(); permissions(); ownership(); buffers(); playback(); lua(); luaSession(); peripheral();
            ComputerCraftAudioRegressionChecks.run(LOCAL); wire();
            System.out.println("Audio stream regression checks passed");
        }finally{ server.stop(0); executor.shutdownNow(); }
    }
    private static void formats() throws Exception{
        try(var audio = AudioStreams.create(LOCAL)){
            for(String path : List.of("tone.wav", "tone.mp3", "tone.ogg", "opus.ogg", "chained.ogg", "tone.flac", "tone.aac", "tone.m4a", "tone.webm", "station.m3u", "station.pls", "redirect")){
                try(var stream = audio.open(origin + "/" + path).get(10, TimeUnit.SECONDS)){
                    int frames = drain(stream); System.out.println(path + ": " + frames + " frames");
                    int expected = path.equals("chained.ogg") ? 40 : 20;
                    require(Math.abs(frames - expected) <= 4, path + " has the expected decoded duration: " + frames);
                    require(stream.status().state() == AudioStream.State.ENDED, path + " reaches EOF");
                }
                System.out.println("Decoded " + path);
            }
            for(String path : List.of("loop.m3u", "large.m3u", "hls.m3u8", "unsafe", "missing.wav")){
                failure(audio.open(origin + "/" + path));
                require(audio.size() == 0, "Failed loads release capacity: " + path);
            }
        }
    }
    private static void live() throws Exception{
        try(var audio = AudioStreams.create(LOCAL); var stream = audio.open(origin + "/live.mp3").get(10, TimeUnit.SECONDS)){
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5); int frames = 0;
            while(frames < 50 && System.nanoTime() < deadline){
                if(stream.poll() != null) frames++; else Thread.sleep(10);
            }
            require(frames == 50, "An open-ended HTTP body produces audio without waiting for EOF");
            require(stream.status().state() != AudioStream.State.ENDED, "A live stream remains open");
        }
    }
    private static int drain(AudioStream stream) throws Exception{
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10); int frames = 0; boolean audible = false;
        while(System.nanoTime() < deadline){
            AudioFrame frame = stream.poll();
            if(frame != null){
                frames++;
                for(int sample : frame.speakerSamples()) if(sample != 0) audible = true;
            }else{
                var status = stream.status();
                if(status.state() == AudioStream.State.FAILED) throw new AssertionError(status.error());
                if(status.state() == AudioStream.State.ENDED){ require(audible, "Decoded PCM is audible"); return frames; }
                Thread.sleep(10);
            }
        }
        throw new AssertionError("Decoder did not finish: " + stream.status());
    }
    private static void permissions() throws Exception{
        int before = requests.get();
        try(var audio = AudioStreams.create(AudioStreamPolicy.DEFAULT)){
            failure(audio.open(origin + "/tone.wav"));
            failure(audio.open("file:///private.wav"));
            failure(audio.open("http://user:password@example.org/tone.wav"));
            require(requests.get() == before, "Disallowed URLs never reach HTTP");
        }
    }
    private static void wire(){
        var dimension = net.minecraft.resources.ResourceLocation.withDefaultNamespace("overworld");
        var id = java.util.UUID.randomUUID(); var scope = java.util.UUID.randomUUID();
        byte[] pcm = new byte[AudioFrame.BYTES]; pcm[1] = 42;
        var value = new com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload(id, dimension, scope,
                new net.minecraft.world.phys.Vec3(1, 2, 3), new net.minecraft.world.phys.Vec3(4, 5, 6), 1, 123,
                com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload.Action.DATA, pcm);
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY);
        try{
            var codec = com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload.STREAM_CODEC;
            codec.encode(buffer, value); var decoded = codec.decode(buffer);
            require(decoded.id().equals(id) && decoded.scope().equals(scope) && decoded.sequence() == 123, "Stream packet preserves playback identity and sequence");
            require(decoded.local().equals(value.local()) && decoded.world().equals(value.world()), "Stream packet preserves moving-source coordinates");
            require(java.util.Arrays.equals(decoded.pcm(), pcm), "Stream packet preserves complete PCM samples");
            pcm[1] = 0; require(value.pcm()[1] == 42, "Stream packets retain immutable PCM");
            try{
                new com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload(id, dimension, null,
                        value.local(), value.world(), 1, 0, value.action(), new byte[9602]);
                throw new AssertionError("Oversized PCM packet accepted");
            }catch(IllegalArgumentException expected){}
        }finally{ buffer.release(); }
    }
    private static void ownership() throws Exception{
        var gate = new CountDownLatch(1); var opened = new CountDownLatch(1); var sourceClosed = new CountDownLatch(1);
        AudioDecoder decoder = new AudioDecoder(){
            public Source open(URI uri) throws Exception{
                opened.countDown(); gate.await();
                return new FakeSource(1){ @Override public void close(){ sourceClosed.countDown(); } };
            }
            public void close(){ gate.countDown(); }
        };
        var audio = new AudioStreams(new AudioStreamPolicy(LOCAL.network(), 1, 400, 1000, 1000, 4096), decoder);
        var future = audio.open(origin + "/tone.wav"); opened.await(2, TimeUnit.SECONDS);
        failure(audio.open(origin + "/tone.wav"));
        future.cancel(true); gate.countDown();
        require(sourceClosed.await(2, TimeUnit.SECONDS), "Cancellation closes a late decoder result");
        audio.close(); failure(audio.open(origin + "/tone.wav"));
    }
    private static void buffers(){
        byte[] pcm = new byte[AudioFrame.BYTES]; pcm[1] = (byte)-128; pcm[3] = 127;
        var frame = new AudioFrame(pcm); pcm[1] = 0;
        require(frame.speakerSamples().get(0) == -128 && frame.speakerSamples().get(1) == 127, "Signed 8-bit CC conversion");
        byte[] copy = frame.pcm(); copy[1] = 0; require(frame.pcm()[1] == (byte)-128, "Frame bytes are immutable");
        try(var buffer = new PcmStreamBuffer(1)){
            require(buffer.offer(frame.pcm()), "Buffer accepts one frame"); require(!buffer.offer(frame.pcm()), "Buffer is bounded");
            require(buffer.read(AudioFrame.BYTES)[1] == (byte)-128, "PCM byte order survives transport");
            require(buffer.read(100) != null, "Starvation is silence, not EOF");
            require(buffer.offer(frame.pcm()), "Buffer recovers after starvation"); buffer.finish();
            require(buffer.read(AudioFrame.BYTES * 2).length == AudioFrame.BYTES, "EOF drains exactly the final frame");
            require(buffer.read(100) == null, "EOF terminates after draining");
        }
    }
    private static void playback(){
        var source = new FakeSource(3);
        var stream = new AudioStream(source, () -> {});
        var first = new FakeOutput(); var second = new FakeOutput(); second.full = true;
        try(var playback = new AudioPlayback(stream, List.of(first, second))){
            playback.tick(0); require(first.frames == 1 && second.frames == 0, "One full output pauses fanout");
            playback.tick(50000000); require(first.frames == 1, "Accepted outputs are never duplicated during retry");
            second.full = false;
            playback.tick(100000000); playback.tick(150000000);
            require(first.frames == 3 && second.frames == 3, "All outputs receive exactly the same frames");
            require(playback.closed(), "Natural EOF closes the decoder");
            require(first.finished && second.finished, "Natural EOF drains outputs");
        }
        require(source.closed, "Playback owns decoder cleanup");
        var blocked = new FakeOutput(); blocked.available = false;
        var other = new FakeSource(2);
        try(var playback = new AudioPlayback(new AudioStream(other, () -> {}), List.of(blocked))){
            playback.tick(0); require(playback.closed() && other.closed, "Unload closes playback immediately");
        }
        var draining = new FakeOutput(){ int tries; @Override public boolean finish(){ return ++tries > 1 && super.finish(); } };
        try(var playback = new AudioPlayback(new AudioStream(new FakeSource(0), () -> {}), List.of(draining))){
            playback.tick(0); require(!playback.closed(), "EOF honors drain backpressure");
            playback.tick(50000000); require(playback.closed(), "EOF retries the pending drain");
        }
    }
    private static void lua() throws Exception{
        var owner = Executors.newSingleThreadExecutor();
        var audio = AudioStreams.create(LOCAL);
        var bridge = new StreamingAudioLua(audio, owner, (name, volume) -> name.equals("speaker") ? new FakeOutput() : null);
        @SuppressWarnings("unchecked") var functions = (Map<String, Object>)bridge.environment().globals().get("audio");
        try{
            String id = (String)invoke(functions, "getStream", origin + "/tone.wav")[0];
            var status = (Map<?, ?>)invoke(functions, "status", id)[0]; require(status.containsKey("duration"), "Lua exposes decoded metadata");
            Object samples = null;
            for(int i = 0; i < 100 && !(samples instanceof List<?>); i++){
                samples = invoke(functions, "read", id)[0]; if(samples == Boolean.FALSE) Thread.sleep(10);
            }
            require(samples instanceof List<?> list && list.size() == 960, "Lua reads bounded CC-compatible samples");
            invoke(functions, "play", id, "speaker");
            failure(((ScriptCallable)functions.get("read")).invoke(List.of(id)).toCompletableFuture());
            invoke(functions, "stop", id);
            failure(((ScriptCallable)functions.get("status")).invoke(List.of(id)).toCompletableFuture());
            owner.submit(bridge::reset).get(); require(audio.size() == 0, "Session reset releases streams");
            var wrapped = new StreamingAudioHost(new ScriptHost(){ @Override public long ticks(){ return 42; } }, bridge);
            require(wrapped.ticks() == 42, "Host decoration delegates existing APIs");
            require(wrapped.environment().toCompletableFuture().get().modules().containsKey("gadgetsngizmos.audio"), "Host decoration adds the audio module");
        }finally{ owner.submit(bridge::close).get(); owner.shutdownNow(); }
    }
    private static void peripheral() throws Exception{
        var output = new FakeOutput();
        try(var speaker = new StreamingAudioPeripheral(AudioStreams.create(LOCAL), volume -> output)){
            var methods = new ScriptMethods().bind(speaker);
            methods.call("playStream", List.of(origin + "/tone.mp3", 1.0));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while(output.frames == 0 && System.nanoTime() < deadline){ speaker.tick(); Thread.sleep(10); }
            require(output.frames > 0, "Peripheral playStream feeds its speaker output");
            methods.call("stopStream", List.of()); require(output.closed, "Peripheral stopStream releases its output");
        }
    }
    private static void luaSession() throws Exception{
        var actions = new ConcurrentLinkedQueue<Runnable>();
        var audio = AudioStreams.create(LOCAL);
        var bridge = new StreamingAudioLua(audio, actions::add, (name, volume) -> new FakeOutput());
        var host = new StreamingAudioHost(new ScriptHost(){}, bridge);
        var id = java.util.UUID.randomUUID();
        String source = "local audio = require('gadgetsngizmos.audio')\n"
                + "local id = audio.open('" + origin + "/tone.wav')\n"
                + "local frame\nrepeat frame = audio.read(id); if frame == false then sleep(0.01) end until frame ~= false\n"
                + "outputs.samples = #frame\noutputs.title = audio.status(id).title\naudio.close(id)\n";
        try(var session = new LuaJScriptSession(id, host)){
            session.submit(new ScriptRequest(id, 1, source, Map.of(), Map.of("samples", "number", "title", "string")));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10); boolean completed = false;
            while(System.nanoTime() < deadline && !completed){
                Runnable action; while((action = actions.poll()) != null) action.run();
                session.tick();
                ScriptResult result;
                while((result = session.poll()) != null){
                    require(result.valid(), "Actual Lua session: " + result.error());
                    if(result.outputs().containsKey("samples")){
                        require(result.outputs().get("samples").asNumber() == 960, "Lua receives an ordinary numeric sample table"); completed = true;
                    }
                }
                Thread.sleep(10);
            }
            require(completed, "Actual Lua session completes asynchronous audio calls");
        }
        require(audio.size() == 0, "Closing an actual session closes its audio service");
    }
    private static Object[] invoke(Map<String, Object> calls, String name, Object... args) throws Exception{
        return ((ScriptCallable)calls.get(name)).invoke(List.of(args)).toCompletableFuture().get(10, TimeUnit.SECONDS);
    }
    private static void failure(CompletableFuture<?> future) throws Exception{
        try{ future.get(10, TimeUnit.SECONDS); throw new AssertionError("Expected request failure"); }
        catch(ExecutionException | CancellationException expected){}
    }
    private static class FakeSource implements AudioDecoder.Source{
        int remaining; boolean closed;
        FakeSource(int frames){ remaining = frames; }
        public AudioStream.Info info(){ return new AudioStream.Info("Tone", "http://example.org/tone", 60, false); }
        public AudioFrame poll(){ return remaining-- > 0 ? new AudioFrame(new byte[AudioFrame.BYTES]) : null; }
        public boolean ended(){ return remaining <= 0; }
        public String error(){ return null; }
        public void close(){ closed = true; }
    }
    private static class FakeOutput implements AudioOutput{
        int frames; boolean full, closed, finished, available = true;
        public boolean offer(AudioFrame frame){ if(full) return false; frames++; return true; }
        public boolean available(){ return available; }
        public boolean finish(){ finished = true; return true; }
        public void close(){ closed = true; }
    }
    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
