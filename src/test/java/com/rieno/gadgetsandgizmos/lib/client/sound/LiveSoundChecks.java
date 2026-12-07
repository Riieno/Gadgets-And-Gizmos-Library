package com.rieno.gadgetsandgizmos.lib.client.sound;

import com.rieno.gadgetsandgizmos.lib.graph.GraphSoundPlayback;
import com.rieno.gadgetsandgizmos.lib.media.MediaPlaybackState;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

// Check execution ownership, live controls and streamed loop boundaries without an audio device
public final class LiveSoundChecks{
    private static int checks;

    public static void main(String[] args) throws Exception{
        var room = new AmbientSoundMix.Zone(new net.minecraft.world.phys.AABB(0,0,0,4,4,4),24,.35F);
        var listener = new net.minecraft.world.phys.Vec3(2,2,2);
        float singleRoom = AmbientSoundMix.volume(listener,java.util.List.of(room));
        check(singleRoom == .35F,"Room ambience is full strength inside its cluster bounds");
        check(AmbientSoundMix.volume(listener,java.util.Collections.nCopies(1000,room)) == singleRoom,
                "Nearby clusters cannot stack or amplify shared room ambience");
        float middle = AmbientSoundMix.volume(new net.minecraft.world.phys.Vec3(16,2,2),java.util.List.of(room));
        check(middle > 0 && middle < singleRoom,"Room ambience falls off smoothly outside the cluster");
        check(AmbientSoundMix.volume(new net.minecraft.world.phys.Vec3(28,2,2),java.util.List.of(room)) == 0,
                "Room ambience is silent beyond its configured range");
        var quiet = new AmbientSoundMix.Zone(room.bounds(),24,.1F);
        check(AmbientSoundMix.volume(listener,java.util.List.of(quiet,room,quiet)) == singleRoom,
                "The loudest eligible cluster wins regardless of ordering");
        var silent = new AmbientSoundMix.Zone(room.bounds(),24,0);
        check(AmbientSoundMix.volume(listener,java.util.List.of(silent)) == 0,"Suppressed clusters contribute no ambience");
        var fade = new SoundVolumeEnvelope();
        float firstStep = fade.update(1,.18F,.12F);
        check(firstStep > 0 && firstStep < 1,"Starting a loop fades in without jumping to full volume");
        for(int tick=0;tick<30;tick++) fade.update(1,.18F,.12F);
        float running = fade.volume();
        float releasing = fade.update(0,.18F,.12F);
        check(releasing > 0 && releasing < running,"Power loss retains an audible fading tail");
        float restarted = fade.update(1,.18F,.12F);
        check(restarted > releasing && restarted < 1,"Power returning during release resumes the same envelope");
        for(int tick=0;tick<100;tick++) fade.update(0,.18F,.12F);
        check(fade.volume() == 0,"A released loop reaches silence and can retire");
        check(fade.update(Float.NaN,.18F,.12F) == 0,"Invalid volume does not poison the envelope");
        var playback = new GraphSoundPlayback();
        var first = new GraphSoundPlayback.Settings("minecraft:music.menu", false, 0, 0, 0, 1, 1, false);
        var changed = new GraphSoundPlayback.Settings("minecraft:other", true, 10, 20, 30, .25F, 2, true);
        check(playback.update("node", changed) == null && playback.isEmpty(), "Passive controls cannot start audio");
        playback.start("node", first);
        check(playback.update("node", first) == null, "Unchanged controls produce no network update");
        var next = playback.update("node", changed);
        check(next.sound().equals(first.sound()) && next.world() && next.x() == 10 && next.y() == 20 && next.z() == 30,
                "Position changes retain the execution-selected sound");
        check(next.volume() == .25F && next.pitch() == 2 && next.loop(), "All playback controls update together");
        check(playback.update("node", changed) == null, "Repeated controls remain quiet");
        check(playback.stop("node") && playback.update("node", changed) == null, "Stop disarms passive updates");
        var invalid = new GraphSoundPlayback.Settings(null, false, Double.NaN, 0, Double.POSITIVE_INFINITY, Float.NaN, -2, false);
        check(invalid.sound().isEmpty() && invalid.x() == 0 && invalid.z() == 0 && invalid.volume() == 1 && invalid.pitch() == .01F,
                "Invalid control numbers cannot reach the audio engine");

        boolean[] loop = {false};
        int[] opens = {0}, closes = {0};
        var stream = new LiveLoopingAudioStream(new Sample(closes), () -> {
            opens[0]++;
            return CompletableFuture.completedFuture(new Sample(closes));
        }, () -> loop[0]);
        check(stream.read(2).remaining() == 2, "The original stream begins normally");
        loop[0] = true;
        check(stream.read(2).remaining() == 2 && opens[0] == 1 && closes[0] == 1,
                "Enabling loop repeats a stream that originally started as a one-shot");
        loop[0] = false;
        check(!stream.read(2).hasRemaining() && opens[0] == 1, "Disabling loop lets the current iteration end");
        stream.close();
        check(closes[0] == 2, "Every decoder closes exactly once");
        mediaSourceChecks();
        System.out.println("Live sound checks passed: " + checks + " assertions");
    }

