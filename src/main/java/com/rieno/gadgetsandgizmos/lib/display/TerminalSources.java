package com.rieno.gadgetsandgizmos.lib.display;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS                                                        
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.util.Mth;
import com.rieno.gadgetsandgizmos.lib.util.ReflectionMethods;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

// Resolve terminal frames and input without depending on an addon display block
public final class TerminalSources{
    private TerminalSources(){}


    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS                                                       
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the terminal frame
    public static CompoundTag terminalFrame(BlockEntity src) {
        if (src == null) {
            return new CompoundTag();
        }
        try {
            if(net.neoforged.fml.ModList.get().isLoaded("computercraft")){
                var nativeFrame = com.rieno.gadgetsandgizmos.lib.compat.computercraft.TerminalPreview.frame(src);
                if(nativeFrame != null && !nativeFrame.isEmpty()){
                    // Keep the adapter's full-surface input contract; inspectors fit their own preview
                    nativeFrame.remove("PreserveAspect"); return nativeFrame;
                }
            }
            Object terminal = findTerminal(src, 0,
                    Collections.newSetFromMap(new IdentityHashMap<>()));
            if (terminal == null) return new CompoundTag();
            int width = number(invoke(terminal, "getWidth"));
            int height = number(invoke(terminal, "getHeight"));
            if (width <= 0 || height <= 0 || width > 512 || height > 256) {
                return new CompoundTag();
            }
            CompoundTag frame = new CompoundTag();
            frame.putString("Format", "terminal");
            frame.putString("Source", src.getBlockState().getBlock().getName().getString());
            frame.putInt("Width", width);
            frame.putInt("Height", height);
            ListTag lines = new ListTag();
            ListTag foreground = new ListTag();
            ListTag background = new ListTag();
            for (int y = 0; y < height; y++) {
                lines.add(StringTag.valueOf(String.valueOf(invoke(terminal, "getLine", y))));
                foreground.add(StringTag.valueOf(optionalLine(terminal, "getTextColourLine", y, width, '0')));
                background.add(StringTag.valueOf(optionalLine(terminal, "getBackgroundColourLine", y, width, 'f')));
            }
            frame.put("Lines", lines);
            frame.put("Foreground", foreground);
            frame.put("Background", background);
            return frame;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return new CompoundTag();
        }
    }

