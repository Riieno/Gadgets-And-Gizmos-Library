package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.events.GuiEventListener;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Read named GUI state without depending on widget identities or changing the target screen's fields.
public final class TutorialScreenProperties{
    public record Property(String path, String value, List<String> options){
        public Property{ options = List.copyOf(options); }
    }
    private TutorialScreenProperties(){}
    public static Map<String, Property> inspect(Screen screen){
        if(screen == null) return Map.of();
        var result = new LinkedHashMap<String, Property>();
        var visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        collect(screen, screen.getClass(), "", 0, visited, result);
        return Collections.unmodifiableMap(result);
    }
    public static boolean matches(Screen screen, String path, String value){
        var property = inspect(screen).get(path);
        return property != null && property.value().equals(value);
    }
    private static void collect(Object object, Class<?> owner, String prefix, int depth, java.util.Set<Object> visited, Map<String, Property> result){
        if(object == null || depth > 3 || visited.size() >= 64 || result.size() >= 256 || !visited.add(object)) return;
        for(Class<?> type = object.getClass(); type != null && type != Object.class && type != Screen.class; type = type.getSuperclass()){
            if(type.getName().startsWith("net.minecraft.")) break;
            java.lang.reflect.Field[] fields;
            try{ fields = type.getDeclaredFields(); }
            catch(LinkageError | RuntimeException ignored){ continue; }
            for(var field : fields){
                if(Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                try{
                    if(!field.trySetAccessible()) continue;
                    var value = field.get(object);
                    if(value == null) continue;
                    String path = prefix + field.getName();
                    var options = new ArrayList<String>();
                    String text = null;
                    if(value instanceof Boolean bool){ text = bool.toString(); options.addAll(List.of("true", "false")); }
                    else if(value instanceof Enum<?> enumeration){
                        text = enumeration.name();
                        for(var constant : enumeration.getDeclaringClass().getEnumConstants()) options.add(constant.name());
                    }else if(value instanceof Number number){ text = number.toString(); options.add(text); }
                    else if(value instanceof String string && field.getName().matches("(?i).*(tab|view|mode|state|page|panel|screen|modal).*")
                            && string.length() <= 128 && !TutorialTargets.transientId(string)){
                        text = string; options.add(text);
                    }
                    if(text != null){ result.put(path, new Property(path, text, options)); }
                    else if(component(value.getClass(), owner)) collect(value, owner, path + ".", depth + 1, visited, result);
                    if(result.size() >= 256) return;
                }catch(ReflectiveOperationException | RuntimeException | LinkageError ignored){}
            }
        }
    }
    private static boolean component(Class<?> type, Class<?> owner){
        if(Screen.class.isAssignableFrom(type)) return false;
        for(Class<?> enclosing = type.getEnclosingClass(); enclosing != null; enclosing = enclosing.getEnclosingClass()){
            if(enclosing.isAssignableFrom(owner) && Screen.class.isAssignableFrom(enclosing)) return true;
        }
        return GuiEventListener.class.isAssignableFrom(type);
    }
}
