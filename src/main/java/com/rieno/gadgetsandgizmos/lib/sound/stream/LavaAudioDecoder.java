package com.rieno.gadgetsandgizmos.lib.sound.stream;

import com.sedmelluq.discord.lavaplayer.container.*;
import com.sedmelluq.discord.lavaplayer.format.Pcm16AudioDataFormat;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayer;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.player.event.AudioEventAdapter;
import com.sedmelluq.discord.lavaplayer.source.http.HttpAudioSourceManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.tools.io.SeekableInputStream;
import com.sedmelluq.discord.lavaplayer.track.*;
import org.apache.http.client.protocol.HttpClientContext;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// Loaded only by AudioDecoderRuntime. Never expose Lavaplayer types in a public contract.
public final class LavaAudioDecoder implements AudioDecoder{
    private final DefaultAudioPlayerManager manager = new DefaultAudioPlayerManager();
    private final AudioStreamPolicy policy;
    private final HttpAudioSourceManager http;
    private final com.sedmelluq.discord.lavaplayer.tools.io.HttpInterfaceManager connections;
    private volatile boolean closed;

    public LavaAudioDecoder(AudioStreamPolicy policy){
        this.policy = policy;
        connections = new com.sedmelluq.discord.lavaplayer.tools.io.ThreadLocalHttpInterfaceManager(
                com.sedmelluq.discord.lavaplayer.tools.io.HttpClientTools.createSharedCookiesHttpBuilder()
                        .setRedirectStrategy(new com.sedmelluq.discord.lavaplayer.tools.io.HttpClientTools.NoRedirectsStrategy()),
                com.sedmelluq.discord.lavaplayer.tools.io.HttpClientTools.DEFAULT_REQUEST_CONFIG);
        // The backend's native codecs use a stereo pipeline. Downmix after resampling to retain duration across codecs.
        manager.getConfiguration().setOutputFormat(new Pcm16AudioDataFormat(2, AudioFrame.SAMPLE_RATE, AudioFrame.SAMPLES, false));
        manager.setFrameBufferDuration(policy.bufferMillis());
        manager.setItemLoaderThreadPoolSize(2);
        var probes = new ArrayList<MediaContainerProbe>();
        // Playlist probes must use the same limits and address checks as direct audio requests.
        probes.add(new PlaylistProbe(policy.playlistLimitBytes()));
        for(var container : MediaContainer.values())
            if(container != MediaContainer.M3U && container != MediaContainer.PLS && container != MediaContainer.PLAIN)
                probes.add(container == MediaContainer.OGG ? new ManagedOggProbe() : container.probe);
        http = new HttpAudioSourceManager(new MediaContainerRegistry(probes)){
            @Override public com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface getHttpInterface(){ return connections.getInterface(); }
            @Override public AudioItem loadItem(com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager owner, AudioReference reference){
                try{ policy.network().validate(URI.create(reference.identifier), false); }
                catch(Exception error){ throw new FriendlyException("Audio URL is unavailable", FriendlyException.Severity.COMMON, error); }
                return super.loadItem(owner, reference);
            }
        };
        connections.configureRequests(config -> org.apache.http.client.config.RequestConfig.copy(config)
                .setConnectTimeout(policy.connectTimeoutMillis()).setConnectionRequestTimeout(policy.connectTimeoutMillis())
                .setSocketTimeout(policy.readTimeoutMillis()).build());
        connections.configureBuilder(builder -> builder
                .setMaxConnTotal(policy.maxStreams() * 2).setMaxConnPerRoute(policy.maxStreams())
                .setDnsResolver(host -> {
                    InetAddress[] addresses = InetAddress.getAllByName(host);
                    for(var address : addresses) validateAddress(address);
                    return addresses;
                })
                .addInterceptorFirst((org.apache.http.HttpRequestInterceptor)(request, context) -> {
                    var host = HttpClientContext.adapt(context).getTargetHost();
                    policy.network().validate(URI.create(host.toURI()).resolve(request.getRequestLine().getUri()), false);
                    // Ask Icecast/Shoutcast for an uninterrupted audio body without interleaved ICY metadata.
                    request.setHeader("Icy-MetaData", "0");
                }));
        manager.registerSourceManager(http);
    }
    private void validateAddress(InetAddress address) throws java.net.UnknownHostException{
        byte[] bytes = address.getAddress();
        if(address.isAnyLocalAddress() || address.isMulticastAddress() || !policy.network().allowLocalConnections()
                && (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || bytes.length == 16 && (bytes[0] & 0xFE) == 0xFC))
            throw new java.net.UnknownHostException("Audio address is disallowed by the network policy");
    }
    @Override public Source open(URI uri) throws Exception{
        if(closed) throw new IllegalStateException("Audio decoder is closed");
        AudioItem item = manager.loadItemSync(new AudioReference(uri.toString(), null));
        if(!(item instanceof AudioTrack track)) throw new IOException("No supported audio at this URL");
        if(closed) throw new IllegalStateException("Audio decoder is closed");
        AudioPlayer player = manager.createPlayer();
        var source = new DecodedSource(player, track);
        player.addListener(source);
        try{ player.playTrack(track); return source; }
        catch(RuntimeException | LinkageError error){ player.destroy(); throw error; }
    }
    @Override public void close(){
        if(closed) return; closed = true;
        manager.shutdown();
        // HttpAudioSourceManager.shutdown does not close a connection manager.
        try{ connections.close(); }catch(IOException | RuntimeException ignored){}
    }
    private static final class DecodedSource extends AudioEventAdapter implements Source{
        private final AudioPlayer player;
        private final AudioStream.Info info;
        private volatile boolean ended, closed;
        private volatile String error;
        DecodedSource(AudioPlayer player, AudioTrack track){
            this.player = player;
            var data = track.getInfo();
            info = new AudioStream.Info(data.title == null ? "" : data.title, data.uri, data.isStream ? -1 : data.length, data.isStream);
        }
        @Override public AudioStream.Info info(){ return info; }
        @Override public AudioFrame poll(){
            if(closed) return null;
            var frame = player.provide();
            if(frame == null) return null;
            byte[] stereo = frame.getData();
            if(stereo.length != AudioFrame.BYTES * 2) throw new IllegalStateException("Decoder returned an incomplete stereo frame");
            byte[] mono = new byte[AudioFrame.BYTES];
            for(int input = 0, output = 0; input < stereo.length; input += 4, output += 2){
                short left = (short)((stereo[input] & 255) | stereo[input + 1] << 8);
                short right = (short)((stereo[input + 2] & 255) | stereo[input + 3] << 8);
                int sample = (left + right) / 2;
                mono[output] = (byte)sample; mono[output + 1] = (byte)(sample >> 8);
            }
            return new AudioFrame(mono);
        }
        @Override public boolean ended(){ return ended; }
        @Override public String error(){ return error; }
        @Override public void onTrackEnd(AudioPlayer player, AudioTrack track, AudioTrackEndReason reason){ ended = true; }
        @Override public void onTrackException(AudioPlayer player, AudioTrack track, FriendlyException exception){
            error = exception.getMessage(); ended = true;
        }
        @Override public void onTrackStuck(AudioPlayer player, AudioTrack track, long threshold){ error = "Audio decoder stopped producing frames"; }
        @Override public void close(){ closed = true; player.destroy(); }
    }
    private static final class PlaylistProbe implements MediaContainerProbe{
        private final int limit;
        PlaylistProbe(int limit){ this.limit = limit; }
        @Override public String getName(){ return "bounded-playlist"; }
        @Override public boolean matchesHints(MediaContainerHints hints){ return false; }
        @Override public MediaContainerDetectionResult probe(AudioReference reference, SeekableInputStream input) throws IOException{
            long start = input.getPosition();
            byte[] prefix = input.readNBytes(16); input.seek(start);
            String text = new String(prefix, StandardCharsets.UTF_8).stripLeading().replace("\uFEFF", "");
            boolean pls = text.toLowerCase(java.util.Locale.ROOT).startsWith("[playlist]");
            boolean m3u = text.startsWith("#EXTM3U") || text.startsWith("#EXTINF") || text.startsWith("http://") || text.startsWith("https://");
            String path = URI.create(reference.identifier).getPath().toLowerCase(java.util.Locale.ROOT);
            if(!pls && !m3u && !path.endsWith(".m3u") && !path.endsWith(".m3u8") && !path.endsWith(".pls")) return null;
            byte[] bytes = input.readNBytes(limit + 1);
            if(bytes.length > limit) return MediaContainerDetectionResult.unsupportedFormat(this, "Audio playlist exceeds " + limit + " bytes");
            List<String> lines = Arrays.asList(new String(bytes, StandardCharsets.UTF_8).replace("\uFEFF", "").split("\\R"));
            if(lines.stream().anyMatch(line -> line.stripLeading().startsWith("#EXT-X-")))
                return MediaContainerDetectionResult.unsupportedFormat(this, "Segmented HLS playlists are not supported; supply a direct audio stream or an M3U/PLS station playlist");
            for(String line : lines){
                String value = line.strip();
                if(pls){
                    if(!value.matches("(?i)File[0-9]+=.+")) continue;
                    value = value.substring(value.indexOf('=') + 1).strip();
                }else if(value.isEmpty() || value.startsWith("#")) continue;
                URI next = URI.create(reference.identifier).resolve(value);
                return MediaContainerDetectionResult.refer(this, new AudioReference(next.toString(), null));
            }
            return MediaContainerDetectionResult.unsupportedFormat(this, "The audio playlist contains no stream URLs");
        }
        @Override public AudioTrack createTrack(String parameters, AudioTrackInfo info, SeekableInputStream input){ throw new UnsupportedOperationException(); }
    }
    // The upstream OGG track leaves native handlers for finalization. Close every chained handler explicitly.
    private static final class ManagedOggProbe implements MediaContainerProbe{
        @Override public String getName(){ return MediaContainer.OGG.probe.getName(); }
        @Override public boolean matchesHints(MediaContainerHints hints){ return MediaContainer.OGG.probe.matchesHints(hints); }
        @Override public MediaContainerDetectionResult probe(AudioReference reference, SeekableInputStream input) throws IOException{
            var result = MediaContainer.OGG.probe.probe(reference, input);
            return result != null && result.isSupportedFile()
                    ? MediaContainerDetectionResult.supportedFormat(this, result.getContainerDescriptor().parameters, result.getTrackInfo()) : result;
        }
        @Override public AudioTrack createTrack(String parameters, AudioTrackInfo info, SeekableInputStream input){
            return new BaseAudioTrack(info){
                @Override public void process(com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor executor) throws Exception{
                    var packets = new com.sedmelluq.discord.lavaplayer.container.ogg.OggPacketInputStream(input, false);
                    for(var blueprint = com.sedmelluq.discord.lavaplayer.container.ogg.OggTrackLoader.loadTrackBlueprint(packets);
                        blueprint != null; blueprint = com.sedmelluq.discord.lavaplayer.container.ogg.OggTrackLoader.loadTrackBlueprint(packets)){
                        try(var handler = blueprint.loadTrackHandler(packets)){
                            handler.initialise(executor.getProcessingContext(), 0, 0);
                            executor.executeProcessingLoop(handler::provideFrames, handler::seekToTimecode, false);
                        }
                    }
                    executor.waitOnEnd();
                }
            };
        }
    }
}
