package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import net.minecraft.resources.ResourceLocation;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

// Versioned tutorial data shared by datapacks, overlay playback and authoring tools.
public record GuidedTutorial(int version, String title, ResourceLocation screen, ResourceLocation block, String trigger,
                             Integer priority, Integer revision, JsonObject sandbox, Overlay overlay, List<Step> steps, List<Next> next,
                             Boolean entry){
    public static final int VERSION = 2;
    public static final int MAX_NEXT = 8;
    public static final String FIRST_OPEN = "first_open", MANUAL = "manual";
    public static final List<String> TRIGGERS = List.of(FIRST_OPEN, MANUAL);
    public static final List<String> INTERACTIONS = List.of("highlighted", "free", "none");
    public static final List<String> ADVANCES = List.of("button", "auto");
    public static final List<String> HIGHLIGHT_STYLES = List.of("both", "spotlight", "outline");
    public static final List<String> BUBBLE_SIDES = List.of("auto", "below", "above", "right", "left", "fixed");
    public static final List<String> CONFIG_TYPES = List.of("client", "common", "server", "startup");
    public static final int MAX_CONDITIONS = 16;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .registerTypeAdapter(ResourceLocation.class, new JsonDeserializer<ResourceLocation>(){
                public ResourceLocation deserialize(JsonElement json, Type type, JsonDeserializationContext ctx){ return ResourceLocation.parse(json.getAsString()); }
            }).registerTypeAdapter(ResourceLocation.class, new JsonSerializer<ResourceLocation>(){
                public JsonElement serialize(ResourceLocation id, Type type, JsonSerializationContext ctx){ return new JsonPrimitive(id.toString()); }
            }).create();

    // Version 1 lessons load as first-open tutorials with default overlay styling
    public GuidedTutorial{
        if(version != 1 && version != VERSION) throw new IllegalArgumentException("Unsupported tutorial version: " + version);
        version = VERSION;
        requireText(title, "title"); Objects.requireNonNull(screen, "screen");
        trigger = choice(trigger, TRIGGERS, FIRST_OPEN, "trigger");
        priority = Objects.requireNonNullElse(priority, 0);
        revision = Objects.requireNonNullElse(revision, 1);
        if(revision < 1) throw new IllegalArgumentException("Tutorial revision must be positive");
        sandbox = sandbox == null ? new JsonObject() : sandbox.deepCopy();
        overlay = overlay == null ? Overlay.NONE : overlay;
        steps = steps == null ? List.of() : List.copyOf(steps);
        if(steps.isEmpty() || steps.size() > 128) throw new IllegalArgumentException("Expected 1..128 steps");
        var ids = new HashSet<String>();
        for(var step : steps){ if(!ids.add(step.id())) throw new IllegalArgumentException("Duplicate step: " + step.id()); }
        next = next == null ? List.of() : List.copyOf(next);
        if(next.size() > MAX_NEXT) throw new IllegalArgumentException("At most " + MAX_NEXT + " follow-up tutorials");
    }
    // Without follow-up tutorials
    public GuidedTutorial(int version, String title, ResourceLocation screen, ResourceLocation block, String trigger,
                          Integer priority, Integer revision, JsonObject sandbox, Overlay overlay, List<Step> steps){
        this(version, title, screen, block, trigger, priority, revision, sandbox, overlay, steps, List.of(), null);
    }
    // With follow-ups and the default entry point rule
    public GuidedTutorial(int version, String title, ResourceLocation screen, ResourceLocation block, String trigger,
                          Integer priority, Integer revision, JsonObject sandbox, Overlay overlay, List<Step> steps, List<Next> next){
        this(version, title, screen, block, trigger, priority, revision, sandbox, overlay, steps, next, null);
    }
    // An optional follow-up offered when the tutorial is completed, such as a more advanced lesson; a blank label uses its title
    public record Next(ResourceLocation id, String label){
        public Next{
            Objects.requireNonNull(id, "next id");
            label = label == null ? "" : label.strip();
            if(label.length() > 64) throw new IllegalArgumentException("Follow-up labels are at most 64 characters");
        }
    }
    @Override public JsonObject sandbox(){ return sandbox.deepCopy(); }
    public boolean firstOpen(){ return FIRST_OPEN.equals(trigger); }
    public static GuidedTutorial fromJson(String json){
        if(json.length() > 262144) throw new IllegalArgumentException("Tutorial exceeds 256 KiB");
        var data = Objects.requireNonNull(JSON.fromJson(json, GuidedTutorial.class), "tutorial");
        if(data.toJson().length() > 262144) throw new IllegalArgumentException("Canonical tutorial exceeds 256 KiB");
        return data;
    }
    public String toJson(){ return JSON.toJson(this); }

    // Interaction limits sandbox input; advance chooses between the Next button and finishing the actions.
    // State, demo and setup prepare the sandbox when the step starts: the host snapshot is restored, demo content is placed,
    // then each setup action runs in order. When lists config conditions: the step only shows while every one matches.
    public record Step(String id, String title, String body, String interaction, String advance, List<Highlight> highlights,
                       Bubble bubble, Overlay overlay, JsonObject state, JsonObject demo, List<Setup> setup, List<Requirement> require,
                       List<Condition> when){
        public Step{
            requireText(id, "step id"); requireText(title, "step title");
            body = Objects.requireNonNullElse(body, "");
            interaction = choice(interaction, INTERACTIONS, "highlighted", "interaction");
            advance = choice(advance, ADVANCES, "button", "advance");
            highlights = highlights == null ? List.of() : List.copyOf(highlights);
            bubble = bubble == null ? new Bubble("auto", null, null, null) : bubble;
            overlay = overlay == null || overlay.empty() ? null : overlay;
            state = state == null || state.isEmpty() ? null : state.deepCopy();
            demo = demo == null || demo.isEmpty() ? null : demo.deepCopy();
            setup = setup == null ? List.of() : List.copyOf(setup);
            require = require == null ? List.of() : List.copyOf(require);
            when = when == null ? List.of() : List.copyOf(when);
            if(when.size() > MAX_CONDITIONS) throw new IllegalArgumentException("At most " + MAX_CONDITIONS + " conditions: " + id);
            if(highlights.size() > 32 || require.size() > 32 || setup.size() > 64) throw new IllegalArgumentException("Too many step targets");
            if(advance.equals("auto") && require.isEmpty()) throw new IllegalArgumentException("Automatic advance needs an action: " + id);
        }
        public Step(String id, String title, String body){
            this(id, title, body, null, null, List.of(), null, null, null, null, List.of(), List.of(), List.of());
        }
        // Without config conditions
        public Step(String id, String title, String body, String interaction, String advance, List<Highlight> highlights,
                    Bubble bubble, Overlay overlay, JsonObject state, JsonObject demo, List<Setup> setup, List<Requirement> require){
            this(id, title, body, interaction, advance, highlights, bubble, overlay, state, demo, setup, require, List.of());
        }
        @Override public JsonObject state(){ return state == null ? null : state.deepCopy(); }
        @Override public JsonObject demo(){ return demo == null ? null : demo.deepCopy(); }
        public boolean prepares(){ return state != null || demo != null || !setup.isEmpty(); }
    }

    // A config option of any installed mod, by mod id, config type and dotted path, and the value it must have
    public record Condition(String mod, String type, String path, String value){
        public Condition{
            requireText(mod, "condition mod"); requireText(path, "condition path");
            if(type == null || !CONFIG_TYPES.contains(type)) throw new IllegalArgumentException("Invalid condition config type: " + type);
            value = Objects.requireNonNullElse(value, "");
        }
    }

    // Setup types are sandbox capabilities such as clicking a target or opening a host modal; target may be blank
    public record Setup(String type, String target, String value){
        public Setup{
            requireText(type, "setup type");
            target = Objects.requireNonNullElse(target, "");
            value = Objects.requireNonNullElse(value, "");
        }
    }

    // Legacy coordinates are fractions; a reference preserves GUI pixel sizes and screen edge offsets.
    public record Reference(int width, int height, double horizontal, double vertical){
        public Reference{
            if(width <= 0 || height <= 0 || !unit(horizontal) || !unit(vertical)) throw new IllegalArgumentException("Invalid region reference");
        }
    }
    public record Rect(double x, double y, double width, double height, Reference reference){
        public Rect{
            if(!unit(x) || !unit(y) || !unit(width) || !unit(height) || width == 0 || height == 0
                    || x + width > 1.00001 || y + height > 1.00001) throw new IllegalArgumentException("Invalid region");
        }
        public Rect(double x, double y, double width, double height){ this(x, y, width, height, null); }
        public Rect withReference(int width, int height, double horizontal, double vertical){
            return new Rect(x, y, this.width, this.height, new Reference(width, height, horizontal, vertical));
        }
        public boolean contains(double px, double py){ return px >= x && py >= y && px <= x + width && py <= y + height; }
    }

    // A named target wins over the fallback region; style picks a dimming cutout, an outline or both.
    // With an anchor, the region is a fraction of that target, so it follows modals and panels that move or resize.
    public record Highlight(String target, Rect region, String style, Integer padding, String color, String anchor){
        public Highlight{
            target = Objects.requireNonNullElse(target, "");
            anchor = anchor == null || anchor.isBlank() ? null : anchor;
            if(target.isBlank() && region == null) throw new IllegalArgumentException("Highlight needs a target or region");
            if(anchor != null && region == null) throw new IllegalArgumentException("Anchored highlights need a region");
            style = choice(style, HIGHLIGHT_STYLES, "both", "highlight style");
            if(padding != null && (padding < 0 || padding > 32)) throw new IllegalArgumentException("Highlight padding must be 0..32");
            if(color != null) TutorialColors.parse(color);
        }
        public Highlight(String target, Rect region){ this(target, region, null, null, null, null); }
        public boolean spotlight(){ return !style.equals("outline"); }
        public boolean outlined(){ return !style.equals("spotlight"); }
    }

    // Placement uses screen fractions; dimensions use GUI pixels, with legacy fractions measured at 960x540.
    public record Bubble(String side, Double x, Double y, Double width, Double height, Integer guiWidth, Integer guiHeight){
        public Bubble{
            side = choice(side, BUBBLE_SIDES, x != null || y != null ? "fixed" : "auto", "bubble side");
            x = Objects.requireNonNullElse(x, 0.5); y = Objects.requireNonNullElse(y, 0.5);
            width = Objects.requireNonNullElse(width, 0.34);
            if(!unit(x) || !unit(y) || !unit(width) || width < 0.1) throw new IllegalArgumentException("Invalid bubble");
            if(height != null && (!unit(height) || height < 0.05)) throw new IllegalArgumentException("Invalid bubble height");
            if(guiWidth != null && (guiWidth < 150 || guiWidth > 16384)) throw new IllegalArgumentException("Bubble GUI width must be 150..16384");
            if(guiHeight != null && (guiHeight < 80 || guiHeight > 16384)) throw new IllegalArgumentException("Bubble GUI height must be 80..16384");
        }
        public Bubble(String side, Double x, Double y, Double width, Double height){ this(side, x, y, width, height, null, null); }
        public Bubble(String side, Double x, Double y, Double width){ this(side, x, y, width, null); }
        public Bubble(double x, double y, double width){ this("fixed", x, y, width, null); }
        public Bubble withSide(String next){ return new Bubble(next, x, y, width, height, guiWidth, guiHeight); }
        public Bubble withPosition(double nextX, double nextY){ return new Bubble("fixed", nextX, nextY, width, height, guiWidth, guiHeight); }
        public Bubble withSize(double nextWidth, Double nextHeight){ return new Bubble(side, x, y, nextWidth, nextHeight); }
        public Bubble withGuiSize(int nextWidth, Integer nextHeight){ return new Bubble(side, x, y, width, null, nextWidth, nextHeight); }
        public int widthInGui(){ return guiWidth == null ? Math.clamp((int)Math.round(width*960), 150, 420) : guiWidth; }
        public Integer heightInGui(){ return guiHeight != null ? guiHeight : height == null ? null : (int)Math.round(height*540); }
    }

    // Unset fields inherit from the tutorial overlay, then the library defaults; dim false turns dimming off for a step
    public record Overlay(String dimColor, Double dimOpacity, String highlightColor, Integer highlightThickness,
                          Integer highlightPadding, Boolean highlightPulse, String panelColor, String borderColor,
                          String textColor, String titleColor, String mutedColor, Boolean dim){
        public static final Overlay NONE = new Overlay(null, null, null, null, null, null, null, null, null, null, null, null);
        public Overlay{
            for(String color : new String[]{dimColor, highlightColor, panelColor, borderColor, textColor, titleColor, mutedColor}){
                if(color != null) TutorialColors.parse(color);
            }
            if(dimOpacity != null && !unit(dimOpacity)) throw new IllegalArgumentException("Dim opacity must be 0..1");
            if(highlightThickness != null && (highlightThickness < 0 || highlightThickness > 8)) throw new IllegalArgumentException("Highlight thickness must be 0..8");
            if(highlightPadding != null && (highlightPadding < 0 || highlightPadding > 32)) throw new IllegalArgumentException("Highlight padding must be 0..32");
        }
        // Layer the non-null values of the override over this overlay
        public Overlay merge(Overlay override){
            if(override == null) return this;
            return new Overlay(pick(override.dimColor, dimColor), pick(override.dimOpacity, dimOpacity),
                    pick(override.highlightColor, highlightColor), pick(override.highlightThickness, highlightThickness),
                    pick(override.highlightPadding, highlightPadding), pick(override.highlightPulse, highlightPulse),
                    pick(override.panelColor, panelColor), pick(override.borderColor, borderColor),
                    pick(override.textColor, textColor), pick(override.titleColor, titleColor), pick(override.mutedColor, mutedColor),
                    pick(override.dim, dim));
        }
        public boolean empty(){ return equals(NONE); }
        private static <T> T pick(T val, T fallback){ return val == null ? fallback : val; }
    }

    // Action types are capabilities of the sandbox screen, including addon-defined predicates.
    public record Requirement(String type, String target, String value){
        public Requirement{
            requireText(type, "action type"); requireText(target, "action target");
            value = Objects.requireNonNullElse(value, "");
        }
    }

    private static String choice(String val, List<String> allowed, String fallback, String name){
        if(val == null || val.isBlank()) return fallback;
        if(!allowed.contains(val)) throw new IllegalArgumentException("Invalid " + name + ": " + val);
        return val;
    }
    private static boolean unit(double val){ return Double.isFinite(val) && val >= 0 && val <= 1; }
    private static void requireText(String val, String name){
        if(val == null || val.isBlank() || val.length() > 8192) throw new IllegalArgumentException("Invalid " + name);
    }
}
