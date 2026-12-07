package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Input conditions use physical keys or mouse buttons and explicit modifiers, independent of typed text or widget focus.
public final class TutorialKeys{
    private static final int MOUSE_BUTTON_BASE = 1000;
    public record Chord(int key, int modifiers){
        public Chord{
            if(!validCode(key)) throw new IllegalArgumentException("Invalid key or mouse button");
            modifiers = (modifiers & 15) & ~modifierKey(key);
        }
    }
    private static final Map<String, Integer> KEYS = keys();
    private static final ThreadLocal<Integer> MODIFIER_OVERRIDE = new ThreadLocal<>();
    public static Integer modifierOverride(){ return MODIFIER_OVERRIDE.get(); }
    public static void withModifiers(int flags, Runnable action){
        var previous = MODIFIER_OVERRIDE.get();
        MODIFIER_OVERRIDE.set(flags & 15);
        try{ action.run(); }
        finally{ if(previous == null) MODIFIER_OVERRIDE.remove(); else MODIFIER_OVERRIDE.set(previous); }
    }
    // Mouse buttons use a separate range so left/right clicks cannot collide with keyboard codes.
    public static int mouseButtonCode(int button){ return button >= 0 && button <= 7 ? MOUSE_BUTTON_BASE + button : -1; }
    // Mouse callbacks have no modifier argument; sample either physical modifier key at the time of the click.
    public static int currentModifiers(){
        var override = modifierOverride();
        if(override != null) return override;
        var client = Minecraft.getInstance();
        if(client == null || client.getWindow() == null) return 0;
        long window = client.getWindow().getWindow();
        int flags = 0;
        for(int key = 340; key <= 347; key++) if(InputConstants.isKeyDown(window, key)) flags |= modifierKey(key);
        return flags;
    }
    private static boolean validCode(int code){ return code >= 0 && code <= 348 || code >= MOUSE_BUTTON_BASE && code <= MOUSE_BUTTON_BASE + 7; }
    private TutorialKeys(){}

