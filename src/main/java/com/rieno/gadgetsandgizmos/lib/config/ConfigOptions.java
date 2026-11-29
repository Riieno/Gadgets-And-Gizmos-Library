package com.rieno.gadgetsandgizmos.lib.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;

// Browse and read the config options of any installed mod, such as for content that changes with another mod's settings.
// An option is addressed by mod id, config type (client, common, server or startup) and its dotted path in that config.
public final class ConfigOptions{
    public static final List<String> TYPES = List.of("client", "common", "server", "startup");

    // value is the current value, or the default while its file is not loaded; allowed lists the accepted values when they
    // are a fixed set, such as booleans and enums
    public record Option(String path, String value, String fallback, List<String> allowed, String comment){}
    // A section or an option; sections have children and no option
    public record Node(String name, String path, @Nullable Option option, List<Node> children){
        public boolean section(){ return option == null; }
    }

    private ConfigOptions(){}

    // Mods that registered at least one config, by id
    public static List<String> mods(){
        var res = new TreeSet<String>();
        for(var type : ModConfig.Type.values()){
            for(var config : ModConfigs.getConfigSet(type)) res.add(config.getModId());
        }
        return List.copyOf(res);
    }
    // A mod's display name, or its id when it is not installed
    public static String name(String mod){
        return ModList.get().getModContainerById(mod).map(container -> container.getModInfo().getDisplayName()).orElse(mod);
    }
    // The config types a mod registered, in TYPES order
    public static List<String> types(String mod){
        var found = configs(mod, null).stream().map(config -> typeName(config.getType())).toList();
        return TYPES.stream().filter(found::contains).toList();
    }
    // The top-level sections and options of one of a mod's configs; several files of the same type are merged
    public static List<Node> tree(String mod, String type){
        var res = new ArrayList<Node>();
        for(var config : configs(mod, type)){
            var root = root(config);
            if(root != null) res.addAll(nodes(root, ""));
        }
        return List.copyOf(res);
    }
    // The sections and options directly inside a section; a blank path lists the top level
    public static List<Node> children(String mod, String type, String path){
        var nodes = tree(mod, type);
        if(path == null || path.isBlank()) return nodes;
        for(String part : path.split("\\.")){
            var found = nodes.stream().filter(node -> node.name().equals(part) && node.section()).findFirst();
            if(found.isEmpty()) return List.of();
            nodes = found.get().children();
        }
        return nodes;
    }
    // One option by its dotted path
    public static Optional<Option> option(String mod, String type, String path){
        if(path == null || path.isBlank()) return Optional.empty();
        var parts = List.of(path.split("\\."));
        for(var config : configs(mod, type)){
            var root = root(config);
            Object entry = root == null ? null : root.getRaw(parts);
            if(entry != null && !(entry instanceof UnmodifiableConfig)) return Optional.of(option(path, entry));
        }
        return Optional.empty();
    }
    // Whether an option currently equals the expected value; fixed-set values ignore case and numbers compare by value.
    // Options that do not exist, such as from a mod that is not installed, never match.
    public static boolean matches(String mod, String type, String path, String expected){
        var found = option(mod, type, path);
        if(found.isEmpty()) return false;
        String actual = found.get().value().strip(), wanted = expected == null ? "" : expected.strip();
        if(actual.equals(wanted)) return true;
        if(!found.get().allowed().isEmpty()) return actual.equalsIgnoreCase(wanted);
        try{ return new BigDecimal(actual).compareTo(new BigDecimal(wanted)) == 0; }
        catch(NumberFormatException err){ return false; }
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static List<ModConfig> configs(String mod, @Nullable String type){
        if(mod == null || mod.isBlank()) return List.of();
        return ModConfigs.getModConfigs(mod).stream().filter(config -> type == null || typeName(config.getType()).equals(type)).toList();
    }
    private static String typeName(ModConfig.Type type){ return type.name().toLowerCase(Locale.ROOT); }
    // Spec-backed configs expose their declared values even before the file loads; others only once loaded
    private static @Nullable UnmodifiableConfig root(ModConfig config){
        if(config.getSpec() instanceof ModConfigSpec spec) return spec.getValues();
        var loaded = config.getLoadedConfig();
        return loaded == null ? null : loaded.config();
    }
    private static List<Node> nodes(UnmodifiableConfig section, String prefix){
        var res = new ArrayList<Node>();
        for(var item : section.entrySet()){
            String name = item.getKey(), path = prefix.isEmpty() ? name : prefix + "." + name;
            Object entry = item.getValue();
            if(entry instanceof UnmodifiableConfig child) res.add(new Node(name, path, null, nodes(child, path)));
            else res.add(new Node(name, path, option(path, entry), List.of()));
        }
        return List.copyOf(res);
    }
    private static Option option(String path, Object entry){
        if(!(entry instanceof ModConfigSpec.ConfigValue<?> value)) return new Option(path, text(entry), text(entry), allowed(entry, null), "");
        Object fallback = value.getDefault(), current;
        try{ current = value.get(); }
        catch(IllegalStateException err){ current = fallback; }
        var spec = value.getSpec();
        return new Option(path, text(current), text(fallback), allowed(fallback, spec == null ? null : spec.getClazz()),
                spec == null || spec.getComment() == null ? "" : spec.getComment().strip());
    }
    private static List<String> allowed(Object sample, @Nullable Class<?> clazz){
        if(sample instanceof Boolean || clazz == Boolean.class) return List.of("true", "false");
        Class<?> enumType = sample instanceof Enum<?> val ? val.getDeclaringClass() : clazz != null && clazz.isEnum() ? clazz : null;
        if(enumType == null) return List.of();
        return Arrays.stream(enumType.getEnumConstants()).map(val -> ((Enum<?>)val).name()).toList();
    }
    private static String text(Object val){
        if(val == null) return "";
        return val instanceof Enum<?> named ? named.name() : String.valueOf(val);
    }
}
