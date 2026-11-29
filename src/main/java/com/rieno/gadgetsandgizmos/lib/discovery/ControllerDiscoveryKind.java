package com.rieno.gadgetsandgizmos.lib.discovery;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

// Define stable discovery kinds with their UI translation keys
public enum ControllerDiscoveryKind {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    THRUSTER("thruster", "gadgetsngizmos.analogue_controller.discovery.thruster"),
    FAN("fan", "gadgetsngizmos.analogue_controller.discovery.fan"),
    BEARING("bearing", "gadgetsngizmos.analogue_controller.discovery.bearing"),
    VECTOR_BEARING("vector_bearing", "gadgetsngizmos.analogue_controller.discovery.vector_bearing"),
    REDSTONE_LINK("redstone_link", "gadgetsngizmos.analogue_controller.discovery.redstone_link"),
    GYROSCOPE_LINK("gyroscope_link", "gadgetsngizmos.analogue_controller.discovery.gyroscope_link"),
    JOYSTICK("joystick", "gadgetsngizmos.analogue_controller.discovery.joystick"),
    DOUBLE_BUTTON("double_button", "gadgetsngizmos.analogue_controller.discovery.double_button"),
    ANALOG_LEVER("analog_lever", "gadgetsngizmos.analogue_controller.discovery.analog_lever"),
    THROTTLE("throttle", "gadgetsngizmos.analogue_controller.discovery.throttle"),
    ANALOG_TRANSMISSION("analog_transmission", "gadgetsngizmos.analogue_controller.discovery.analog_transmission"),
    GIMBAL_SENSOR("gimbal_sensor", "gadgetsngizmos.analogue_controller.discovery.gimbal_sensor"),
    MAGNET("magnet", "gadgetsngizmos.analogue_controller.discovery.magnet"),
    CLAW("claw", "gadgetsngizmos.analogue_controller.discovery.claw"),
    STEERING_WHEEL("steering_wheel", "gadgetsngizmos.analogue_controller.discovery.steering_wheel"),
    NAVIGATION_TABLE("navigation_table", "gadgetsngizmos.analogue_controller.discovery.navigation_table"),
    WHEEL_MOUNT("wheel_mount", "gadgetsngizmos.analogue_controller.discovery.wheel_mount"),
    KINETIC("kinetic", "gadgetsngizmos.analogue_controller.discovery.kinetic"),
    MACHINE("machine", "gadgetsngizmos.analogue_controller.discovery.machine"),
    DISPLAY("display", "gadgetsngizmos.analogue_controller.discovery.display"),
    DISPLAY_ADAPTER("display_adapter", "gadgetsngizmos.analogue_controller.discovery.display_adapter"),
    LINKER_FACE_INPUT("linker_face_input", "gadgetsngizmos.analogue_controller.discovery.linker_face_input"),
    LINKER_FACE_OUTPUT("linker_face_output", "gadgetsngizmos.analogue_controller.discovery.linker_face_output"),
    UPGRADE_MODULE("upgrade_module", "gadgetsngizmos.controller.discovery.upgrade_module"),
    UNKNOWN("unknown", "gadgetsngizmos.analogue_controller.discovery.unknown");

    // Controller discovery kind id
    private final String id;
    // Translation key
    private final String translationKey;

    // Initialize the controller discovery kind
    ControllerDiscoveryKind(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    // Get the id
    public String id() {
        return id;
    }

    // Get the translation key
    public String translationKey() {
        return translationKey;
    }

    // Get the summary translation key
    public String summaryTranslationKey() {
        return translationKey + ".summary";
    }

    // Find the controller discovery kind by id
    public static @Nullable ControllerDiscoveryKind byId(String id) {
        if (id == null) {
            return null;
        }

        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (ControllerDiscoveryKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
