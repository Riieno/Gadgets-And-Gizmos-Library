package com.rieno.gadgetsandgizmos.lib.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import java.util.Objects;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

// Register an optional setting only when its feature is available while retaining a safe fallback
public final class ConditionalSetting<T> implements Supplier<T>{
    private final @Nullable ModConfigSpec.ConfigValue<T> value;
    private final T fallback;
    private ConditionalSetting(@Nullable ModConfigSpec.ConfigValue<T> value, T fallback){
        this.value = value; this.fallback = Objects.requireNonNull(fallback);
    }

    // Keep keys out of the config spec when their module or rendering backend is absent
    public static <T> ConditionalSetting<T> define(boolean available, T fallback, Supplier<? extends ModConfigSpec.ConfigValue<T>> factory){
        Objects.requireNonNull(factory);
        return new ConditionalSetting<>(available ? Objects.requireNonNull(factory.get()) : null, fallback);
    }
    public boolean isRegistered(){ return value != null; }
    @Override public T get(){ return value == null ? fallback : value.get(); }
}