    private static void mediaSourceChecks(){
        var sources = new MediaSourceBatch();
        UUID tablet = UUID.randomUUID(), otherTablet = UUID.randomUUID();
        var state = new MediaPlaybackState(ResourceLocation.withDefaultNamespace("music_disc_13"), true, 20, 100, 2000, 7);
        var near = new Vec3(2, 0, 0);
        var far = new Vec3(40, 0, 0);
        sources.offer(tablet, state, far, false, Vec3.ZERO);
        sources.offer(tablet, state, near, false, Vec3.ZERO);
        sources.offer(tablet, state, new Vec3(60, 0, 0), false, Vec3.ZERO);
        var batch = sources.drain();
        check(batch.size() == 1, "A tablet and its speakers use one playback stream");
        check(batch.get(tablet).state().equals(state), "Bound outputs retain the exact source timeline and revision");
        check(batch.get(tablet).pos().equals(near), "The nearest bound output supplies the shared stream position");
        check(sources.drain().isEmpty(), "Outputs must be observed again each tick");

        sources.offer(tablet, state, near, false, far);
        sources.offer(tablet, state, far, false, far);
        var moved = sources.drain().get(tablet);
        check(moved.pos().equals(far) && moved.state().equals(state), "Walking between speakers changes position without changing playback");

        sources.offer(tablet, state, far, false, Vec3.ZERO);
        sources.offer(tablet, state, Vec3.ZERO, true, Vec3.ZERO);
        check(sources.drain().get(tablet).relative(), "A carried tablet shares playback with its wireless outputs");

        var paused = state.paused(150);
        sources.offer(tablet, state, near, false, Vec3.ZERO);
        sources.offer(tablet, paused, far, false, Vec3.ZERO);
        var stopped = sources.drain().get(tablet);
        check(stopped.state().equals(paused) && stopped.pos().equals(near), "The newest playback control wins independently of output distance");
        sources.offer(tablet, paused, far, false, Vec3.ZERO);
        sources.offer(tablet, state, near, false, Vec3.ZERO);
        check(sources.drain().get(tablet).state().equals(paused), "A stale output cannot override a newer pause");

        sources.offer(tablet, state, near, false, Vec3.ZERO);
        sources.offer(otherTablet, state, far, false, Vec3.ZERO);
        check(sources.drain().size() == 2, "Different tablets remain independent even when playing the same disc");
    }

    private static final class Sample implements AudioStream{
        private final int[] closes;
        private boolean read;
        private Sample(int[] closes){ this.closes = closes; }
        @Override public AudioFormat getFormat(){ return new AudioFormat(44100, 16, 1, true, false); }
        @Override public ByteBuffer read(int size){
            if(read) return ByteBuffer.allocateDirect(0);
            read = true;
            return ByteBuffer.allocateDirect(2);
        }
        @Override public void close(){ closes[0]++; }
    }

    private static void check(boolean valid, String message){
        if(!valid) throw new AssertionError(message);
        checks++;
    }
}
