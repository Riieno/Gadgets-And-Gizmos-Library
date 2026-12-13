package com.rieno.gadgetsandgizmos.lib.compat.controlling;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapter;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataPort;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Adapt configured console components without linking optional mod classes into the common runtime
public final class ControlPanelDataAdapter implements BlockEntityDataAdapter<BlockEntity>{
    private final Class<BlockEntity> targetType;
    private final Method components;
    private final Method signal;
    private final Method setSignal;
    private final Method displayLine;
    private final Method setDisplayLine;
    private final Method syncDisplayLines;
    private static final ClassValue<Map<String, Method>> METHODS = new ClassValue<>(){
        @Override protected Map<String, Method> computeValue(Class<?> type){
            Map<String, Method> methods = new HashMap<>();
            for(Method method : type.getMethods()){
                if(method.getParameterCount() == 0 || method.getName().equals("applyDisplayText")
                        && java.util.Arrays.equals(method.getParameterTypes(), new Class<?>[]{String.class})){
                    methods.put(method.getName(), method);
                }
            }
            return methods;
        }
    };

    // Call only after the owning mod is loaded; no optional types occur in the public signature
    @SuppressWarnings("unchecked")
    public ControlPanelDataAdapter(){
        try{
            ClassLoader loader = ControlPanelDataAdapter.class.getClassLoader();
            targetType = (Class<BlockEntity>) Class.forName(
                    "dev.mccastle91.createcontrolling.panel.PanelBlockEntity", false, loader);
            Class<?> api = Class.forName("dev.mccastle91.createcontrolling.api.ConsoleApi", false, loader);
            Class<?> element = Class.forName("dev.mccastle91.createcontrolling.panel.element.PanelElement", false, loader);
            components = api.getMethod("components", targetType);
            signal = api.getMethod("signal", element);
            setSignal = api.getMethod("setSignal", targetType, element, int.class);
            displayLine = targetType.getMethod("displayLine", int.class);
            setDisplayLine = targetType.getMethod("setDisplayLine", int.class, Component.class);
            syncDisplayLines = targetType.getMethod("syncDisplayLines");
        }catch(ReflectiveOperationException err){
            throw new IllegalStateException("Create Controlling console API is unavailable", err);
        }
    }

    @Override public Class<BlockEntity> targetType(){ return targetType; }

    @Override public List<BlockEntityDataPort> ports(BlockEntity target){
        List<BlockEntityDataPort> ports = new ArrayList<>();
        ports.add(BlockEntityDataPort.readable("components", "list"));
        for(int line : lines(target)) ports.add(BlockEntityDataPort.readWrite("console_line_" + line, "string"));
        for(Binding component : bindings(target)){
            ports.add(component.output ? BlockEntityDataPort.readWrite(component.port, "number")
                    : BlockEntityDataPort.readable(component.port, "number"));
            if(component.text) ports.add(component.output
                    ? BlockEntityDataPort.readWrite(component.port + "_text", "string")
                    : BlockEntityDataPort.readable(component.port + "_text", "string"));
        }
        return List.copyOf(ports);
    }

    @Override public long schemaRevision(BlockEntity target){
        long revision = 1;
        for(Binding component : bindings(target)){
            revision = 31 * revision + component.port.hashCode();
            revision = 31 * revision + (component.output ? 1 : 0) + (component.text ? 2 : 0);
        }
        return 31 * revision + lines(target).hashCode();
    }

    @Override public GraphValue read(BlockEntity target, String port){
        for(int line : lines(target)) if(("console_line_" + line).equals(port)){
            return GraphValue.string(((Component)invoke(displayLine, target, line)).getString());
        }
        List<Binding> bindings = bindings(target);
        if("components".equals(port)){
            List<Map<String, Object>> values = new ArrayList<>();
            for(Binding component : bindings){
                Map<String, Object> value = new LinkedHashMap<>();
                value.put("id", call(component.element, "id").toString());
                value.put("name", call(component.element, "name"));
                value.put("port", component.port);
                value.put("type", call(call(component.element, "type"), "id").toString());
                value.put("direction", component.output ? "output" : "input");
                value.put("value", invoke(signal, null, component.element));
                if(component.text) value.put("text", call(component.element, "displayText"));
                values.add(value);
            }
            return GraphValue.list(values);
        }
        for(Binding component : bindings){
            if(component.port.equals(port)) return GraphValue.number(((Number)invoke(signal, null, component.element)).doubleValue());
            if(component.text && (component.port + "_text").equals(port)){
                return GraphValue.string((String)call(component.element, "displayText"));
            }
        }
        return null;
    }