    public static Chord parse(String modifiers, String key){
        try{
            int code = keyCode(key), flags = 0;
            String text = modifiers == null ? "NONE" : modifiers.toUpperCase(Locale.ROOT).replace(" ", "")
                    .replace("CONTROL", "CTRL").replace("COMMAND", "SUPER").replace("WINDOWS", "SUPER").replace("CMD", "SUPER").replace("WIN", "SUPER");
            if(!text.isEmpty() && !text.equals("NONE")) for(String part : text.split("\\+")){
                flags |= switch(part){ case "SHIFT" -> 1; case "CTRL" -> 2; case "ALT" -> 4; case "SUPER" -> 8; default -> throw new IllegalArgumentException("Invalid modifier"); };
            }
            return new Chord(code, flags);
        }catch(IllegalArgumentException err){ return null; }
    }
    public static boolean matches(int key, int modifiers, String requiredModifiers, String requiredKey){
        var expected = parse(requiredModifiers, requiredKey);
        return expected != null && validCode(key) && expected.equals(new Chord(key, modifiers));
    }
    public static int keyCode(String text){
        String name = text == null ? "" : text.strip().toUpperCase(Locale.ROOT).replace("GLFW_KEY_", "")
                .replace("GLFW_MOUSE_BUTTON_", "MOUSE_").replace("MOUSE_BUTTON_", "MOUSE_").replace(' ', '_');
        name = switch(name){
            case "LEFT_CLICK", "MOUSE_1" -> "MOUSE_LEFT";
            case "RIGHT_CLICK", "MOUSE_2" -> "MOUSE_RIGHT";
            case "MIDDLE_CLICK", "MOUSE_3" -> "MOUSE_MIDDLE";
            default -> name;
        };
        if(name.equals("ESC")) name = "ESCAPE";
        if(name.equals("RETURN")) name = "ENTER";
        var code = KEYS.get(name);
        if(code != null) return code;
        try{ int value = Integer.parseInt(name); return validCode(value) ? value : -1; }
        catch(NumberFormatException err){ return -1; }
    }
    public static List<TutorialChoice> modifierChoices(){
        var result = new ArrayList<TutorialChoice>();
        for(int mask : new int[]{0, 2, 1, 4, 8, 3, 6, 5, 10, 9, 12, 7, 11, 13, 14, 15}){
            var parts = new ArrayList<String>();
            if((mask & 2) != 0) parts.add("CTRL");
            if((mask & 1) != 0) parts.add("SHIFT");
            if((mask & 4) != 0) parts.add("ALT");
            if((mask & 8) != 0) parts.add("SUPER");
            String value = parts.isEmpty() ? "NONE" : String.join("+", parts);
            result.add(new TutorialChoice(value, parts.isEmpty() ? "None" : String.join(" + ", parts)));
        }
        return List.copyOf(result);
    }
    public static List<TutorialChoice> keyChoices(){
        return KEYS.keySet().stream().map(key -> new TutorialChoice(key, switch(key){
            case "MOUSE_LEFT" -> "Left click";
            case "MOUSE_RIGHT" -> "Right click";
            case "MOUSE_MIDDLE" -> "Middle click";
            default -> key.replace('_', ' ');
        })).toList();
    }
    private static Map<String, Integer> keys(){
        var keys = new LinkedHashMap<String, Integer>();
        keys.put("MOUSE_LEFT", mouseButtonCode(0));
        keys.put("MOUSE_RIGHT", mouseButtonCode(1));
        keys.put("MOUSE_MIDDLE", mouseButtonCode(2));
        for(int button = 4; button <= 8; button++) keys.put("MOUSE_" + button, mouseButtonCode(button - 1));
        for(char key = 'A'; key <= 'Z'; key++) keys.put(String.valueOf(key), (int)key);
        for(char key = '0'; key <= '9'; key++) keys.put(String.valueOf(key), (int)key);
        String[] names = {"SPACE", "APOSTROPHE", "COMMA", "MINUS", "PERIOD", "SLASH", "SEMICOLON", "EQUAL", "LEFT_BRACKET", "BACKSLASH", "RIGHT_BRACKET", "GRAVE_ACCENT", "WORLD_1", "WORLD_2",
                "ESCAPE", "ENTER", "TAB", "BACKSPACE", "INSERT", "DELETE", "RIGHT", "LEFT", "DOWN", "UP", "PAGE_UP", "PAGE_DOWN", "HOME", "END", "CAPS_LOCK", "SCROLL_LOCK", "NUM_LOCK", "PRINT_SCREEN", "PAUSE",
                "LEFT_SHIFT", "LEFT_CONTROL", "LEFT_ALT", "LEFT_SUPER", "RIGHT_SHIFT", "RIGHT_CONTROL", "RIGHT_ALT", "RIGHT_SUPER", "MENU"};
        int[] codes = {32, 39, 44, 45, 46, 47, 59, 61, 91, 92, 93, 96, 161, 162,
                256, 257, 258, 259, 260, 261, 262, 263, 264, 265, 266, 267, 268, 269, 280, 281, 282, 283, 284,
                340, 341, 342, 343, 344, 345, 346, 347, 348};
        for(int idx = 0; idx < names.length; idx++) keys.put(names[idx], codes[idx]);
        for(int key = 1; key <= 25; key++) keys.put("F" + key, 289 + key);
        for(int key = 0; key <= 9; key++) keys.put("KP_" + key, 320 + key);
        String[] keypad = {"KP_DECIMAL", "KP_DIVIDE", "KP_MULTIPLY", "KP_SUBTRACT", "KP_ADD", "KP_ENTER", "KP_EQUAL"};
        for(int idx = 0; idx < keypad.length; idx++) keys.put(keypad[idx], 330 + idx);
        return java.util.Collections.unmodifiableMap(keys);
    }
    private static int modifierKey(int key){
        return switch(key){ case 340, 344 -> 1; case 341, 345 -> 2; case 342, 346 -> 4; case 343, 347 -> 8; default -> 0; };
    }
    public static final class Tracker{
        private final Set<Integer> held = new LinkedHashSet<>();
        private final Set<Chord> pressed = new LinkedHashSet<>();
        public void press(int key, int modifiers){ press(key, modifiers, true); }
        public void press(int key, int modifiers, boolean record){
            if(!validCode(key) || !held.add(key) || !record) return;
            int modifier = modifierKey(key), flags = (modifiers & 15) | modifier;
            pressed.add(new Chord(key, flags));
            if(modifier != 0) for(int down : held) if(down <= 348) pressed.add(new Chord(down, flags));
        }
        public void release(int key){ held.remove(key); }
        public void nextStep(){ pressed.clear(); }
        public void reset(){ held.clear(); pressed.clear(); }
        public boolean matches(String modifiers, String key){ var chord = parse(modifiers, key); return chord != null && pressed.contains(chord); }
    }
}
