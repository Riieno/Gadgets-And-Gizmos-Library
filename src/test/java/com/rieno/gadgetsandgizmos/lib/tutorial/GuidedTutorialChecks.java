package com.rieno.gadgetsandgizmos.lib.tutorial;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
// Run through guidedTutorialChecks, independently of the repository's disabled general test task.
public final class GuidedTutorialChecks{
    private static int assertions;
    public static void main(String[] args) throws Exception{
        TutorialLayoutChecks.run();
        TutorialMarkdownChecks.run();
        TutorialHostChecks.run();
        TutorialSetupQueueChecks.run();
        TutorialDynamicViewChecks.run();
        TutorialKeyChecks.run();
        var screen = ResourceLocation.parse("example:editor");
        var block = ResourceLocation.parse("example:controller");
        var action = new GuidedTutorial.Requirement("wire", "a.value", "b.value");
        var first = new GuidedTutorial.Step("intro", "Introduction", "Read");
        var state = new JsonObject(); state.addProperty("graph", "{}");
        var demo = GuidedTutorial.fromJson("{\"version\":2,\"title\":\"D\",\"screen\":\"a:b\",\"steps\":[{\"id\":\"a\",\"title\":\"A\",\"demo\":{\"items\":[{\"slot\":0,\"item\":\"minecraft:stone\",\"count\":2}]}}]}")
                .steps().getFirst().demo();
        var last = new GuidedTutorial.Step("connect", "Connect", "Connect ports", "highlighted", "auto",
                List.of(new GuidedTutorial.Highlight("a", null, "spotlight", 6, "#FF0000", null),
                        new GuidedTutorial.Highlight("", new GuidedTutorial.Rect(0.1, 0.1, 0.5, 0.5), null, null, null, "modal/share")),
                new GuidedTutorial.Bubble("below", null, null, 0.3),
                new GuidedTutorial.Overlay(null, 0.8, null, null, null, false, null, null, null, null, null, false), state, demo,
                List.of(new GuidedTutorial.Setup("open", "share", ""), new GuidedTutorial.Setup("click", "widget/save", null)),
                List.of(action, new GuidedTutorial.Requirement("node", "b", "")));
        var settings = new JsonObject(); settings.addProperty("mode", "graph");
        var data = new GuidedTutorial(2, "Example", screen, block, null, null, null, settings, null, List.of(first, last));
        settings.addProperty("mode", "changed");
        check(data.sandbox().get("mode").getAsString().equals("graph"), "Settings must be copied on construction");
        data.sandbox().addProperty("mode", "changed");
        check(data.sandbox().get("mode").getAsString().equals("graph"), "Settings must be copied on access");
        check(data.firstOpen() && data.revision() == 1 && data.priority() == 0, "Unset triggers start on first open at revision 1");
        var decoded = GuidedTutorial.fromJson(data.toJson());
        check(decoded.screen().equals(screen) && decoded.block().equals(block), "Namespaced IDs survive JSON roundtrip");
        check(decoded.steps().getLast().equals(last), "Step styling and requirements survive JSON roundtrip");
        check(data.toJson().contains("\"dim_opacity\": 0.8") && data.toJson().contains("\"advance\": \"auto\""), "Fields use snake_case JSON names");
        var legacy = GuidedTutorial.fromJson("{\"version\":1,\"title\":\"Old\",\"screen\":\"example:editor\",\"steps\":[{\"id\":\"a\",\"title\":\"A\",\"bubble\":{\"x\":0.2,\"y\":0.3,\"width\":0.4}}]}");
        check(legacy.version() == 2 && legacy.steps().getFirst().bubble().side().equals("fixed"), "Version 1 lessons upgrade with fixed bubbles");
        rejects(() -> GuidedTutorial.fromJson(data.toJson().replace("\"version\": 2", "\"version\": 3")), "Unsupported versions must fail");
        rejects(() -> GuidedTutorial.fromJson(data.toJson().replace("\"id\": \"connect\"", "\"id\": \"intro\"")), "Duplicate step IDs must fail");
        rejects(() -> GuidedTutorial.fromJson(data.toJson().replace("\"first_open\"", "\"always\"")), "Unknown triggers must fail");
        rejects(() -> new GuidedTutorial.Step("x", "X", "", null, "auto", null, null, null, null, null, null, null), "Automatic advance needs an action");
        rejects(() -> new GuidedTutorial.Highlight("a", null, null, null, "red", null), "Invalid colors must fail");
        rejects(() -> new GuidedTutorial.Highlight("a", null, null, null, null, "modal/share"), "Anchored highlights need a region");
        rejects(() -> new GuidedTutorial.Setup(" ", "a", ""), "Setup actions need a type");
        state.addProperty("graph", "changed");
        check(last.state().get("graph").getAsString().equals("{}") && last.prepares(), "Step state is copied and prepares the sandbox");
        check(!first.prepares() && first.setup().isEmpty() && first.state() == null && first.demo() == null, "Plain steps do not prepare the sandbox");
        check(demo.getAsJsonArray("items").size() == 1 && last.demo().equals(demo), "Step demo content survives parsing and is copied");
        rejects(() -> new GuidedTutorial.Rect(-0.1,0,0.5,0.5), "Negative regions must fail");
        rejects(() -> new GuidedTutorial.Rect(0.9,0,0.5,0.5), "Regions outside the screen must fail");
        rejects(() -> new GuidedTutorial.Bubble(Double.NaN,0,0.5), "Nonfinite coordinates must fail");
        var sized = new GuidedTutorial.Bubble("below", null, null, 0.3).withSize(0.4, 0.25).withSide("left");
        check(sized.height() == 0.25 && sized.width() == 0.4 && sized.side().equals("left"), "Bubble helpers keep the other bubble values");
        check(sized.withPosition(0.2, 0.3).side().equals("fixed") && sized.withSize(0.4, null).height() == null, "Moving fixes a bubble; blank height fits text");
        rejects(() -> new GuidedTutorial.Bubble("auto", null, null, 0.3, 0.01), "Bubble heights below 0.05 must fail");
        var merged = GuidedTutorial.Overlay.NONE.merge(last.overlay());
        check(merged.dimOpacity() == 0.8 && merged.dimColor() == null && Boolean.FALSE.equals(merged.dim()), "Step overlays only override set values");
        check(Boolean.FALSE.equals(decoded.steps().getLast().overlay().dim()) && data.toJson().contains("\"dim\": false"), "Per-step dim survives JSON");
        check(TutorialColors.parse("#80FF0000") == 0x80FF0000 && TutorialColors.parse("00FF00") == 0xFF00FF00, "Colors parse with and without alpha");
        var progress = new TutorialProgress(decoded);
        check(progress.next(a -> false) && progress.index() == 1, "Reading steps advance without an action");
        check(!progress.next(a -> a.type().equals("wire")), "Every action in a step is mandatory");
        check(progress.back() && progress.index() == 0 && progress.next(a -> false), "Back returns to the previous step");
        check(progress.next(a -> true) && progress.complete(), "All requirements complete the lesson");
        check(!progress.next(a -> true), "Completed lessons cannot overflow their final step");
        var condition = new GuidedTutorial.Condition("example", "common", "features.enabled", "true");
        var gated = new GuidedTutorial.Step("gated", "Gated", "", null, null, null, null, null, null, null, null, null, List.of(condition));
        var mixed = new GuidedTutorial(2, "Gated", screen, null, null, null, null, null, null, List.of(first, gated, last));
        check(GuidedTutorial.fromJson(mixed.toJson()).steps().get(1).when().equals(List.of(condition)) && first.when().isEmpty(),
                "Config conditions round-trip and default to none");
        var skipping = new TutorialProgress(mixed, step -> step.when().isEmpty());
        check(skipping.count() == 2 && skipping.next(a -> false) && skipping.step().equals(last) && skipping.index() == 1,
                "Hidden steps are skipped and left out of the count");
        check(skipping.back() && skipping.step().equals(first) && !skipping.back(), "Back skips hidden steps");
        check(new TutorialProgress(mixed, step -> false).complete(), "A tutorial with every step hidden has nothing to play");
        rejects(() -> new GuidedTutorial.Condition("example", "world", "a", "b"), "Config conditions need a known config type");
        Path out = Path.of(args[0]);
        Path export = TutorialExports.exportPack(out,ResourceLocation.parse("example:lessons/first"),data);
        check(export.startsWith(out.toAbsolutePath().normalize()), "Export must stay inside its root");
        check(GuidedTutorial.fromJson(Files.readString(export)).steps().size() == 2, "Export must produce readable tutorial JSON");
        check(Files.isRegularFile(export.getParent().getParent().getParent().getParent().getParent().resolve("pack.mcmeta")), "Export must include datapack metadata");
        Path second = TutorialExports.exportPack(out,ResourceLocation.parse("example:lessons/first"),data);
        check(!export.equals(second) && Files.isRegularFile(export), "Repeated exports must preserve previous packs");
        rejects(() -> { try{ TutorialExports.exportPack(out,ResourceLocation.parse("example:../escape"),data); }catch(java.io.IOException e){ throw new RuntimeException(e); } }, "Traversal exports must fail");
        var chained = GuidedTutorial.fromJson("{\"version\":2,\"title\":\"N\",\"screen\":\"a:b\",\"next\":[{\"id\":\"a:advanced\",\"label\":\"Advanced\"}],\"steps\":[{\"id\":\"a\",\"title\":\"A\"}]}");
        check(chained.next().size() == 1 && chained.next().getFirst().label().equals("Advanced")
                && GuidedTutorial.fromJson(chained.toJson()).next().equals(chained.next()), "Follow-up tutorials must round-trip");
        check(data.next().isEmpty(), "Tutorials without follow-ups have none");
        check(data.entry() == null && GuidedTutorial.fromJson(chained.toJson().replace("\"version\"", "\"entry\": false, \"version\"")).entry() == Boolean.FALSE,
                "Entry points default to automatic and round-trip when set");
        Path packData = out.resolve("pack/data");
        var written = TutorialExports.exportSchematics(packData.resolve("example/guided_tutorials/lesson.json"), java.util.Map.of(ResourceLocation.parse("example:ship"), new byte[]{1}));
        check(written.getFirst().equals(packData.resolve("example/guided_tutorial_schematics/ship.nbt").toAbsolutePath().normalize()), "Schematics export into the datapack beside the tutorial");
        for(int idx = 1; idx < args.length; idx++){
            var lesson = GuidedTutorial.fromJson(Files.readString(Path.of(args[idx])));
            check(!lesson.steps().isEmpty(), "Bundled tutorial must load: " + args[idx]);
        }
        System.out.println("Guided tutorial checks passed: " + assertions);
    }
    private static void check(boolean result,String message){ assertions++; if(!result) throw new AssertionError(message); }
    private static void rejects(Runnable action,String message){
        boolean rejected = false;
        try{ action.run(); }catch(RuntimeException expected){ rejected = true; }
        check(rejected,message);
    }
}
