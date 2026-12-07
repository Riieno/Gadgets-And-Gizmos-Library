package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.device.WirelessDevices;
import com.rieno.gadgetsandgizmos.lib.graph.math.MathGraphNodes;
import com.rieno.gadgetsandgizmos.lib.sound.GraphAudioRouting;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

public final class WirelessFeatureChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        portableDisplayControls();
        mediaControls();
        var keys = com.rieno.gadgetsandgizmos.lib.control.PlayerHeldKeys.describe(Set.of("key.keyboard.w", "key.keyboard.left.control"));
        check(keys.size() == 2 && keys.get("w").pressed() && keys.get("w").name().equals("W"), "Held keys use short IDs while retaining their boolean and plain letter name");
        check(keys.get("left_ctrl").pressed() && keys.get("left_ctrl").name().equals("Left CTRL"), "Modifiers use short IDs and readable plain names");
        check(com.rieno.gadgetsandgizmos.lib.control.PlayerHeldKeys.describe(Set.of()).isEmpty(), "Released keys are absent from the map");
        for(var key : Map.of("key.keyboard.f12", "F12", "key.keyboard.keypad.1", "Keypad 1", "key.keyboard.space", "Space", "key.keyboard.slash", "/", "key.keyboard.right.control", "Right CTRL").entrySet())
            check(com.rieno.gadgetsandgizmos.lib.control.KeyboardKeyNames.plainName(key.getKey()).equals(key.getValue()), "Special keys have plain names: " + key.getKey());
        var sign = MathGraphNodes.nodes("test").stream().filter(node -> node.definition().id().equals("test:sign")).findFirst().orElseThrow();
        for(double value : new double[]{-100, -.0001, -0.0, 0, .0001, 100}){
            var result = sign.executor().execute(null, Map.of("value", GraphValue.number(value)));
            check(result.get("value").asNumber() == (value < 0 ? -1 : value > 0 ? 1 : 0), "Sign preserves negative, zero and positive semantics");
        }
        check(ManualPulseNode.definition("test").inputs().isEmpty(), "Manual pulse has no inputs");
        check(ManualPulseNode.definition("test").outputs().equals(Map.of("exec", "exec")), "Manual pulse only exposes execution");
        for(double value : new double[]{-100, 0, 1, 7.999, Double.NaN}) check(GraphIntervals.period(value) == 8, "Intervals cannot request fewer than eight ticks");
        check(GraphIntervals.period(20) == 20 && GraphIntervals.due(40, 20) && !GraphIntervals.due(41, 20), "Longer configured intervals retain their cadence");
        var store = new WirelessDevices(); UUID tablet = UUID.randomUUID(), other = UUID.randomUUID(), speaker = UUID.randomUUID();
        check(store.bind(speaker, tablet, "test:speaker", "Living room"), "A speaker binds by identity");
        store.hosts(tablet, Set.of("controller"));
        check(store.forHost("controller").size() == 1, "A tablet shares its speaker with its bound controller");
        check(store.bind(speaker, tablet, "test:speaker", "Living room") && store.devices(tablet).size() == 1, "Repeated binding never duplicates a device");
        var tag = store.save(new CompoundTag(), null);
        var load = WirelessDevices.class.getDeclaredMethod("load", CompoundTag.class, net.minecraft.core.HolderLookup.Provider.class); load.setAccessible(true);
        var restored = (WirelessDevices)load.invoke(null, tag, null);
        check(restored.device(speaker).tabletId().equals(tablet) && restored.forHost("controller").size() == 1, "Bindings and controller associations survive save/reload without positions");
        restored.bind(speaker, other, "test:speaker", "Moved speaker");
        check(restored.devices(tablet).isEmpty() && restored.devices(other).size() == 1, "Rebinding atomically removes the previous tablet");
        check(!restored.unbind(speaker, tablet) && restored.unbind(speaker, other), "A stale tablet cannot remove another tablet's binding");
        for(int idx = 0; idx < 128; idx++) check(store.bind(UUID.randomUUID(), other, "test:speaker", "Speaker"), "Devices bind up to the bounded limit");
        check(!store.bind(UUID.randomUUID(), other, "test:speaker", "Overflow"), "Device lists remain bounded");
        check(GraphAudioRouting.includesHost(new CompoundTag()), "Existing sound nodes default to their ACC");
        var silent = new CompoundTag(); silent.put(GraphAudioRouting.TARGETS, new net.minecraft.nbt.ListTag());
        check(!GraphAudioRouting.includesHost(silent), "An explicit empty selection stays silent");
        System.out.println("Wireless feature API checks passed: " + checks + " assertions");
    }
    private static void mediaControls(){
        var disc = net.minecraft.resources.ResourceLocation.parse("minecraft:music_disc_13");
        var session = new com.rieno.gadgetsandgizmos.lib.media.MediaSession();
        session.play(disc, 100, id -> 200);
        var original = session.playback();
        session.setVolume(.35F);
        check(session.volume() == .35F && session.playback().sameTimeline(original), "Changing volume preserves the running playback timeline");
        check(session.playback().revision() > original.revision(), "New volume controls supersede stale speaker observations");
        check(com.rieno.gadgetsandgizmos.lib.media.MediaSession.fromTag(session.toTag()).volume() == .35F, "Volume survives session persistence");
        session.togglePlayback(120, java.util.List.of(disc), id -> 200);
        check(!session.playback().playing() && session.volume() == .35F, "Pausing keeps the current volume");
        session.togglePlayback(130, java.util.List.of(disc), id -> 200);
        check(session.playback().playing() && session.volume() == .35F, "Resuming keeps the current volume");
        session.step(1, 140, java.util.List.of(disc), id -> 200);
        check(session.volume() == .35F, "Changing tracks retains the tablet's volume");
        session.setVolume(2); check(session.volume() == 1, "Volume is bounded above");
        session.setVolume(-1); check(session.volume() == 0, "Volume supports mute");
        session.setVolume(Float.NaN); check(session.volume() == 0, "Invalid volume cannot corrupt a playback session");
        var legacy = original.toTag(); legacy.remove("Volume");
        check(com.rieno.gadgetsandgizmos.lib.media.MediaPlaybackState.fromTag(legacy).volume() == 1, "Legacy playback saves default to full volume");
        var layout = com.rieno.gadgetsandgizmos.lib.client.tablet.MediaTitlebar.layout(50, 4, 200, 10);
        check(layout.action(60, 8).equals("open"), "The current track opens the media app");
        check(layout.action(layout.previous().left() + 1, 8).equals("previous"), "Titlebar previous control is independent");
        check(layout.action(layout.pause().left() + 1, 8).equals("pause"), "Titlebar pause control is independent");
        check(layout.action(layout.next().left() + 1, 8).equals("next"), "Titlebar next control is independent");
        check(layout.action(60, 25).isEmpty(), "Titlebar controls cannot intercept app content");
    }
    private static void portableDisplayControls(){
        var frame = new CompoundTag(); frame.putString("Format", "test:acc_display"); frame.putInt("Width", 320); frame.putInt("Height", 180);
        var point = com.rieno.gadgetsandgizmos.lib.client.ui.DisplayFramePreview.point(frame, 304, 122, 152, 61);
        check(point != null && Math.abs(point[0] - .5) < 1E-9 && Math.abs(point[1] - .5) < 1E-9, "Portable display pointers match the center of the fitted surface");
        check(com.rieno.gadgetsandgizmos.lib.client.ui.DisplayFramePreview.point(frame, 304, 122, 0, 61) == null, "Letterboxing does not send display input");
        var renderer = new com.rieno.gadgetsandgizmos.lib.client.tablet.PortableDisplayRenderer(net.minecraft.resources.ResourceLocation.parse("test:painted.png"));
        var state = renderer.createScreenState();
        var data = new CompoundTag(); data.put("DisplayFrame", frame);
        var actions = new ArrayList<String>();
        var context = new com.rieno.gadgetsandgizmos.lib.client.tablet.TabletAppClientContext(null, null, data, null, null, 0, 0, 640, 360, 0, 0,
                (action, value) -> actions.add(action + ":" + value), () -> {});
        check(renderer.mouseClicked(context, state, 320, 204, 0) && actions.getLast().equals("display_input:click|0.5|0.5|0"), "Painted view coordinates scale correctly on a resized tablet");
        actions.clear();
        check(!renderer.mouseClicked(context, state, 320, 350, 0) && actions.isEmpty(), "The display leaves the tablet's bottom navigation strip clear");
        check(renderer.mouseClicked(context, state, 24, 54, 0) && actions.getLast().equals("display_close:"), "The painted Back button returns to the device cards");
    }
    private static void check(boolean passed, String message){ if(!passed) throw new AssertionError(message); checks++; }
}
