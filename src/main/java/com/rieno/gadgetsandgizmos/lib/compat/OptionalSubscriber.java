package com.rieno.gadgetsandgizmos.lib.compat;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Defer subscriber discovery until its optional implementation classes are available
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface OptionalSubscriber{
    String modid();
    Dist[] value() default {Dist.CLIENT, Dist.DEDICATED_SERVER};
    EventBusSubscriber.Bus bus() default EventBusSubscriber.Bus.GAME;
    // Declare a reviewed entry point whose guarded registry references overstate its dependencies
    boolean inferDependencies() default true;
    String[] requiredMods() default {};
}