    @Override public boolean write(BlockEntity target, String port, GraphValue value){
        if(value == null || target.getLevel() == null || target.getLevel().isClientSide) return false;
        for(int line : lines(target)) if(("console_line_" + line).equals(port)){
            if(!"string".equals(value.type())) return false;
            String text = value.asString();
            if(text.length() > 512) text = text.substring(0, 512);
            if(Boolean.TRUE.equals(invoke(setDisplayLine, target, line, Component.literal(text)))){
                target.setChanged();
                invoke(syncDisplayLines, target);
            }
            return true;
        }
        for(Binding component : bindings(target)){
            if(!component.output) continue;
            if(component.port.equals(port)){
                if(!"number".equals(value.type()) || !Double.isFinite(value.asNumber())) return false;
                return Boolean.TRUE.equals(invoke(setSignal, null, target, component.element,
                        (int)Math.clamp(Math.round(value.asNumber()), 0, 15)));
            }
            if(component.text && (component.port + "_text").equals(port)){
                if(!"string".equals(value.type())) return false;
                String text = value.asString();
                if(text.length() > 512) text = text.substring(0, 512);
                invoke(METHODS.get(component.element.getClass()).get("applyDisplayText"), component.element, text);
                call(target, "syncRuntime");
                target.setChanged();
                return true;
            }
        }
        return false;
    }

    // Names become graph ports; UUID suffixes keep duplicate and unnamed components independently addressable
    private List<Binding> bindings(BlockEntity target){
        List<?> elements = (List<?>)invoke(components, null, target);
        Map<String, Integer> names = new HashMap<>();
        for(Object element : elements) names.merge(base(element), 1, Integer::sum);
        List<Binding> result = new ArrayList<>();
        for(Object element : elements){
            boolean transmitter = Boolean.TRUE.equals(call(element, "isTransmitter"));
            boolean receiver = Boolean.TRUE.equals(call(element, "isReceiver"));
            if(!transmitter && !receiver) continue;
            String name = base(element);
            if(names.get(name) > 1 || ((String)call(element, "name")).isBlank()){
                name += "_" + call(element, "id").toString().replace("-", "");
            }
            boolean text = METHODS.get(element.getClass()).get("displayText").getDeclaringClass()
                    != signal.getParameterTypes()[0] && METHODS.get(element.getClass()).get("applyDisplayText")
                    .getDeclaringClass() != signal.getParameterTypes()[0];
            result.add(new Binding(element, "console_" + name, receiver, text));
        }
        return result;
    }

    private static String base(Object element){
        String name = ((String)call(element, "name")).strip();
        if(name.isEmpty()) name = call(call(element, "type"), "id").toString();
        name = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        return name.matches("line_[0-9]+") ? "component_" + name : name;
    }

    private static List<Integer> lines(BlockEntity target){
        Object layout = call(target, "getLayout");
        return ((java.util.Set<?>)call(layout, "readoutLines")).stream().filter(Number.class::isInstance)
                .map(value -> ((Number)value).intValue()).filter(value -> value > 0).sorted().limit(128).toList();
    }

    private static Object call(Object target, String name){ return invoke(METHODS.get(target.getClass()).get(name), target); }
    private static Object invoke(Method method, Object target, Object... args){
        try{ return method.invoke(target, args); }
        catch(ReflectiveOperationException err){ throw new IllegalStateException("Unable to access console API", err); }
    }
    private record Binding(Object element, String port, boolean output, boolean text){}
}