    // Check if the block provides a terminal source
    public static boolean supportsTerminalSource(BlockEntity src) {
        try {
            return src != null && findTerminal(src, 0,
                    Collections.newSetFromMap(new IdentityHashMap<>())) != null;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    // Handle source interaction
    public static boolean interactSource(BlockEntity src, double horizontal, double vertical,
                                  String attachmentName, int mouseButton) {
        if (src == null) {
            return false;
        }
        CompoundTag frame = terminalFrame(src);
        int width = frame.getInt("Width");
        int height = frame.getInt("Height");
        if (width <= 0 || height <= 0) {
            return false;
        }
        int column = Mth.clamp((int) Math.floor(horizontal * width) + 1, 1, width);
        int row = Mth.clamp((int) Math.floor(vertical * height) + 1, 1, height);
        Object receiver = findEventReceiver(src, 0,
                Collections.newSetFromMap(new IdentityHashMap<>()));
        if (receiver == null) {
            return false;
        }
        String receiverName = receiver.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        try {
            int computerButton = Mth.clamp(mouseButton + 1, 1, 3);
            if (mouseButton == 0 && (receiverName.contains("attachedcomputerset")
                    || receiverName.contains("monitor"))) {
                queueEvent(receiver, "monitor_touch",
                        new Object[]{attachmentName, column, row});
            } else {
                queueEvent(receiver, "mouse_click", new Object[]{computerButton, column, row});
                queueEvent(receiver, "mouse_up", new Object[]{computerButton, column, row});
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    // Submit input through the display source
    public static boolean inputSource(BlockEntity src, String action, double horizontal,
                               double vertical, String attachmentName, int val) {
        if (src == null || action == null) return false;
        CompoundTag frame = terminalFrame(src);
        int width = frame.getInt("Width");
        int height = frame.getInt("Height");
        if (width <= 0 || height <= 0) return false;
        int column = Mth.clamp((int) Math.floor(horizontal * width) + 1, 1, width);
        int row = Mth.clamp((int) Math.floor(vertical * height) + 1, 1, height);
        Object receiver = findEventReceiver(src, 0,
                Collections.newSetFromMap(new IdentityHashMap<>()));
        if (receiver == null) return false;
        String receiverName = receiver.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        boolean monitor = receiverName.contains("attachedcomputerset")
                || receiverName.contains("monitor");
        int computerButton = Mth.clamp(val + 1, 1, 3);
        try {
            switch (action) {
                case "click" -> {
                    if (monitor) {
                        queueEvent(receiver, "monitor_touch",
                                new Object[]{attachmentName, column, row});
                        queueEvent(receiver, "monitor_click",
                                new Object[]{attachmentName, computerButton, column, row});
                    } else {
                        queueEvent(receiver, "mouse_click",
                                new Object[]{computerButton, column, row});
                    }
                }
                case "drag" -> queueEvent(receiver, monitor ? "monitor_drag" : "mouse_drag",
                        monitor ? new Object[]{attachmentName, computerButton, column, row}
                                : new Object[]{computerButton, column, row});
                case "release" -> queueEvent(receiver, monitor ? "monitor_up" : "mouse_up",
                        monitor ? new Object[]{attachmentName, computerButton, column, row}
                                : new Object[]{computerButton, column, row});
                case "char" -> queueEvent(receiver, "char",
                        new Object[]{String.valueOf((char) val)});
                case "key" -> queueEvent(receiver, "key", new Object[]{val, false});
                case "key_up" -> queueEvent(receiver, "key_up", new Object[]{val});
                case "scroll" -> queueEvent(receiver, monitor ? "monitor_scroll" : "mouse_scroll",
                        monitor ? new Object[]{attachmentName, Integer.signum(val), column, row} : new Object[]{Integer.signum(val), column, row});
                default -> {
                    return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    // Find the event receiver
    private static Object findEventReceiver(Object val, int depth, Set<Object> visited) {
        if (val == null || depth > 4 || !visited.add(val)) {
            return null;
        }
        if (hasMethod(val.getClass(), "queueEvent", String.class, Object[].class)) {
            return val;
        }
        for (String method : List.of("getServerComputer", "createServerComputer",
                "getComputer", "getServerMonitor", "getMonitor")) {
            try {
                Object receiver = findEventReceiver(invoke(val, method), depth + 1, visited);
                if (receiver != null) {
                    return receiver;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        for (Class<?> type = val.getClass(); type != null && type != Object.class;
             type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                String name = field.getName().toLowerCase(java.util.Locale.ROOT);
                if (!name.contains("computer") && !name.contains("monitor")
                        && !name.contains("event")) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object receiver = findEventReceiver(field.get(val), depth + 1, visited);
                    if (receiver != null) {
                        return receiver;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
        }
        return null;
    }

    // Queue the event
    private static void queueEvent(Object receiver, String evt, Object[] args)
            throws ReflectiveOperationException {
        Method method = findMethod(receiver.getClass(), "queueEvent", String.class, Object[].class);
        method.setAccessible(true);
        method.invoke(receiver, evt, args);
    }

    // Find the terminal
    private static Object findTerminal(Object val, int depth, Set<Object> visited) {
        if (val == null || depth > 4 || !visited.add(val)) {
            return null;
        }
        if (hasMethod(val.getClass(), "getWidth")
                && hasMethod(val.getClass(), "getHeight")
                && hasMethod(val.getClass(), "getLine", int.class)) {
            return val;
        }
        for (String method : List.of("getTerminal", "getServerComputer", "createServerComputer",
                "getServerMonitor", "getMonitor", "getComputer", "getScheduler")) {
            try {
                Object child = invoke(val, method);
                Object terminal = findTerminal(child, depth + 1, visited);
                if (terminal != null) {
                    return terminal;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        for (Class<?> type = val.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                String name = field.getName().toLowerCase(java.util.Locale.ROOT);
                if (!name.contains("terminal") && !name.contains("computer")
                        && !name.contains("monitor") && !name.contains("screen")) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object terminal = findTerminal(field.get(val), depth + 1, visited);
                    if (terminal != null) {
                        return terminal;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
        }
        return null;
    }

    // Get the optional line
    private static String optionalLine(Object terminal, String method, int line,
                                       int width, char fallback) {
        try {
            return String.valueOf(invoke(terminal, method, line));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return String.valueOf(fallback).repeat(width);
        }
    }

    // Run the universal display adapter
    private static Object invoke(Object target, String name, Object... args)
            throws ReflectiveOperationException {
        Class<?>[] types = new Class<?>[args.length];
        for (int idx = 0; idx < args.length; idx++) {
            types[idx] = args[idx] instanceof Integer ? int.class : args[idx].getClass();
        }
        Method method = findMethod(target.getClass(), name, types);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    // Check if this has method
    private static boolean hasMethod(Class<?> type, String name, Class<?>... args) {
        try {
            findMethod(type, name, args);
            return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    // Find the method
    private static Method findMethod(Class<?> type, String name, Class<?>... args)
            throws NoSuchMethodException {
        Method method = ReflectionMethods.find(type, name, args);
        if (method != null) return method;
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    // Read the numeric value
    private static int number(Object val) {
        return val instanceof Number num ? num.intValue() : 0;
    }
}
